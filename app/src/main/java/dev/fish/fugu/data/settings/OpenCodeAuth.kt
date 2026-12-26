package dev.fish.fugu.data.settings

import kotlinx.serialization.Serializable

@Serializable
enum class OpenCodeMode { ANONYMOUS, ACCOUNT }

/**
 * Credentials of an OpenCode provider.
 *
 * [OpenCodeMode.ANONYMOUS] needs no sign in: requests go out with the public bearer token and the free models
 * of the shared pool. [OpenCodeMode.ACCOUNT] carries the tokens of an OpenCode Console sign in.
 */
@Serializable
data class OpenCodeAuth(
    val mode: OpenCodeMode = OpenCodeMode.ANONYMOUS,
    val accessToken: String = "",
    val refreshToken: String = "",
    val expiresAtMillis: Long = 0,
    val accountId: String = "",
    val email: String = "",
    val orgId: String? = null,
    val orgName: String? = null,
) {
    val isAccount: Boolean get() = mode == OpenCodeMode.ACCOUNT

    val isSignedIn: Boolean get() = isAccount && accessToken.isNotBlank()

    fun bearerToken(): String = if (isAccount) accessToken else PUBLIC_KEY

    fun expiresWithin(marginMillis: Long, nowMillis: Long): Boolean = expiresAtMillis - nowMillis <= marginMillis

    companion object {
        const val ORIGIN = "https://opencode.ai"
        const val CONSOLE = "$ORIGIN/console"
        const val INFERENCE_OPENAI = "$ORIGIN/inference/openai/v1"
        const val PUBLIC_KEY = "public"
        const val DEFAULT_USER_AGENT = "opencode/latest/2.6.3/cli"

        fun anonymous() = OpenCodeAuth(mode = OpenCodeMode.ANONYMOUS)
    }
}
