package dev.fish.fugu.subagents

import dev.fish.fugu.data.settings.ToolPermission
import dev.fish.fugu.data.settings.ToolSettings
import dev.fish.fugu.mcp.McpTool
import dev.fish.fugu.tools.AskUserTool
import dev.fish.fugu.tools.ReadScreenTool
import dev.fish.fugu.tools.ShowChartTool
import dev.fish.fugu.tools.ShowDiagramTool
import dev.fish.fugu.tools.ShowUiTool
import dev.fish.fugu.tools.TodoWriteTool
import dev.fish.fugu.tools.Tool
import dev.fish.fugu.tools.ToolRegistry
import dev.fish.fugu.tools.UseSkillTool
import dev.fish.fugu.tools.agents.CheckSubagentsTool
import dev.fish.fugu.tools.agents.RunSubagentTool
import dev.fish.fugu.tools.agents.RunSwarmTool
import dev.fish.fugu.tools.agents.StopSubagentTool
import dev.fish.fugu.tools.chats.ListChatsTool
import dev.fish.fugu.tools.chats.ReadChatTool
import dev.fish.fugu.tools.chats.SearchMessagesTool
import dev.fish.fugu.tools.files.ListFilesTool
import dev.fish.fugu.tools.files.ReadFileTool
import dev.fish.fugu.tools.files.SendFilesTool
import dev.fish.fugu.tools.memory.MemoryDeleteTool
import dev.fish.fugu.tools.memory.MemorySaveTool
import dev.fish.fugu.tools.memory.MemorySearchTool
import dev.fish.fugu.tools.memory.MemoryUpdateTool
import dev.fish.fugu.tools.phone.PhoneHandoffTool
import dev.fish.fugu.tools.reminders.CancelReminderTool
import dev.fish.fugu.tools.reminders.ListRemindersTool
import dev.fish.fugu.tools.reminders.SetAlarmTool
import dev.fish.fugu.tools.reminders.SetReminderTool
import dev.fish.fugu.tools.reminders.SetTimerTool
import dev.fish.fugu.tools.weather.WeatherTool
import dev.fish.fugu.tools.web.ReadWebpageTool
import dev.fish.fugu.tools.web.WebSearchTool

object SubagentPermissions {
    private val WITHHELD = setOf(
        RunSubagentTool.NAME, RunSwarmTool.NAME, StopSubagentTool.NAME, CheckSubagentsTool.NAME,
        AskUserTool.NAME, PhoneHandoffTool.NAME, ShowUiTool.NAME, ShowChartTool.NAME, ShowDiagramTool.NAME, SendFilesTool.NAME,
        MemorySaveTool.NAME, MemoryUpdateTool.NAME, MemoryDeleteTool.NAME,
        SetReminderTool.NAME, CancelReminderTool.NAME, SetAlarmTool.NAME, SetTimerTool.NAME,
    )

    private val READING = setOf(
        WebSearchTool.NAME, ReadWebpageTool.NAME, WeatherTool.NAME, ReadScreenTool.NAME,
        ListFilesTool.NAME, ReadFileTool.NAME, ListChatsTool.NAME, ReadChatTool.NAME, SearchMessagesTool.NAME,
        MemorySearchTool.NAME, ListRemindersTool.NAME, UseSkillTool.NAME, TodoWriteTool.NAME,
    )

    fun settle(registry: ToolRegistry, caller: ToolSettings, own: ToolSettings, readOnly: Boolean): ToolSettings {
        val permissions = registry.all.associate { tool ->
            val allowed = tool.spec.name !in WITHHELD && (!readOnly || reads(tool))
            tool.spec.name to if (allowed) minOf(registry.permission(tool, caller), registry.permission(tool, own)) else ToolPermission.OFF
        }
        return caller.copy(permissions = permissions)
    }

    private fun reads(tool: Tool): Boolean = tool.spec.name in READING || (tool is McpTool && tool.remote.readOnly)
}
