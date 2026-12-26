package dev.fish.fugu.data.settings

import kotlinx.serialization.Serializable

/**
 * Tokens of an OpenCode Console sign in, the same way [ChatGptAuth] holds a ChatGPT subscription.
 *
 * A profile with this set is a signed in account: requests carry its access token and, when known,
 * its workspace. Without the tokens the profile has no way to call OpenCode.
 */
@Serializable
data class OpenCodeAuth(
    val accessToken: String = "",
    val refreshToken: String = "",
    val expiresAtMillis: Long = 0,
    val accountId: String = "",
    val email: String = "",
    val orgId: String? = null,
    val orgName: String? = null,
) {
    val isSignedIn: Boolean get() = accessToken.isNotBlank()

    fun bearerToken(): String = accessToken

    fun expiresWithin(marginMillis: Long, nowMillis: Long): Boolean = expiresAtMillis - nowMillis <= marginMillis

    companion object {
        const val ORIGIN = "https://opencode.ai"
        const val CONSOLE = "$ORIGIN/console"
        const val INFERENCE_OPENAI = "$ORIGIN/inference/openai/v1"
        const val DEFAULT_USER_AGENT = "opencode/latest/2.6.3/cli"
    }
}
