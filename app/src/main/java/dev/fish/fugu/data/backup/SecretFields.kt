package dev.fish.fugu.data.backup

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

object SecretFields {
    private val json = Json
    private val secretHeader = Regex("(?i)auth|key|token|secret")

    fun strip(raw: String): String = rewrite(raw, ::stripped)

    fun fill(imported: String, current: String?): String = rewrite(imported) { element ->
        val old = current?.let { runCatching { json.parseToJsonElement(it) }.getOrNull() }
        filled(element, old)
    }

    private fun rewrite(raw: String, change: (JsonElement) -> JsonElement): String {
        val element = runCatching { json.parseToJsonElement(raw) }.getOrNull()
        if (element !is JsonObject && element !is JsonArray) return raw
        return json.encodeToString(JsonElement.serializer(), change(element))
    }

    private fun stripped(element: JsonElement, parentKey: String? = null): JsonElement = when (element) {
        is JsonObject -> {
            val hideValue = hidesValue(element)
            JsonObject(element.mapValues { (key, value) -> if (isSecretString(key, value, hideValue, parentKey)) JsonPrimitive("") else stripped(value, key) })
        }
        is JsonArray -> JsonArray(element.map { stripped(it, parentKey) })
        else -> element
    }

    private fun filled(imported: JsonElement, current: JsonElement?, parentKey: String? = null): JsonElement = when {
        imported is JsonObject && current is JsonObject -> {
            val hideValue = hidesValue(imported)
            JsonObject(
                imported.mapValues { (key, value) ->
                    val old = current[key]
                    val blank = isSecretString(key, value, hideValue, parentKey) && (value as JsonPrimitive).content.isEmpty()
                    if (blank && old is JsonPrimitive && old.isString) old else filled(value, old, key)
                },
            )
        }
        imported is JsonArray && current is JsonArray -> {
            val byId = current.filterIsInstance<JsonObject>().associateBy { idOf(it) }
            JsonArray(
                imported.mapIndexed { index, item ->
                    val id = (item as? JsonObject)?.let(::idOf)
                    filled(item, if (id != null) byId[id] else current.getOrNull(index), parentKey)
                },
            )
        }
        else -> imported
    }

    private fun idOf(item: JsonObject): String? = (item["id"] as? JsonPrimitive)?.contentOrNull

    private fun hidesValue(item: JsonObject): Boolean =
        (item["name"] as? JsonPrimitive)?.contentOrNull?.let { secretHeader.containsMatchIn(it) } == true

    private fun isSecretString(key: String, value: JsonElement, hideValue: Boolean, parentKey: String? = null): Boolean {
        if (value !is JsonPrimitive || !value.isString) return false
        val name = key.lowercase()
        return "apikey" in name || "secret" in name || name.endsWith("accesstoken") || name.endsWith("refreshtoken") ||
            (hideValue && name == "value") ||
            (name == "value" && parentKey == "keys")
    }
}
