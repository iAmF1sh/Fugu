package dev.fish.fugu.llm.auth

import dev.fish.fugu.data.settings.NetworkSettings
import dev.fish.fugu.data.settings.OpenCodeAuth
import dev.fish.fugu.data.settings.OpenCodeMode
import dev.fish.fugu.llm.ProviderException
import dev.fish.fugu.net.HttpClientProvider
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class OpenCodeAuthClientTest {
    private val server = MockWebServer()
    private var now = 1_000_000L
    private val delays = mutableListOf<Long>()

    private val client by lazy {
        OpenCodeAuthClient(
            httpClients = HttpClientProvider(flowOf(NetworkSettings()), TestScope()),
            origin = server.url("/").toString().trimEnd('/'),
            clock = { now },
            sleep = { delays += it; now += it },
        )
    }

    @Before
    fun setUp() {
        server.start()
    }

    @After
    fun tearDown() {
        server.close()
    }

    private fun json(code: Int = 200, body: String) = MockResponse.Builder()
        .code(code)
        .addHeader("Content-Type", "application/json")
        .body(body)
        .build()

    private val deviceCodeReply = """{"device_code":"dev-1","user_code":"MTLW-MGDP","verification_uri":"/console/device","verification_uri_complete":"/console/device?user_code=MTLW-MGDP&client_id=opencode-cli","expires_in":600,"interval":5}"""

    private fun signedInRequests() {
        server.enqueue(
            json(body = """{"access_token":"acc-1","refresh_token":"ref-1","expires_in":3600,"org_id":null}"""),
        )
        server.enqueue(json(body = """{"id":"usr-1","email":"dev@example.test"}"""))
        server.enqueue(json(body = """[{"id":"org_b","name":"Zeta"},{"id":"org_a","name":"Alpha"}]"""))
    }

    @Test
    fun `device code gives the join url for the console page`() = runTest {
        server.enqueue(json(body = deviceCodeReply))

        val code = client.requestDeviceCode()

        assertEquals("MTLW-MGDP", code.userCode)
        assertEquals("dev-1", code.deviceCode)
        assertEquals(5L, code.intervalSeconds)
        assertEquals(600_000L, code.expiresInMillis)
        assertEquals("${server.url("/").toString().trimEnd('/')}/console/device?user_code=MTLW-MGDP&client_id=opencode-cli", code.verificationUrl)
        val request = server.takeRequest()
        assertEquals("/console/auth/device/code", request.url.encodedPath)
        assertTrue(request.body!!.utf8().contains("\"client_id\":\"opencode-cli\""))
        assertEquals(OpenCodeAuth.DEFAULT_USER_AGENT, request.headers["User-Agent"])
    }

    @Test
    fun `sign in polls through pending and slow down then picks the first org by name`() = runTest {
        server.enqueue(json(body = deviceCodeReply))
        server.enqueue(json(body = """{"error":"authorization_pending"}"""))
        server.enqueue(json(body = """{"error":"slow_down"}"""))
        signedInRequests()

        val code = client.requestDeviceCode()
        val auth = client.awaitSignIn(code)

        assertEquals(listOf(5_000L, 5_000L, 10_000L), delays)
        assertEquals(OpenCodeMode.ACCOUNT, auth.mode)
        assertEquals("acc-1", auth.accessToken)
        assertEquals("ref-1", auth.refreshToken)
        assertEquals("usr-1", auth.accountId)
        assertEquals("dev@example.test", auth.email)
        assertEquals("org_a", auth.orgId)
        assertEquals("Alpha", auth.orgName)
        assertEquals(now + 3_600_000L, auth.expiresAtMillis)
        server.takeRequest()
        val polls = List(3) { server.takeRequest() }
        polls.forEach { poll ->
            assertEquals("/console/auth/device/token", poll.url.encodedPath)
            assertTrue(poll.body!!.utf8().contains("urn:ietf:params:oauth:grant-type:device_code"))
            assertTrue(poll.body!!.utf8().contains("\"device_code\":\"dev-1\""))
        }
        val user = server.takeRequest()
        assertEquals("/console/api/user", user.url.encodedPath)
        assertEquals("Bearer acc-1", user.headers["Authorization"])
        val orgs = server.takeRequest()
        assertEquals("/console/api/orgs", orgs.url.encodedPath)
    }

    @Test
    fun `sign in keeps the org named by the token`() = runTest {
        server.enqueue(json(body = deviceCodeReply))
        server.enqueue(json(body = """{"access_token":"acc-1","refresh_token":"ref-1","expires_in":60,"org_id":"org_b"}"""))
        server.enqueue(json(body = """{"id":"usr-1","email":"dev@example.test"}"""))
        server.enqueue(json(body = """[{"id":"org_b","name":"Zeta"},{"id":"org_a","name":"Alpha"}]"""))

        val auth = client.awaitSignIn(client.requestDeviceCode())

        assertEquals("org_b", auth.orgId)
        assertEquals("Zeta", auth.orgName)
    }

    @Test
    fun `sign in stops on a refused grant`() = runTest {
        server.enqueue(json(body = deviceCodeReply))
        server.enqueue(json(body = """{"error":"access_denied"}"""))

        try {
            client.awaitSignIn(client.requestDeviceCode())
            fail("expected a refusal")
        } catch (e: ProviderException.InvalidConfiguration) {
            assertTrue("access_denied" in e.message.orEmpty())
        }
    }

    @Test
    fun `refresh rotates tokens and keeps the org`() = runTest {
        server.enqueue(json(body = """{"access_token":"acc-2","refresh_token":"ref-2","expires_in":120,"org_id":null}"""))
        val previous = OpenCodeAuth(
            mode = OpenCodeMode.ACCOUNT,
            accessToken = "acc-1",
            refreshToken = "ref-1",
            expiresAtMillis = 5L,
            accountId = "usr-1",
            email = "dev@example.test",
            orgId = "org_a",
            orgName = "Alpha",
        )

        val renewed = client.refresh(previous)

        assertEquals("acc-2", renewed.accessToken)
        assertEquals("ref-2", renewed.refreshToken)
        assertEquals("org_a", renewed.orgId)
        assertEquals("Alpha", renewed.orgName)
        assertEquals("dev@example.test", renewed.email)
        assertEquals(now + 120_000L, renewed.expiresAtMillis)
        val request = server.takeRequest()
        assertEquals("/console/auth/device/token", request.url.encodedPath)
        assertTrue(request.body!!.utf8().contains("\"grant_type\":\"refresh_token\""))
        assertTrue(request.body!!.utf8().contains("\"refresh_token\":\"ref-1\""))
    }

    @Test
    fun `refresh with an invalid grant asks to sign in again`() = runTest {
        server.enqueue(json(code = 400, body = """{"error":"invalid_grant"}"""))

        try {
            client.refresh(OpenCodeAuth(mode = OpenCodeMode.ACCOUNT, accessToken = "a", refreshToken = "r"))
            fail("expected a sign in error")
        } catch (e: ProviderException.InvalidConfiguration) {
            assertEquals(OpenCodeAuthClient.SESSION_EXPIRED, e.message)
        }
    }

    @Test
    fun `revoke posts the refresh token as a form`() = runTest {
        server.enqueue(json(body = "{}"))

        client.revoke(OpenCodeAuth(mode = OpenCodeMode.ACCOUNT, accessToken = "a", refreshToken = "r"))

        val request = server.takeRequest()
        assertEquals("/console/auth/oauth/revoke", request.url.encodedPath)
        val body = request.body!!.utf8()
        assertTrue("token=r" in body && "token_type_hint=refresh_token" in body && "client_id=opencode-cli" in body)
    }

    @Test
    fun `org choice prefers the token org and otherwise sorts by name then id`() {
        val orgs = listOf(OpenCodeOrg("org_b", "Zeta"), OpenCodeOrg("org_a", "Alpha"), OpenCodeOrg("org_c", "Alpha"))

        assertEquals("org_a", client.chooseOrg(orgs, null)?.id)
        assertEquals("org_b", client.chooseOrg(orgs, "org_b")?.id)
        assertNull(client.chooseOrg(emptyList(), null))
    }
}
