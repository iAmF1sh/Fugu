package dev.fish.fugu.llm

import dev.fish.fugu.llm.wire.wireJson
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

/** OpenCode refusals the app tells apart from a plain HTTP error. */
enum class OpenCodeFailure(val wire: String) {
    FREE_LIMIT("free-limit"),
    GO_LIMIT("go-limit"),
    BUDGET("budget"),
    FREE_MODELS_ONLY("free-only"),
    SIGN_IN("sign-in"),
    ;

    companion object {
        fun fromWire(value: String): OpenCodeFailure? = entries.firstOrNull { it.wire == value }
    }
}

/**
 * Reads OpenCode's error bodies: `{"type":"error","error":{"type":"FreeUsageLimitError","message":"…"}}`
 * and the plain OpenAI-shaped replies of the inference endpoints.
 */
object OpenCodeErrors {
    private const val FREE_USAGE = "FreeUsageLimitError"
    private const val GO_USAGE = "GoUsageLimitError"
    private const val BUDGET_LIMIT = "BudgetLimitError"
    private const val CREDIT_LIMIT = "CreditLimitExceeded"
    private const val HTTP_UNAUTHORIZED = 401
    private const val HTTP_PAYMENT_REQUIRED = 402
    private const val HTTP_FORBIDDEN = 403
    private const val FREE_TIER_ERROR = "FreeTierError"
    private const val ERROR = "error"
    private const val MESSAGE = "message"
    private const val TYPE = "type"
    private const val FREE = "free"
    private const val OPENCODE = "opencode"
    private val FREE_ONLY_MARKERS = listOf("from within opencode", "free-tier chat models")

    fun classify(code: Int, body: String, account: Boolean): OpenCodeFailure? {
        val parsed = parse(body)
        return when (errorType(parsed)) {
            FREE_USAGE -> OpenCodeFailure.FREE_LIMIT
            GO_USAGE -> OpenCodeFailure.GO_LIMIT
            BUDGET_LIMIT, CREDIT_LIMIT -> OpenCodeFailure.BUDGET
            else -> when {
                code == HTTP_UNAUTHORIZED && account -> OpenCodeFailure.SIGN_IN
                code == HTTP_FORBIDDEN && freeModelsOnly(parsed) -> OpenCodeFailure.FREE_MODELS_ONLY
                // A paid model on an empty workspace balance answers 402 with a plain message.
                code == HTTP_PAYMENT_REQUIRED -> OpenCodeFailure.BUDGET
                code == HTTP_FORBIDDEN && errorType(parsed) == FREE_TIER_ERROR -> OpenCodeFailure.FREE_MODELS_ONLY
                else -> null
            }
        }
    }

    private fun parse(body: String): JsonObject? = runCatching { wireJson.parseToJsonElement(body).jsonObject }.getOrNull()

    private fun errorType(root: JsonObject?): String? {
        val error = root?.get(ERROR) as? JsonObject ?: return null
        return (error[TYPE] as? JsonPrimitive)?.contentOrNull
    }

    private fun freeModelsOnly(root: JsonObject?): Boolean {
        val message = messageOf(root).lowercase()
        if (FREE_ONLY_MARKERS.any { it in message }) return true
        return FREE in message && OPENCODE in message
    }

    private fun messageOf(root: JsonObject?): String = when (val error = root?.get(ERROR)) {
        is JsonObject -> (error[MESSAGE] as? JsonPrimitive)?.contentOrNull.orEmpty()
        is JsonPrimitive -> error.contentOrNull.orEmpty()
        else -> (root?.get(MESSAGE) as? JsonPrimitive)?.contentOrNull.orEmpty()
    }
}
