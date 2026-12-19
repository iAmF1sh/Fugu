package dev.fish.fugu.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.math.ceil

@Composable
fun Modifier.spinWhile(active: Boolean): Modifier {
    val angle = remember { Animatable(0f) }
    LaunchedEffect(active) {
        if (active) {
            while (true) angle.animateTo(angle.value + FULL_TURN, tween(TURN_MS, easing = LinearEasing))
        } else if (angle.value != 0f) {
            val target = ceil(angle.value / FULL_TURN) * FULL_TURN
            val left = ((target - angle.value) / FULL_TURN * TURN_MS).toInt().coerceAtLeast(1)
            angle.animateTo(target, tween(left, easing = LinearEasing))
            angle.snapTo(0f)
        }
    }
    return graphicsLayer { rotationZ = angle.value }
}

private const val FULL_TURN = 360f
private const val TURN_MS = 900
