package dev.fish.fugu.feature.onboarding

import dev.fish.fugu.data.chat.ChatTint
import dev.fish.fugu.ui.avatar.AgentLook
import dev.fish.fugu.ui.avatar.AgentShapes
import kotlin.random.Random

object AgentCluster {
    const val SIZE = 5

    fun random(random: Random = Random): List<AgentLook> {
        val shapes = AgentShapes.faces.shuffled(random).take(SIZE)
        val tints = ChatTint.entries.shuffled(random).take(SIZE)
        return shapes.zip(tints) { shape, tint -> AgentLook(shape, tint) }
    }
}
