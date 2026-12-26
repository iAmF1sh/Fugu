package dev.fish.fugu.llm

import dev.fish.fugu.data.settings.ApiFormat
import dev.fish.fugu.data.settings.NetworkSettings
import dev.fish.fugu.data.settings.OpenCodeAuth
import dev.fish.fugu.data.settings.OpenCodeMode
import dev.fish.fugu.data.settings.ProviderProfile
import dev.fish.fugu.net.HttpClientProvider
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class OpenCodeCatalogClientTest {
    private val server = MockWebServer()
    private lateinit var client: ModelCatalogClient

    @Before
    fun setUp() {
        server.start()
        client = ModelCatalogClient(HttpClientProvider(flowOf(NetworkSettings()), TestScope()))
    }

    @After
    fun tearDown() = server.close()

    private fun provider(auth: OpenCodeAuth) = ProviderProfile(
        id = "oc",
        name = "OpenCode",
        baseUrl = server.url("/inference/openai/v1").toString(),
        format = ApiFormat.OPENAI,
        opencodeAuth = auth,
    )

    private fun json(body: String) = MockResponse.Builder().code(200).addHeader("Content-Type", "application/json").body(body).build()

    private val publicList = """{"object":"list","data":[
        {"id":"big-pickle","name":"Big Pickle","type":"chat","cost":{"text":{"input":{"price":0},"output":{"price":0}}},"api":{"chat-completions":{}}},
        {"id":"kimi-k3","name":"Kimi K3","type":"chat","cost":{"text":{"input":{"price":3},"output":{"price":15}}},"api":{"chat-completions":{}}},
        {"id":"jev-1.13-free","name":"Jev","type":"decision","cost":{"text":{"input":{"price":0},"output":{"price":0}}},"api":{"systemone":{}}}
    ]}"""

    private val consoleList = """{"opencode":{"id":"opencode","name":"Acme","models":{
        "glm-5.3":{"id":"glm-5.3","name":"GLM-5.3","type":"chat","cost":{"text":{"input":{"price":0.56},"output":{"price":1.76}}},"api":{"chat-completions":{}}},
        "big-pickle":{"id":"big-pickle","name":"Big Pickle","type":"chat","cost":{"text":{"input":{"price":0},"output":{"price":0}}},"api":{"chat-completions":{}}}
    }}}"""

    @Test
    fun `anonymous catalog comes from the public inference list and keeps free models only`() = runTest {
        server.enqueue(json(publicList))

        val models = client.listModels(provider(OpenCodeAuth.anonymous()))

        assertEquals(listOf("big-pickle"), models)
        val request = server.takeRequest()
        assertEquals("/inference/v1/models", request.url.encodedPath)
        assertEquals("Bearer public", request.headers["Authorization"])
        assertEquals(OpenCodeAuth.DEFAULT_USER_AGENT, request.headers["User-Agent"])
    }

    @Test
    fun `account catalog comes from the console list with its token and workspace`() = runTest {
        server.enqueue(json(consoleList))
        val auth = OpenCodeAuth(mode = OpenCodeMode.ACCOUNT, accessToken = "acc-1", refreshToken = "ref", expiresAtMillis = Long.MAX_VALUE, orgId = "org_a")

        val models = client.listModels(provider(auth))

        assertEquals(listOf("glm-5.3"), models)
        val request = server.takeRequest()
        assertEquals("/console/api/v1/models", request.url.encodedPath)
        assertEquals("Bearer acc-1", request.headers["Authorization"])
        assertEquals("org_a", request.headers["x-org-id"])
    }

    @Test
    fun `account falls back to the keyed inference list when the console list is refused`() = runTest {
        server.enqueue(MockResponse.Builder().code(403).body("""{"_tag":"Forbidden"}""").build())
        server.enqueue(json(publicList))
        val auth = OpenCodeAuth(mode = OpenCodeMode.ACCOUNT, accessToken = "acc-1", refreshToken = "ref", expiresAtMillis = Long.MAX_VALUE)

        val models = client.listModels(provider(auth))

        assertEquals(listOf("kimi-k3"), models)
        server.takeRequest()
        val fallback = server.takeRequest()
        assertEquals("/inference/v1/models", fallback.url.encodedPath)
        assertEquals("Bearer acc-1", fallback.headers["Authorization"])
    }
}
