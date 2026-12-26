package dev.fish.fugu.llm.models

import dev.fish.fugu.llm.wire.obj
import dev.fish.fugu.llm.wire.text
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull

/**
 * Reads OpenCode's model catalogs: the public inference list (`/inference/v1/models`) and the
 * Console list (`/console/api/v1/models`), which is keyed by provider id.
 *
 * Only models that speak Chat Completions on the standard inference base are kept: the other
 * families (Responses, Messages, Gemini, embeddings, media) need a different wire, and Go or
 * connected-provider models live on other base paths the provider's single endpoint can't reach.
 */
object OpenCodeCatalog {
    private const val CHAT_COMPLETIONS = "chat-completions"
    private const val CHAT_TYPE = "chat"
    private const val INFERENCE_BASE = "https://opencode.ai/inference/openai/v1"

    /** Free chat models of the public catalog, the only ones an anonymous request may call. */
    fun freeModels(root: JsonElement): List<ModelInfo> = entriesOf(root)
        .filter { isChat(it) && isFree(it) }
        .mapNotNull(::modelOf)
        .distinctBy { it.id }
        .sortedBy { it.id }

    /**
     * Every paid chat model the workspace can call, from the Console list or an inference list
     * requested with a key. Free ones are left out: other clients are refused them anyway.
     */
    fun accountModels(root: JsonElement): List<ModelInfo> = when (root) {
        is JsonObject -> if ("data" in root) publicEntries(root) else consoleEntries(root)
        is JsonArray -> root.mapNotNull { it as? JsonObject }
        else -> emptyList()
    }.filter { isChat(it) && !isFree(it) }
        .mapNotNull(::modelOf)
        .distinctBy { it.id }
        .sortedBy { it.id }

    private fun publicEntries(root: JsonObject): List<JsonObject> =
        (root["data"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }

    private fun entriesOf(root: JsonElement): List<JsonObject> = when (root) {
        is JsonArray -> root.mapNotNull { it as? JsonObject }
        is JsonObject -> publicEntries(root)
        else -> emptyList()
    }

    private fun consoleEntries(root: JsonObject): List<JsonObject> = root.values
        .mapNotNull { it as? JsonObject }
        .flatMap { provider -> (provider["models"] as? JsonObject)?.values.orEmpty() }
        .mapNotNull { it as? JsonObject }

    private fun isChat(entry: JsonObject): Boolean {
        val type = entry.text("type")
        if (type != null && type != CHAT_TYPE) return false
        val api = entry.obj("api") ?: return true
        val wire = api[CHAT_COMPLETIONS] as? JsonObject ?: return false
        val base = wire.text("base_url")?.trimEnd('/') ?: return true
        return base == INFERENCE_BASE
    }

    private fun isFree(entry: JsonObject): Boolean {
        val cost = entry.obj("cost")?.obj("text") ?: return false
        val input = cost.obj("input")?.price() ?: return false
        val output = cost.obj("output")?.price() ?: return false
        return input == 0.0 && output == 0.0
    }

    private fun JsonObject.price(): Double? = (this["price"] as? JsonPrimitive)?.doubleOrNull

    private fun modelOf(entry: JsonObject): ModelInfo? {
        val base = ModelInfoParser.parse(entry) ?: return null
        val capabilities = entry.obj("capabilities")
        val reasoning = capabilities?.obj("reasoning")
        val efforts = (reasoning?.get("effort") as? JsonArray)
            .orEmpty()
            .mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            .mapNotNull(ReasoningEffort::fromWire)
        val inputs = (entry.obj("modalities")?.get("input") as? JsonArray)
            .orEmpty()
            .mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        return base.copy(
            contextLength = base.contextLength ?: (entry.obj("limit")?.get("context") as? JsonPrimitive)?.intOrNull,
            vision = if (inputs.isEmpty()) base.vision else inputs.any { it.startsWith(IMAGE) },
            reasoning = base.reasoning ?: (reasoning?.get("supported") as? JsonPrimitive)?.booleanOrNull,
            toolUse = base.toolUse ?: (capabilities?.obj("tools")?.get("supported") as? JsonPrimitive)?.booleanOrNull,
            reasoningEfforts = base.reasoningEfforts.ifEmpty { efforts },
            pricing = base.pricing ?: priceOf(entry),
        )
    }

    /** Prices of the catalog are already per million tokens. */
    private fun priceOf(entry: JsonObject): ModelPrice? {
        val text = entry.obj("cost")?.obj("text") ?: return null
        val input = text.obj("input")?.price() ?: return null
        val output = text.obj("output")?.price() ?: return null
        val cached = text.obj("input")?.obj("cache")?.price()
        return ModelPrice(inputPerMillion = input, outputPerMillion = output, cachedPerMillion = cached)
    }

    private const val IMAGE = "image"
}
