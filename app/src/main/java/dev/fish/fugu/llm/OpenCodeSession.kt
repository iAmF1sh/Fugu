package dev.fish.fugu.llm

import java.security.MessageDigest

/**
 * Stable OpenCode session id of a chat: one id per conversation, derived from the chat id so it
 * needs no storage. OpenCode ties prompt caching and Go routing to it.
 */
object OpenCodeSession {
    private const val PREFIX = "ses_"
    private const val HEX_CHARS = 32

    fun of(chatId: String): String = PREFIX + digest(chatId).take(HEX_CHARS)

    private fun digest(text: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
    }
}
