package dev.fish.fugu.llm

import dev.fish.fugu.data.settings.ApiFormat
import dev.fish.fugu.data.settings.NetworkSettings
import dev.fish.fugu.data.settings.OpenCodeAuth
import dev.fish.fugu.data.settings.ProviderKey
import dev.fish.fugu.data.settings.ProviderProfile
import dev.fish.fugu.net.HttpClientProvider
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class OpenCodeProviderTest {
    private val server = MockWebServer()
    private lateinit var client: ChatCompletionClient

    @Before
    fun setUp() {
        server.start()
        client = ChatCompletionClient(HttpClientProvider(flowOf(NetworkSettings()), TestScope()))
    }

    @After
    fun tearDown() = server.close()

    private fun provider(auth: OpenCodeAuth, keys: List<String> = listOf("sk-pooled")) = ProviderProfile(
        id = "oc",
        name = "OpenCode",
        baseUrl = server.url("/inference/openai/v1").toString(),
        format = ApiFormat.OPENAI,
        keys = keys.mapIndexed { index, value -> ProviderKey("k$index", value) },
        opencodeAuth = auth,
    )

    private fun account(orgId: String? = "org_a") = provider(
        OpenCodeAuth(
            accessToken = "session-token",
            refreshToken = "refresh-token",
            expiresAtMillis = Long.MAX_VALUE,
            accountId = "usr-1",
            email = "dev@example.test",
            orgId = orgId,
        ),
    )

    @Test
    fun `account request sends the token, its workspace and the chat session`() {
        val request = account().let { ProviderEndpoint(it, sessionId = "ses_abc").authorizedRequest("chat/completions").build() }

        assertEquals("Bearer session-token", request.header("Authorization"))
        assertEquals("org_a", request.header("x-opencode-org-id"))
        assertEquals("ses_abc", request.header("x-opencode-session"))
        assertEquals("opencode/latest/2.6.3/cli", request.header("User-Agent"))
    }

    @Test
    fun `an account without a workspace leaves the workspace header out`() {
        val request = account(orgId = null).let { ProviderEndpoint(it, sessionId = "ses_abc").authorizedRequest("chat/completions").build() }

        assertEquals("Bearer session-token", request.header("Authorization"))
        assertNull(request.header("x-opencode-org-id"))
    }

    @Test
    fun `a user agent header of the profile wins over the default one`() {
        val custom = account().copy(
            extraHeaders = listOf(dev.fish.fugu.data.settings.HeaderEntry("User-Agent", "MyClient/1.0")),
        )

        val request = ProviderEndpoint(custom).authorizedRequest("chat/completions").build()

        assertEquals("MyClient/1.0", request.header("User-Agent"))
    }

    @Test
    fun `keys of the pool never reach an opencode request`() = runTest {
        server.enqueue(MockResponse.Builder().code(429).body("""{"type":"error","error":{"type":"FreeUsageLimitError","message":"Free usage limit reached. Free models work in OpenCode"}}""").build())

        try {
            client.stream(account(), "big-pickle", listOf(ChatTurn(ChatTurn.Role.USER, "hi")), options = CompletionOptions(sessionId = "ses_1")).toList()
            fail("expected a limit error")
        } catch (e: ProviderException.Http) {
            assertEquals(OpenCodeFailure.FREE_LIMIT, e.opencode)
        }
        assertEquals(1, server.requestCount)
        val request = server.takeRequest()
        assertEquals("Bearer session-token", request.headers["Authorization"])
        assertEquals("org_a", request.headers["x-opencode-org-id"])
        assertEquals("ses_1", request.headers["x-opencode-session"])
        assertEquals("/inference/openai/v1/chat/completions", request.url.encodedPath)
    }

    @Test
    fun `a free tier refusal is recognised`() = runTest {
        server.enqueue(MockResponse.Builder().code(403).body("""{"error":{"message":"Free-tier chat models are only available from within OpenCode; other clients receive HTTP 403"}}""").build())

        try {
            client.stream(account(), "kimi-k3", listOf(ChatTurn(ChatTurn.Role.USER, "hi"))).toList()
            fail("expected a refusal")
        } catch (e: ProviderException.Http) {
            assertEquals(OpenCodeFailure.FREE_MODELS_ONLY, e.opencode)
        }
    }

    @Test
    fun `error classification covers limits and expired sign in`() {
        assertEquals(OpenCodeFailure.FREE_LIMIT, OpenCodeErrors.classify(429, """{"type":"error","error":{"type":"FreeUsageLimitError","message":"…"}}"""))
        assertEquals(OpenCodeFailure.GO_LIMIT, OpenCodeErrors.classify(429, """{"type":"error","error":{"type":"GoUsageLimitError","message":"…"}}"""))
        assertEquals(OpenCodeFailure.BUDGET, OpenCodeErrors.classify(429, """{"type":"error","error":{"type":"BudgetLimitError","message":"…"}}"""))
        assertEquals(OpenCodeFailure.BUDGET, OpenCodeErrors.classify(402, """{"type":"error","error":{"type":"CreditLimitExceeded","message":"…"}}"""))
        assertEquals(OpenCodeFailure.BUDGET, OpenCodeErrors.classify(402, """{"error":{"type":"invalid_request_error","message":"This model is from OpenCode API, which is billed from your balance. Your balance is empty."}}"""))
        assertEquals(OpenCodeFailure.FREE_MODELS_ONLY, OpenCodeErrors.classify(403, """{"type":"error","error":{"type":"FreeTierError","message":"…"}}"""))
        assertEquals(OpenCodeFailure.FREE_MODELS_ONLY, OpenCodeErrors.classify(403, """{"error":{"message":"Free-tier chat models are only available from within OpenCode"}}"""))
        assertEquals(OpenCodeFailure.SIGN_IN, OpenCodeErrors.classify(401, """{"_tag":"Unauthorized"}"""))
        assertNull(OpenCodeErrors.classify(500, "boom"))
    }

    @Test
    fun `a limit error is stored and read back as a named failure`() {
        val failure = ProviderException.Http(429, "HTTP 429: Free usage limit reached", opencode = OpenCodeFailure.FREE_LIMIT)

        val stored = dev.fish.fugu.conversation.ReplyErrors.encode(failure)

        assertEquals(OpenCodeFailure.FREE_LIMIT, dev.fish.fugu.conversation.ReplyErrors.decodeOpenCode(stored))
        assertNull(dev.fish.fugu.conversation.ReplyErrors.decodeOpenCode(dev.fish.fugu.conversation.ReplyErrors.encode(ProviderException.Http(401, "HTTP 401: bad key"))))
        val expired = dev.fish.fugu.conversation.ReplyErrors.encode(ProviderException.InvalidConfiguration(dev.fish.fugu.llm.auth.OpenCodeAuthClient.SESSION_EXPIRED))
        assertEquals(OpenCodeFailure.SIGN_IN, dev.fish.fugu.conversation.ReplyErrors.decodeOpenCode(expired))
    }

    @Test
    fun `a chat keeps one session id across requests and different chats differ`() {
        val first = OpenCodeSession.of("chat-1")
        val again = OpenCodeSession.of("chat-1")
        val other = OpenCodeSession.of("chat-2")

        assertEquals(first, again)
        assertNotEquals(first, other)
        assertTrue(first.startsWith("ses_"))
        assertTrue(first.length > "ses_".length)
    }
}
