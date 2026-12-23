package dev.fish.fugu.feature.mode

import dev.fish.fugu.data.settings.ModeSettings
import dev.fish.fugu.data.settings.ToolPermission
import dev.fish.fugu.data.settings.ToolSettings
import dev.fish.fugu.tools.phone.PhoneActionTool
import dev.fish.fugu.tools.phone.PhoneHandoffTool
import dev.fish.fugu.tools.phone.PhoneScreenTool
import dev.fish.fugu.tools.phone.PhoneScreenshotTool
import dev.fish.fugu.tools.system.RunCommandTool
import dev.fish.fugu.tools.system.RunPythonTool
import dev.fish.fugu.tools.system.StopCommandTool

private val PHONE_CONTROL_TOOLS = setOf(PhoneScreenTool.NAME, PhoneScreenshotTool.NAME, PhoneActionTool.NAME, PhoneHandoffTool.NAME)
private val SHELL_AND_FILES_TOOLS = setOf(RunCommandTool.NAME, StopCommandTool.NAME, RunPythonTool.NAME)

fun ToolSettings.followingMode(previous: ModeSettings, current: ModeSettings): ToolSettings =
    following(PHONE_CONTROL_TOOLS, previous.phoneControl, current.phoneControl)
        .following(SHELL_AND_FILES_TOOLS, previous.shellAndFiles, current.shellAndFiles)

private fun ToolSettings.following(tools: Set<String>, wasOn: Boolean, isOn: Boolean): ToolSettings = when {
    wasOn == isOn -> this
    isOn -> copy(permissions = permissions.filterNot { (name, permission) -> name in tools && permission == ToolPermission.OFF })
    else -> copy(permissions = permissions + tools.filter { it !in permissions }.associateWith { ToolPermission.OFF })
}
