package dev.fish.fugu.subagents

import dev.fish.fugu.data.chat.ChatTint
import dev.fish.fugu.data.settings.AgentProfile
import kotlin.random.Random

object SubagentColors {
    val palette = listOf(
        ChatTint.GREEN, ChatTint.ORANGE, ChatTint.BLUE, ChatTint.PINK, ChatTint.TEAL,
        ChatTint.AMBER, ChatTint.PURPLE, ChatTint.CYAN, ChatTint.INDIGO,
    )

    fun next(agent: AgentProfile, recent: List<ChatTint>, random: Random = Random): ChatTint {
        if (agent.tint != ChatTint.THEME) return agent.tint
        val lastUse = palette.associateWith { recent.lastIndexOf(it) }
        val longestUnused = lastUse.values.min()
        return palette.filter { lastUse[it] == longestUnused }.random(random)
    }
}
