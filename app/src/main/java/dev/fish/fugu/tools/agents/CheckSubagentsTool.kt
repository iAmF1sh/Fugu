package dev.fish.fugu.tools.agents

import dev.fish.fugu.data.settings.ToolSettings
import dev.fish.fugu.llm.ToolSpec
import dev.fish.fugu.subagents.SubagentProgress
import dev.fish.fugu.tools.ContextualTool
import dev.fish.fugu.tools.ToolContext
import dev.fish.fugu.tools.ToolOutcome
import dev.fish.fugu.tools.booleanProperty
import dev.fish.fugu.tools.integerProperty
import dev.fish.fugu.tools.objectSchema
import dev.fish.fugu.tools.optionalBoolean
import dev.fish.fugu.tools.optionalInt
import dev.fish.fugu.tools.optionalString
import dev.fish.fugu.tools.stringProperty
import kotlinx.serialization.json.JsonObject

class CheckSubagentsTool : ContextualTool {
    override val spec = ToolSpec(
        name = NAME,
        description = "Shows how the subagents of this chat are doing: state, time, number of tool calls and what each does right now. " +
            "With id it opens the work of one: its task, its latest steps with results and its last words. " +
            "Use it when the user asks how it goes, or to decide whether to steer one with ${RunSubagentTool.NAME} and resume, or to stop it. " +
            "It is not for waiting: reports come to you by themselves. A second check in the same reply waits up to a minute for news.",
        parameters = objectSchema(required = emptyList()) {
            stringProperty("id", "Id of one subagent to look into, leave out for all")
            integerProperty("steps", "With id: how many of its latest steps to show, default ${SubagentProgress.DEFAULT_STEPS}", minimum = 1, maximum = SubagentProgress.MAX_STEPS)
            booleanProperty("picture", "With id: attach a picture of its screen, to see for yourself what it sees. Costs tokens, so only when it matters")
        },
    )

    override val timeoutMs = TIMEOUT_MS

    override suspend fun execute(arguments: JsonObject, settings: ToolSettings, context: ToolContext): ToolOutcome {
        val launcher = context.subagents ?: return ToolOutcome.error(RunSubagentTool.UNAVAILABLE)
        val steps = (arguments.optionalInt("steps") ?: SubagentProgress.DEFAULT_STEPS).coerceIn(1, SubagentProgress.MAX_STEPS)
        val id = arguments.optionalString("id")
        val report = launcher.check(id, steps) ?: return ToolOutcome.error("No subagent with this id in this chat. Call $NAME without id to list them")
        val picture = if (id != null && arguments.optionalBoolean("picture") == true) launcher.picture(id) else null
        return ToolOutcome(report, attachments = listOfNotNull(picture))
    }

    companion object {
        const val NAME = "check_subagents"
        private const val TIMEOUT_MS = 90_000L
    }
}
