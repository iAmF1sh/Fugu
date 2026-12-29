package dev.fish.fugu.subagents

import dev.fish.fugu.data.settings.PhonePower
import dev.fish.fugu.data.settings.PhoneUseSettings
import dev.fish.fugu.data.settings.SubagentSettings
import dev.fish.fugu.data.settings.SubagentType
import dev.fish.fugu.data.settings.ToolFilter
import dev.fish.fugu.data.settings.ToolListMode
import dev.fish.fugu.data.settings.ToolPermission
import dev.fish.fugu.data.settings.ToolSettings
import dev.fish.fugu.data.settings.AgentSettings
import dev.fish.fugu.llm.ToolCall
import dev.fish.fugu.tools.ToolArgumentException
import dev.fish.fugu.tools.agents.toolLimits
import dev.fish.fugu.tools.phone.drivesPhone
import dev.fish.fugu.tools.phone.picksOwnScreen
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolLimitsTest {
    private val known = listOf("web_search", "phone_screen", "phone_action", "mcp_github_issues")

    private fun parse(json: String) = toolLimits(Json.parseToJsonElement(json).jsonObject, known)

    @Test
    fun `only keeps the family and without takes from it`() {
        val limits = ToolLimits.decode(parse("""{"only_tools":["phone_*"],"without_tools":["phone_action"]}""").encode())
        assertEquals(listOf("phone_screen"), known.filter { name -> limits.filters.all { it.allows(name) } })
    }

    @Test
    fun `no limits store nothing and allow everything`() {
        val limits = parse("{}")
        assertEquals(null, limits.encode())
        assertTrue(limits.filters.isEmpty())
    }

    @Test
    fun `a name that matches no tool is refused`() {
        assertThrows(ToolArgumentException::class.java) { parse("""{"only_tools":["browser"]}""") }
    }

    @Test
    fun `an empty white list gives nothing and an empty black list gives all`() {
        assertFalse(ToolFilter(ToolListMode.ONLY).allows("web_search"))
        assertTrue(ToolFilter(ToolListMode.EXCEPT).allows("web_search"))
    }

    @Test
    fun `turned off subagents hide their tools`() {
        val off = ToolSettings(subagents = SubagentSettings(enabled = false))
        assertEquals(ToolPermission.OFF, off.permission("run_subagent", ToolPermission.AUTO))
        assertEquals(ToolPermission.AUTO, off.permission("web_search", ToolPermission.AUTO))
    }

    @Test
    fun `a kind made by the user is found by name and by id`() {
        val settings = SubagentSettings(types = listOf(SubagentType("t1", "Shopper", filter = ToolFilter(ToolListMode.ONLY, setOf("phone_action")))))
        val found = SubagentRoster.find("shopper", AgentSettings(), settings)!!
        assertEquals("t1", found.type?.id)
        assertEquals("t1", SubagentRoster.resolve(found.agent.id, AgentSettings(), settings).type?.id)
    }

    @Test
    fun `the agent names the screen itself`() {
        val power = PhoneUseSettings(power = PhonePower.SHIZUKU)
        fun call(arguments: String) = ToolCall("1", "phone_action", arguments)
        assertFalse(call("""{"action":"tap","screen":"background"}""").drivesPhone(power))
        assertTrue(call("""{"action":"tap","screen":"phone"}""").drivesPhone(power))
        assertTrue(call("""{"action":"tap"}""").drivesPhone(PhoneUseSettings()))
        assertThrows(ToolArgumentException::class.java) { power.picksOwnScreen(Json.parseToJsonElement("""{"action":"tap"}""").jsonObject) }
    }

    @Test
    fun `subagents always work in the background`() {
        val subagent = PhoneUseSettings(power = PhonePower.SHIZUKU, backgroundOnly = true)
        assertTrue(subagent.picksOwnScreen(Json.parseToJsonElement("{}").jsonObject))
        assertThrows(ToolArgumentException::class.java) { subagent.picksOwnScreen(Json.parseToJsonElement("""{"screen":"phone"}""").jsonObject) }
    }

    @Test
    fun `the operator has phone tools only`() {
        val filter = SubagentRole.OPERATOR.filter!!
        assertTrue(filter.allows("phone_action"))
        assertFalse(filter.allows("run_command"))
    }
}
