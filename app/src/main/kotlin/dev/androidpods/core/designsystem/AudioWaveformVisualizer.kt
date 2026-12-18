// SPDX-License-Identifier: GPL-3.0-or-later
package dev.androidpods.core.designsystem

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.PI
import kotlin.math.sin

enum class WaveformMode {
    OFF,
    STANDBY,
    ACTIVE,
}

/**
 * Animated audio waveform visualizer with three modes:
 * - [WaveformMode.OFF]: static minimal bars (0% CPU)
 * - [WaveformMode.STANDBY]: calm, low-amplitude breathing ripple at ~30 FPS when connected & idle
 * - [WaveformMode.ACTIVE]: energetic dual-wave interference at ~60 FPS during audio playback
 */
@Composable
fun AudioWaveformVisualizer(
    modifier: Modifier = Modifier,
    mode: WaveformMode = WaveformMode.ACTIVE,
    barCount: Int = 28,
    heightDp: Dp = 38.dp,
    color: Color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
    externalTimeSec: State<Float>? = null,
) {
    val reduceMotion = androidpodsReduceMotion()
    val lifecycleOwner = LocalLifecycleOwner.current
    val timeSecState = remember { mutableFloatStateOf(0f) }

    val activeBlendState = animateFloatAsState(
        targetValue = if (mode == WaveformMode.ACTIVE) 1f else 0f,
        animationSpec = tween(durationMillis = 400, easing = FastOutSlowInEasing),
        label = "waveform-mode-blend",
    )

    LaunchedEffect(mode, reduceMotion, lifecycleOwner, externalTimeSec) {
        if (externalTimeSec != null || mode == WaveformMode.OFF || reduceMotion) {
            timeSecState.floatValue = 0f
            return@LaunchedEffect
        }
        val frameDelayMs = if (mode == WaveformMode.STANDBY) 33L else 16L
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var lastNanos = System.nanoTime()
            while (isActive) {
                delay(frameDelayMs)
                val now = System.nanoTime()
                val dtSec = ((now - lastNanos).coerceIn(0L, 100_000_000L)) / 1_000_000_000f
                lastNanos = now
                timeSecState.floatValue += dtSec
            }
        }
    }

    val activeTimeState = externalTimeSec ?: timeSecState

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(heightDp)
            .drawWithCache {
                val totalWidth = size.width
                val canvasHeight = size.height
                val barWidth = (totalWidth / (barCount * 1.8f)).coerceIn(2.5f, 6.5f)
                val availableGap = (totalWidth - (barCount * barWidth)) / (barCount - 1).coerceAtLeast(1)
                val cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
                val denom = (barCount - 1).coerceAtLeast(1).toFloat()

                val barXs = FloatArray(barCount) { i -> i * (barWidth + availableGap) }
                val normalizedXs = FloatArray(barCount) { i -> i.toFloat() / denom }
                val baseHeights = FloatArray(barCount) { i ->
                    val nx = normalizedXs[i]
                    val envelope = sin(nx * PI).toFloat()
                    val harmonic = (sin(nx * 4.0 * PI + 0.5) * 0.35 + 0.65).toFloat()
                    (envelope * harmonic).coerceIn(0.15f, 1f)
                }

                val barBrush = Brush.horizontalGradient(
                    colors = listOf(
                        color.copy(alpha = 0.30f),
                        color,
                        color.copy(alpha = 0.30f),
                    ),
                )

                onDrawBehind {
                    val t = activeTimeState.value
                    val standbyPhase = t * (2.0 * PI / 4.5).toFloat()
                    val activePhase = t * (2.0 * PI / 1.8).toFloat()
                    val blend = activeBlendState.value
                    val minH = canvasHeight * 0.12f
                    val maxH = canvasHeight * 0.95f
                    val piF = PI.toFloat()

                    for (i in 0 until barCount) {
                        val heightMultiplier = when {
                            mode == WaveformMode.OFF -> 0.2f
                            reduceMotion -> if (mode == WaveformMode.ACTIVE) 0.85f else 0.35f
                            else -> {
                                val nx = normalizedXs[i]
                                val standbyWave = (sin(nx * 2.4f * piF + standbyPhase) * 0.65f +
                                    sin(nx * 4.5f * piF - standbyPhase * 0.8f) * 0.35f) * 0.14f + 0.30f
                                val activeWave = (sin(nx * 3.0f * piF + activePhase) * 0.65f +
                                    sin(nx * 5.8f * piF - activePhase * 1.4f) * 0.35f) * 0.36f + 0.62f
                                standbyWave + (activeWave - standbyWave) * blend
                            }
                        }

                        val barHeight = (canvasHeight * baseHeights[i] * heightMultiplier).coerceIn(minH, maxH)
                        val y = (canvasHeight - barHeight) / 2f
                        drawRoundRect(
                            brush = barBrush,
                            topLeft = Offset(barXs[i], y),
                            size = Size(barWidth, barHeight),
                            cornerRadius = cornerRadius,
                        )
                    }
                }
            },
    )
}
