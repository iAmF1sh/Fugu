package dev.fish.fugu.conversation

import dev.fish.fugu.llm.OpenCodeFailure
import dev.fish.fugu.llm.ProviderException
import dev.fish.fugu.llm.auth.OpenCodeAuthClient
import dev.fish.fugu.net.NetworkFailureKind

data class StoredNetworkError(val kind: NetworkFailureKind, val detail: String)

object ReplyErrors {
    private const val NETWORK_PREFIX = "network."
    private const val OPENCODE_PREFIX = "opencode."
    private const val SEPARATOR = ": "
    private const val DETAIL_MAX_CHARS = 200

    fun encode(failure: Exception): String = when (failure) {
        is ProviderException.Network -> "$NETWORK_PREFIX${failure.kind.name.lowercase()}$SEPARATOR${detailOf(failure)}"
        is ProviderException.Http -> failure.opencode?.let { "$OPENCODE_PREFIX${it.wire}" } ?: (failure.message ?: failure.javaClass.simpleName)
        is ProviderException.InvalidConfiguration -> if (failure.message == OpenCodeAuthClient.SESSION_EXPIRED) "$OPENCODE_PREFIX${OpenCodeFailure.SIGN_IN.wire}" else failure.message ?: failure.javaClass.simpleName
        else -> failure.message ?: failure.javaClass.simpleName
    }

    fun decodeNetwork(stored: String): StoredNetworkError? {
        if (!stored.startsWith(NETWORK_PREFIX) || SEPARATOR !in stored) return null
        val kindName = stored.removePrefix(NETWORK_PREFIX).substringBefore(SEPARATOR)
        val kind = NetworkFailureKind.entries.firstOrNull { it.name.lowercase() == kindName } ?: return null
        return StoredNetworkError(kind, stored.substringAfter(SEPARATOR))
    }

    fun decodeOpenCode(stored: String): OpenCodeFailure? {
        if (!stored.startsWith(OPENCODE_PREFIX)) return null
        return OpenCodeFailure.fromWire(stored.removePrefix(OPENCODE_PREFIX))
    }

    private fun detailOf(failure: ProviderException.Network): String {
        val cause = failure.cause ?: failure
        return listOfNotNull(cause.javaClass.simpleName, cause.message?.takeIf { it.isNotBlank() })
            .joinToString(SEPARATOR)
            .take(DETAIL_MAX_CHARS)
    }
}
