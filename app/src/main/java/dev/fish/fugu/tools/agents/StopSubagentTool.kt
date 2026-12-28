package dev.fish.fugu.tools.agents

import dev.fish.fugu.data.settings.ToolSettings
import dev.fish.fugu.llm.ToolSpec
import dev.fish.fugu.tools.ContextualTool
import dev.fish.fugu.tools.ToolContext
import dev.fish.fugu.tools.ToolOutcome
import dev.fish.fugu.tools.objectSchema
import dev.fish.fugu.tools.requireString
import dev.fish.fugu.tools.stringProperty
import kotlinx.serialization.json.JsonObject

class StopSubagentTool : ContextualTool {
    override val spec = ToolSpec(
        name = NAME,
        description = "Stops a working subagent of this chat when its result is no longer needed or it went the wrong way.",
        parameters = objectSchema(required = listOf("id")) {
            stringProperty("id", "Id that ${RunSubagentTool.NAME} returned")
        },
    )

    override suspend fun execute(arguments: JsonObject, settings: ToolSettings, context: ToolContext): ToolOutcome {
        val launcher = context.subagents ?: return ToolOutcome.error(RunSubagentTool.UNAVAILABLE)
        val id = arguments.requireString("id")
        return if (launcher.stop(id)) ToolOutcome("Stopped. See what it had with ${CheckSubagentsTool.NAME} and this id.") else ToolOutcome.error("No running subagent with this id in this chat")
    }

    companion object {
        const val NAME = "stop_subagent"
    }
}
