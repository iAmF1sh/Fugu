package dev.fish.fugu.subagents

import dev.fish.fugu.data.settings.ToolFilter
import dev.fish.fugu.data.settings.ToolListMode
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class ToolLimits(val only: Set<String> = emptySet(), val without: Set<String> = emptySet()) {
    val isEmpty: Boolean get() = only.isEmpty() && without.isEmpty()

    val filters: List<ToolFilter>
        get() = listOfNotNull(
            ToolFilter(ToolListMode.ONLY, only).takeIf { only.isNotEmpty() },
            ToolFilter(ToolListMode.EXCEPT, without).takeIf { without.isNotEmpty() },
        )

    fun encode(): String? = if (isEmpty) null else Json.encodeToString(serializer(), this)

    companion object {
        fun decode(stored: String?): ToolLimits = stored?.let { Json.decodeFromString(serializer(), it) } ?: ToolLimits()
    }
}
