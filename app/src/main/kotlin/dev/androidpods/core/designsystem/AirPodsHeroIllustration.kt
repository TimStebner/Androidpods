// SPDX-License-Identifier: GPL-3.0-or-later
package dev.androidpods.core.designsystem

import android.graphics.RuntimeShader
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI

// Like the real ones, in every theme: white plastic, dark mesh.
private val SHELL = Color(0xFFF3F4F6)
private val MESH = Color(0xFF24262B)

/**
 * Material 3 Expressive Minimalist Left AirPod with 3D spatial perspective
 * floating physics (pitch, yaw, levitation) and tactile spring touch reaction.
 */
@Composable
fun AnimatedLeftAirPod(
    modifier: Modifier = Modifier,
    isCharging: Boolean = false,
    sizeDp: Dp = 92.dp,
    onClick: (() -> Unit)? = null,
) {
    AnimatedAirPodExpressiveItem(
        isLeft = true,
        isCharging = isCharging,
        modifier = modifier,
        sizeDp = sizeDp,
        onClick = onClick,
    )
}

/**
 * Material 3 Expressive Minimalist Right AirPod with mirrored 3D spatial perspective
 * floating physics and tactile spring touch reaction.
 */
@Composable
fun AnimatedRightAirPod(
    modifier: Modifier = Modifier,
    isCharging: Boolean = false,
    sizeDp: Dp = 92.dp,
    onClick: (() -> Unit)? = null,
) {
    AnimatedAirPodExpressiveItem(
        isLeft = false,
        isCharging = isCharging,
        modifier = modifier,
        sizeDp = sizeDp,
        onClick = onClick,
    )
}

@Composable
private fun AnimatedAirPodExpressiveItem(
    isLeft: Boolean,
    isCharging: Boolean,
    modifier: Modifier,
    sizeDp: Dp,
    onClick: (() -> Unit)?,
) {
    val haptics = rememberAppHaptics()

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.88f else 1f,
        animationSpec = androidpodsSpatialSpec(),
        label = "m3-airpod-press-scale",
    )
    val pressPitch by animateFloatAsState(
        targetValue = if (isPressed) (if (isLeft) 16f else -16f) else 0f,
        animationSpec = androidpodsSpatialSpec(),
        label = "m3-airpod-press-pitch",
    )

    val reduceMotion = androidpodsReduceMotion()
    val floatY: androidx.compose.runtime.State<Float>?
    val yawAngle: androidx.compose.runtime.State<Float>?
    val pitchAngle: androidx.compose.runtime.State<Float>?
    if (!reduceMotion) {
        val floatTransition = rememberInfiniteTransition(label = "m3-airpod-3d-motion")
        floatY = floatTransition.animateFloat(
            initialValue = if (isLeft) -4.5f else 4.5f,
            targetValue = if (isLeft) 4.5f else -4.5f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2400, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "m3-float-y",
        )
        yawAngle = floatTransition.animateFloat(
            initialValue = if (isLeft) -12f else 12f,
            targetValue = if (isLeft) 8f else -8f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2900, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "m3-yaw-angle",
        )
        pitchAngle = floatTransition.animateFloat(
            initialValue = if (isLeft) 6f else -5f,
            targetValue = if (isLeft) -5f else 6f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2600, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "m3-pitch-angle",
        )
    } else {
        floatY = null
        yawAngle = null
        pitchAngle = null
    }

    val shader = remember { RuntimeShader(AIRPOD_SHADER) }
    val brush = remember(shader) { ShaderBrush(shader) }
    // Seen a little from the inner side, where the speaker is.
    val baseYaw = if (isLeft) -18f else 18f

    Box(
        modifier = modifier
            .size(sizeDp)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
                translationY = floatY?.value ?: 0f
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
            ) {
                haptics.tick()
                onClick?.invoke()
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            shader.setFloatUniform("resolution", size.width, size.height)
            shader.setFloatUniform("yaw", radians(baseYaw + (yawAngle?.value ?: 0f)))
            shader.setFloatUniform("pitch", radians(-4f + (pitchAngle?.value ?: 0f) + pressPitch))
            shader.setFloatUniform("mirror", if (isLeft) 1f else -1f)
            shader.setColorUniform("bodyColor", SHELL.toArgb())
            shader.setColorUniform("meshColor", MESH.toArgb())
            drawRect(brush)
        }
    }
}

/**
 * Material 3 Expressive Minimalist AirPods Charging Case with a white shell,
 * active pulsating LED status indicator, and 3D perspective pitch.
 */
@Composable
fun AnimatedAirPodsCase(
    modifier: Modifier = Modifier,
    batteryLevel: Int? = null,
    isCharging: Boolean = false,
    sizeDp: Dp = 102.dp,
    onClick: (() -> Unit)? = null,
) {
    val haptics = rememberAppHaptics()

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.92f else 1f,
        animationSpec = androidpodsSpatialSpec(),
        label = "m3-case-press-scale",
    )
    val pressPitch by animateFloatAsState(
        targetValue = if (isPressed) 12f else 0f,
        animationSpec = androidpodsSpatialSpec(),
        label = "m3-case-press-pitch",
    )

    val reduceMotion = androidpodsReduceMotion()
    val ledGlowAlpha: androidx.compose.runtime.State<Float>?
    if (isCharging && !reduceMotion) {
        val glowTransition = rememberInfiniteTransition(label = "m3-case-led-glow")
        ledGlowAlpha = glowTransition.animateFloat(
            initialValue = 0.45f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1100, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "m3-led-glow-alpha",
        )
    } else {
        ledGlowAlpha = null
    }

    val caseYaw: androidx.compose.runtime.State<Float>?
    if (!reduceMotion) {
        val caseFloatTransition = rememberInfiniteTransition(label = "m3-case-float")
        caseYaw = caseFloatTransition.animateFloat(
            initialValue = -3f,
            targetValue = 3f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3400, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "m3-case-yaw",
        )
    } else {
        caseYaw = null
    }

    val ledColor = when {
        isCharging -> Color(0xFF22C55E) // Bright Emerald Green charging
        batteryLevel == null -> Color(0xFF38BDF8) // Cyan detecting
        batteryLevel <= 20 -> Color(0xFFF59E0B) // Warm Amber low battery
        else -> Color(0xFF22C55E) // Green charged
    }

    val shader = remember { RuntimeShader(AIRPODS_CASE_SHADER) }
    val brush = remember(shader) { ShaderBrush(shader) }

    Box(
        modifier = modifier
            .size(sizeDp)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
            ) {
                haptics.tick()
                onClick?.invoke()
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val glow = ledGlowAlpha?.value ?: 1f
            // Soft halo around a charging case.
            if (isCharging) {
                drawCircle(
                    brush = Brush.radialGradient(listOf(ledColor.copy(alpha = 0.22f * glow), Color.Transparent)),
                )
            }
            shader.setFloatUniform("resolution", size.width, size.height)
            // Three times the old sway, otherwise the sides never come into view.
            shader.setFloatUniform("yaw", radians(-22f + 3f * (caseYaw?.value ?: 0f)))
            shader.setFloatUniform("pitch", radians(14f + pressPitch))
            shader.setColorUniform("bodyColor", SHELL.toArgb())
            shader.setColorUniform("meshColor", MESH.toArgb())
            shader.setColorUniform("ledColor", ledColor.toArgb())
            shader.setFloatUniform("ledAlpha", glow)
            drawRect(brush)
        }
    }
}

/**
 * Composed Hero Trio placing Left Pod, Case, and Right Pod in a clean,
 * harmonious Material 3 Expressive floating layout.
 */
@Composable
fun AirPodsExpressiveTrio(
    modifier: Modifier = Modifier,
    leftCharging: Boolean = false,
    rightCharging: Boolean = false,
    caseCharging: Boolean = false,
    caseBatteryLevel: Int? = null,
) {
    Row(
        modifier = modifier
            .height(132.dp)
            .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AnimatedLeftAirPod(
            isCharging = leftCharging,
            sizeDp = 88.dp,
        )

        AnimatedAirPodsCase(
            batteryLevel = caseBatteryLevel,
            isCharging = caseCharging,
            sizeDp = 100.dp,
        )

        AnimatedRightAirPod(
            isCharging = rightCharging,
            sizeDp = 88.dp,
        )
    }
}

private fun radians(degrees: Float): Float = degrees * (PI.toFloat() / 180f)
