package dev.fish.fugu.conversation

import dev.fish.fugu.mcp.McpTool
import dev.fish.fugu.tools.chats.ExportChatTool
import dev.fish.fugu.tools.chats.ListChatsTool
import dev.fish.fugu.tools.chats.ReadChatTool
import dev.fish.fugu.tools.chats.SearchMessagesTool
import dev.fish.fugu.tools.files.EditFileTool
import dev.fish.fugu.tools.files.ListFilesTool
import dev.fish.fugu.tools.files.ReadFileTool
import dev.fish.fugu.tools.files.SendFilesTool
import dev.fish.fugu.tools.files.WriteFileTool
import dev.fish.fugu.tools.memory.MemoryDeleteTool
import dev.fish.fugu.tools.memory.MemorySaveTool
import dev.fish.fugu.tools.memory.MemorySearchTool
import dev.fish.fugu.tools.memory.MemoryUpdateTool
import dev.fish.fugu.tools.phone.PhoneActionTool
import dev.fish.fugu.tools.phone.PhoneScreenTool
import dev.fish.fugu.tools.phone.PhoneScreenshotTool
import dev.fish.fugu.tools.system.RunCommandTool
import dev.fish.fugu.tools.system.RunPythonTool

object ApprovalRisk {
    private val SENSITIVE_TOOLS = setOf(
        RunCommandTool.NAME,
        RunPythonTool.NAME,
        WriteFileTool.NAME,
        EditFileTool.NAME,
        PhoneScreenTool.NAME,
        PhoneScreenshotTool.NAME,
        PhoneActionTool.NAME,
    )

    private val PRIVATE_TOOLS = setOf(
        ListFilesTool.NAME,
        ReadFileTool.NAME,
        SendFilesTool.NAME,
        MemorySaveTool.NAME,
        MemoryUpdateTool.NAME,
        MemoryDeleteTool.NAME,
        MemorySearchTool.NAME,
        ListChatsTool.NAME,
        ReadChatTool.NAME,
        SearchMessagesTool.NAME,
        ExportChatTool.NAME,
    )

    fun requiresUnlock(toolName: String): Boolean = toolName in SENSITIVE_TOOLS || McpTool.isMcpName(toolName)

    fun requiresConfirmationWhenLocked(toolName: String): Boolean = requiresUnlock(toolName) || toolName in PRIVATE_TOOLS
}
