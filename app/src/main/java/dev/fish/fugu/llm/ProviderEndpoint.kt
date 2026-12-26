package dev.fish.fugu.llm

import dev.fish.fugu.data.settings.ApiFormat
import dev.fish.fugu.data.settings.ChatGptAuth
import dev.fish.fugu.data.settings.OpenCodeAuth
import dev.fish.fugu.data.settings.ProviderProfile
import dev.fish.fugu.net.NetworkFailureKind
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request

class ProviderEndpoint(
    private val provider: ProviderProfile,
    private val key: String = provider.keyPool.firstOrNull()?.value.orEmpty(),
    private val sessionId: String? = null,
) {
    private val base: HttpUrl = normalizeBase(provider.baseUrl)
        ?: throw ProviderException.InvalidConfiguration("Invalid provider address: ${provider.baseUrl}")

    fun url(path: String): HttpUrl = base.newBuilder().addPathSegments(path).build()

    /** A path from the site root, for OpenCode endpoints that live outside the provider's base path. */
    fun rootUrl(path: String): HttpUrl = base.newBuilder().encodedPath("/").query(null).addPathSegments(path).build()

    fun authorizedRequest(path: String): Request.Builder = authorizedRequest(url(path))

    fun authorizedRequest(url: HttpUrl): Request.Builder {
        val builder = Request.Builder().url(url)
        val secret = key.trim()
        val openCode = provider.opencodeAuth
        if (openCode != null) {
            builder.openCodeHeaders(openCode, sessionId)
        } else when (provider.format) {
            ApiFormat.OPENAI -> if (secret.isNotEmpty()) builder.header("Authorization", "Bearer $secret")
            ApiFormat.OPENAI_RESPONSES -> provider.chatGptAuth?.let { builder.chatGptHeaders(it) }
                ?: if (secret.isNotEmpty()) builder.header("Authorization", "Bearer $secret") else Unit
            ApiFormat.ANTHROPIC -> {
                if (secret.isNotEmpty()) builder.header("x-api-key", secret)
                builder.header("anthropic-version", ANTHROPIC_VERSION)
            }
            ApiFormat.GEMINI -> if (secret.isNotEmpty()) builder.header("x-goog-api-key", secret)
            ApiFormat.ELEVENLABS -> if (secret.isNotEmpty()) builder.header("xi-api-key", secret)
            ApiFormat.DEEPSEEK -> if (secret.isNotEmpty()) builder.header("Authorization", "Bearer $secret")
        }
        provider.extraHeaders.filter { it.name.isNotBlank() }.forEach { builder.header(it.name.trim(), it.value) }
        if (openCode != null && provider.extraHeaders.none { it.name.trim().equals(USER_AGENT_HEADER, ignoreCase = true) }) {
            builder.header(USER_AGENT_HEADER, OpenCodeAuth.DEFAULT_USER_AGENT)
        }
        return builder
    }

    private companion object {
        const val ANTHROPIC_VERSION = "2023-06-01"
        const val ORIGINATOR = "md3_agent"
        const val RESPONSES_BETA = "responses=experimental"
        const val USER_AGENT_HEADER = "User-Agent"
        const val SESSION_HEADER = "x-opencode-session"
        const val ORG_HEADER = "x-opencode-org-id"
        val KNOWN_ENDPOINT_SUFFIXES = listOf("/chat/completions", "/responses", "/messages", "/models", "/")

        fun Request.Builder.chatGptHeaders(auth: ChatGptAuth): Request.Builder = this
            .header("Authorization", "Bearer ${auth.accessToken}")
            .header("chatgpt-account-id", auth.accountId)
            .header("originator", ORIGINATOR)
            .header("OpenAI-Beta", RESPONSES_BETA)

        /** Anonymous access uses the public bearer token; an account adds its workspace and session. */
        fun Request.Builder.openCodeHeaders(auth: OpenCodeAuth, sessionId: String?): Request.Builder {
            header("Authorization", "Bearer ${auth.bearerToken()}")
            if (auth.isAccount) auth.orgId?.takeIf { it.isNotBlank() }?.let { header(ORG_HEADER, it) }
            sessionId?.takeIf { it.isNotBlank() }?.let { header(SESSION_HEADER, it) }
            return this
        }

        fun normalizeBase(raw: String): HttpUrl? {
            var trimmed = raw.trim()
            KNOWN_ENDPOINT_SUFFIXES.forEach { suffix -> trimmed = trimmed.removeSuffix(suffix) }
            return trimmed.toHttpUrlOrNull()
        }
    }
}

sealed class ProviderException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class InvalidConfiguration(message: String) : ProviderException(message)
    class Http(
        val code: Int,
        message: String,
        val retryAfterMs: Long? = null,
        val opencode: OpenCodeFailure? = null,
    ) : ProviderException(message)

    class Network(cause: Throwable, val kind: NetworkFailureKind = NetworkFailureKind.of(cause)) : ProviderException(cause.message ?: "Network error", cause)
    class MalformedResponse(message: String) : ProviderException(message)
}
