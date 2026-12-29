package dev.fish.fugu.tools.phone

import dev.fish.fugu.llm.ToolCall
import dev.fish.fugu.tools.system.RunPythonTool
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

private val PHONE_TOOLS = setOf(PhoneScreenTool.NAME, PhoneScreenshotTool.NAME, PhoneActionTool.NAME, PhoneHandoffTool.NAME)

fun ToolCall.drivesPhone(): Boolean =
    name in PHONE_TOOLS || (name == RunPythonTool.NAME && runCatching { RunPythonTool.usesPhone(Json.parseToJsonElement(arguments).jsonObject) }.getOrDefault(false))
