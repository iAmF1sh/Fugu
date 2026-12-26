package dev.fish.fugu.llm.auth

import dev.fish.fugu.data.settings.OpenCodeAuth
import dev.fish.fugu.data.settings.OpenCodeMode
import dev.fish.fugu.llm.ProviderException
import dev.fish.fugu.llm.wire.JSON_MEDIA_TYPE
import dev.fish.fugu.llm.wire.int
import dev.fish.fugu.llm.wire.text
import dev.fish.fugu.llm.wire.wireJson
import dev.fish.fugu.net.HttpClientProvider
import dev.fish.fugu.net.executeCancellable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.FormBody
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

data class OpenCodeDeviceCode(
    override val userCode: String,
    override val verificationUrl: String,
    val deviceCode: String,
    val intervalSeconds: Long,
    val expiresInMillis: Long,
) : SignInCode

class OpenCodeAuthClient(
    private val httpClients: HttpClientProvider,
    private val origin: String = OpenCodeAuth.ORIGIN,
    private val userAgent: String = OpenCodeAuth.DEFAULT_USER_AGENT,
    private val clock: () -> Long = System::currentTimeMillis,
    private val sleep: suspend (Long) -> Unit = { delay(it) },
) {
    suspend fun requestDeviceCode(): OpenCodeDeviceCode {
        val body = post("$console$DEVICE_CODE_PATH", jsonBody {
            put("client_id", CLIENT_ID)
            put("supports_org_scope", true)
        }).requireSuccess()
        return OpenCodeDeviceCode(
            userCode = body.text("user_code") ?: throw malformed(),
            verificationUrl = verificationUrl(body.text("verification_uri_complete") ?: body.text("verification_uri") ?: throw malformed()),
            deviceCode = body.text("device_code") ?: throw malformed(),
            intervalSeconds = body.interval() ?: DEFAULT_INTERVAL_SECONDS,
            expiresInMillis = (body.int("expires_in") ?: DEFAULT_LIFETIME_SECONDS) * MILLIS_PER_SECOND,
        )
    }

    suspend fun awaitSignIn(code: OpenCodeDeviceCode): OpenCodeAuth {
        val deadline = clock() + code.expiresInMillis
        var intervalSeconds = code.intervalSeconds
        val request = jsonBody {
            put("grant_type", DEVICE_GRANT_TYPE)
            put("device_code", code.deviceCode)
            put("client_id", CLIENT_ID)
        }
        while (clock() < deadline) {
            sleep(intervalSeconds * MILLIS_PER_SECOND)
            val reply = post("$console$DEVICE_TOKEN_PATH", request)
            val body = reply.json()
            if (body != null && body.text("access_token") != null) return credential(body)
            val error = body?.text("error")
            when (error) {
                PENDING -> Unit
                SLOW_DOWN -> intervalSeconds += SLOW_DOWN_STEP_SECONDS
                null -> reply.requireSuccess()
                else -> throw ProviderException.InvalidConfiguration("Device authorization failed: $error")
            }
        }
        throw ProviderException.InvalidConfiguration("Sign in timed out")
    }

    suspend fun refresh(auth: OpenCodeAuth): OpenCodeAuth {
        val reply = post("$console$DEVICE_TOKEN_PATH", jsonBody {
            put("grant_type", "refresh_token")
            put("refresh_token", auth.refreshToken)
            put("client_id", CLIENT_ID)
        })
        if (reply.code == HTTP_BAD_REQUEST && reply.json()?.text("error") == INVALID_GRANT) {
            throw ProviderException.InvalidConfiguration(SESSION_EXPIRED)
        }
        val tokens = reply.requireSuccess()
        return token(auth, tokens)
    }

    /** Best effort: an unrevoked token simply expires unused. */
    suspend fun revoke(auth: OpenCodeAuth) {
        if (auth.refreshToken.isBlank()) return
        val form = FormBody.Builder()
            .add("token", auth.refreshToken)
            .add("token_type_hint", "refresh_token")
            .add("client_id", CLIENT_ID)
            .build()
        try {
            post("$console$REVOKE_PATH", form)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // The refresh token expires unused anyway.
        }
    }

    private suspend fun credential(tokens: JsonObject): OpenCodeAuth {
        val accessToken = tokens.text("access_token") ?: throw malformed()
        val user = get("$console$USER_PATH", accessToken)
        val orgs = getArray("$console$ORGS_PATH", accessToken)
        val orgId = tokens.text("org_id")
        val org = chooseOrg(orgs, orgId)
        if (orgId != null && org == null) throw malformed()
        return OpenCodeAuth(
            mode = OpenCodeMode.ACCOUNT,
            accessToken = accessToken,
            refreshToken = tokens.text("refresh_token") ?: throw malformed(),
            expiresAtMillis = clock() + (tokens.int("expires_in") ?: DEFAULT_LIFETIME_SECONDS) * MILLIS_PER_SECOND,
            accountId = user?.text("id").orEmpty(),
            email = user?.text("email").orEmpty(),
            orgId = org?.id,
            orgName = org?.name,
        )
    }

    private fun token(previous: OpenCodeAuth, tokens: JsonObject): OpenCodeAuth {
        val accessToken = tokens.text("access_token") ?: throw malformed()
        val orgId = tokens.text("org_id") ?: previous.orgId
        return previous.copy(
            mode = OpenCodeMode.ACCOUNT,
            accessToken = accessToken,
            refreshToken = tokens.text("refresh_token") ?: previous.refreshToken,
            expiresAtMillis = clock() + (tokens.int("expires_in") ?: DEFAULT_LIFETIME_SECONDS) * MILLIS_PER_SECOND,
            orgId = orgId,
            orgName = if (orgId == previous.orgId) previous.orgName else orgId,
        )
    }

    /** The token's organization when it names one, otherwise the first one by name, then by id. */
    internal fun chooseOrg(orgs: List<OpenCodeOrg>, orgId: String?): OpenCodeOrg? =
        if (orgId != null) orgs.firstOrNull { it.id == orgId } else orgs.sortedWith(compareBy({ it.name }, { it.id })).firstOrNull()

    private suspend fun get(url: String, accessToken: String): JsonObject? =
        request(url, accessToken) { reply -> if (reply.code in HTTP_SUCCESS) reply.json() else null }

    private suspend fun getArray(url: String, accessToken: String): List<OpenCodeOrg> =
        request(url, accessToken) { reply ->
            reply.requireJson() as? JsonArray
        }.orEmpty().mapNotNull { element ->
            val item = element as? JsonObject ?: return@mapNotNull null
            val id = item.text("id") ?: return@mapNotNull null
            OpenCodeOrg(id = id, name = item.text("name") ?: id)
        }

    private suspend fun <T> request(url: String, accessToken: String, read: (Reply) -> T): T = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).get().headers(accessToken).build()
        try {
            httpClients.current().newCall(request).executeCancellable { response ->
                read(Reply(response.code, response.body.string()))
            }
        } catch (e: IOException) {
            throw ProviderException.Network(e)
        }
    }

    private fun Request.Builder.headers(accessToken: String): Request.Builder = this
        .header("Authorization", "Bearer $accessToken")
        .header("Accept", "application/json")
        .header("User-Agent", userAgent)

    private suspend fun post(url: String, body: RequestBody): Reply = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).post(body)
            .header("Accept", "application/json")
            .header("User-Agent", userAgent)
            .build()
        try {
            httpClients.current().newCall(request).executeCancellable { Reply(it.code, it.body.string()) }
        } catch (e: IOException) {
            throw ProviderException.Network(e)
        }
    }

    private fun verificationUrl(raw: String): String = if (raw.startsWith("http://") || raw.startsWith("https://")) raw else origin + raw

    private fun JsonObject.interval(): Long? = (this["interval"] as? JsonPrimitive)?.contentOrNull?.trim()?.toLongOrNull()

    private fun jsonBody(build: JsonObjectBuilder.() -> Unit): RequestBody =
        buildJsonObject(build).toString().toRequestBody(JSON_MEDIA_TYPE)

    private fun malformed() = ProviderException.MalformedResponse(MALFORMED_MESSAGE)

    private class Reply(val code: Int, val text: String) {
        fun json(): JsonObject? = try {
            wireJson.parseToJsonElement(text).jsonObject
        } catch (e: SerializationException) {
            null
        } catch (e: IllegalArgumentException) {
            null
        }

        fun requireJson(): JsonElement {
            if (code !in HTTP_SUCCESS) throw ProviderException.Http(code, "HTTP $code: ${text.take(ERROR_PREVIEW_CHARS)}")
            return try {
                wireJson.parseToJsonElement(text)
            } catch (e: SerializationException) {
                throw ProviderException.MalformedResponse(MALFORMED_MESSAGE)
            } catch (e: IllegalArgumentException) {
                throw ProviderException.MalformedResponse(MALFORMED_MESSAGE)
            }
        }

        fun requireSuccess(): JsonObject {
            if (code !in HTTP_SUCCESS) throw ProviderException.Http(code, "HTTP $code: ${text.take(ERROR_PREVIEW_CHARS)}")
            return json() ?: throw ProviderException.MalformedResponse(MALFORMED_MESSAGE)
        }
    }

    private val console: String get() = "$origin/console"

    companion object {
        const val CLIENT_ID = "opencode-cli"
        const val SESSION_EXPIRED = "OpenCode session expired, sign in again"
        private const val MALFORMED_MESSAGE = "Unexpected sign in response"
        private const val DEVICE_CODE_PATH = "/auth/device/code"
        private const val DEVICE_TOKEN_PATH = "/auth/device/token"
        private const val REVOKE_PATH = "/auth/oauth/revoke"
        private const val USER_PATH = "/api/user"
        private const val ORGS_PATH = "/api/orgs"
        private const val DEVICE_GRANT_TYPE = "urn:ietf:params:oauth:grant-type:device_code"
        private const val PENDING = "authorization_pending"
        private const val SLOW_DOWN = "slow_down"
        private const val INVALID_GRANT = "invalid_grant"
        private const val SLOW_DOWN_STEP_SECONDS = 5L
        private const val DEFAULT_INTERVAL_SECONDS = 5L
        private const val DEFAULT_LIFETIME_SECONDS = 3600
        private const val MILLIS_PER_SECOND = 1000L
        private const val ERROR_PREVIEW_CHARS = 300
        private const val HTTP_BAD_REQUEST = 400
        private val HTTP_SUCCESS = 200..299
    }
}

internal data class OpenCodeOrg(val id: String, val name: String)
