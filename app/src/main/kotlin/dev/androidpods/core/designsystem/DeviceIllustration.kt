// SPDX-License-Identifier: GPL-3.0-or-later
package dev.androidpods.core.designsystem

import android.graphics.RuntimeShader
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.androidpods.core.airpods.AirPodsCapabilities
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Resolves the [AirPodsGeneration] from [AirPodsCapabilities.modelName].
 */
val AirPodsCapabilities.generation: AirPodsGeneration
    get() = when {
        modelName.contains("Pro", ignoreCase = true) -> AirPodsGeneration.PRO
        modelName.contains("Max", ignoreCase = true) -> AirPodsGeneration.MAX
        modelName.contains("3", ignoreCase = true) -> AirPodsGeneration.GEN_3
        modelName.contains("1", ignoreCase = true) || modelName.contains("2", ignoreCase = true) -> AirPodsGeneration.GEN_1_2
        else -> AirPodsGeneration.GEN_4
    }

/**
 * Material 3 Expressive Animated AirPods Hero Illustration.
 *
 * Dynamically displays the exact hardware silhouette (AirPods 4, AirPods Pro,
 * AirPods 1-2, AirPods 3, AirPods Max) corresponding to the connected device,
 * using cached paths/brushes (`drawWithCache`) and a ~30 FPS lifecycle-aware 3D stereo hover.
 */
@Composable
fun AirPodsIllustration(
    tint: Color,
    modifier: Modifier = Modifier,
    pulsing: Boolean = false,
    generation: AirPodsGeneration = AirPodsGeneration.GEN_4,
    accentTint: Color = tint.copy(alpha = 0.65f),
    isAudioPlaying: Boolean = false,
    externalTimeSec: State<Float>? = null,
) {
    val reduceMotion = androidpodsReduceMotion()
    val lifecycleOwner = LocalLifecycleOwner.current
    val timeSecState = remember { mutableFloatStateOf(0f) }

    LaunchedEffect(pulsing, reduceMotion, lifecycleOwner, externalTimeSec) {
        if (externalTimeSec != null || !pulsing || reduceMotion) {
            timeSecState.floatValue = 0f
            return@LaunchedEffect
        }
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var lastNanos = System.nanoTime()
            while (isActive) {
                delay(33L)
                val now = System.nanoTime()
                val dtSec = ((now - lastNanos).coerceIn(0L, 100_000_000L)) / 1_000_000_000f
                lastNanos = now
                timeSecState.floatValue += dtSec
            }
        }
    }

    val activeTimeState = externalTimeSec ?: timeSecState

    if (generation == AirPodsGeneration.GEN_4) {
        AirPods4StereoPair(
            pulsing = pulsing && !reduceMotion,
            isAudioPlaying = isAudioPlaying,
            timeSecState = activeTimeState,
            modifier = modifier,
        )
        return
    }

    Box(
        modifier
            .size(136.dp)
            .graphicsLayer {
                if (pulsing && !reduceMotion) {
                    val phase = activeTimeState.value * (2.0 * PI / 3.0).toFloat()
                    val s = sin(phase)
                    val scale = 1f + 0.025f * s
                    scaleX = scale
                    scaleY = scale
                    translationY = -2.5.dp.toPx() * s
                }
            }
            .drawWithCache {
                val leftPath = Path()
                val rightPath = Path()
                val tipLeftPath = Path()
                val tipRightPath = Path()

                onDrawBehind {
                    when (generation) {
                        AirPodsGeneration.GEN_4 -> Unit
                        AirPodsGeneration.PRO -> drawAirPodPairPro(tint, accentTint, leftPath, rightPath, tipLeftPath, tipRightPath)
                        AirPodsGeneration.GEN_1_2 -> drawAirPodPairGen1(tint, accentTint, leftPath, rightPath)
                        AirPodsGeneration.GEN_3 -> drawAirPodPairGen3(tint, accentTint, leftPath, rightPath)
                        AirPodsGeneration.MAX -> drawAirPodsMaxSilhouette(tint, accentTint, leftPath)
                    }
                }
            },
    )
}

// Real AirPods 4 finish matching the battery pop-up (white body, dark acoustic mesh)
private val AIRPOD_4_SHELL = Color(0xFFF3F4F6)
private val AIRPOD_4_MESH = Color(0xFF24262B)

@Composable
private fun AirPods4StereoPair(
    pulsing: Boolean,
    isAudioPlaying: Boolean,
    timeSecState: State<Float>,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AirPod4StereoBud(
            isLeft = true,
            pulsing = pulsing,
            isAudioPlaying = isAudioPlaying,
            timeSecState = timeSecState,
            modifier = Modifier
                .weight(1f)
                .aspectRatio(0.84f),
        )
        AirPod4StereoBud(
            isLeft = false,
            pulsing = pulsing,
            isAudioPlaying = isAudioPlaying,
            timeSecState = timeSecState,
            modifier = Modifier
                .weight(1f)
                .aspectRatio(0.84f),
        )
    }
}

@Composable
private fun AirPod4StereoBud(
    isLeft: Boolean,
    pulsing: Boolean,
    isAudioPlaying: Boolean,
    timeSecState: State<Float>,
    modifier: Modifier = Modifier,
) {
    val phaseOffset = if (isLeft) 0f else 1.15f
    val baseStaggerDp = if (isLeft) 2.dp else (-2).dp
    val dir = if (isLeft) 1f else -1f
    val baseYaw = if (isLeft) -18f else 18f

    val shader = remember { RuntimeShader(AIRPOD_SHADER) }
    val brush = remember(shader) { ShaderBrush(shader) }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Canvas(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .graphicsLayer {
                    val baseY = baseStaggerDp.toPx()
                    if (pulsing) {
                        val t = timeSecState.value
                        val phase = t * (2.0 * PI / 3.4).toFloat() + phaseOffset
                        val wave = sin(phase)
                        translationY = baseY - 2.8.dp.toPx() * wave
                        if (isAudioPlaying) {
                            val beat = 1f + 0.022f * abs(sin(t * 5.2f + phaseOffset * 0.5f))
                            scaleX = beat
                            scaleY = beat
                        }
                    } else {
                        translationY = baseY
                    }
                },
        ) {
            val t = if (pulsing) timeSecState.value else 0f
            val phase = t * (2.0 * PI / 3.4).toFloat() + phaseOffset
            val yawDeg = baseYaw + if (pulsing) 9f * dir * sin(phase * 0.85f) else 0f
            val pitchDeg = -4f + if (pulsing) 5f * cos(phase * 0.72f) else 0f

            shader.setFloatUniform("resolution", size.width, size.height)
            shader.setFloatUniform("yaw", (yawDeg * (PI / 180.0)).toFloat())
            shader.setFloatUniform("pitch", (pitchDeg * (PI / 180.0)).toFloat())
            shader.setFloatUniform("mirror", if (isLeft) 1f else -1f)
            shader.setColorUniform("bodyColor", AIRPOD_4_SHELL.toArgb())
            shader.setColorUniform("meshColor", AIRPOD_4_MESH.toArgb())
            drawRect(brush)
        }

        // Soft breathing ground shadow beneath each bud
        Box(
            modifier = Modifier
                .fillMaxWidth(0.42f)
                .height(6.dp)
                .graphicsLayer {
                    if (pulsing) {
                        val phase = timeSecState.value * (2.0 * PI / 3.4).toFloat() + phaseOffset
                        val wave = sin(phase)
                        val s = 1f - 0.12f * wave
                        scaleX = s
                        scaleY = s
                        alpha = 0.16f - 0.05f * wave
                    } else {
                        alpha = 0.14f
                    }
                }
                .drawWithCache {
                    val shadowBrush = Brush.radialGradient(
                        colors = listOf(Color.Black, Color.Transparent),
                        center = Offset(size.width / 2f, size.height / 2f),
                        radius = size.width * 0.5f,
                    )
                    onDrawBehind {
                        drawOval(brush = shadowBrush)
                    }
                },
        )
    }
}

/**
 * Draws a mirrored pair of AirPods Pro with short stems, silicone ear tips, and black ANC mesh vents.
 */
private fun DrawScope.drawAirPodPairPro(
    primaryColor: Color,
    accentColor: Color,
    leftPath: Path,
    rightPath: Path,
    tipLeftPath: Path,
    tipRightPath: Path,
) {
    val w = size.width

    // Left Pro Bud
    drawSingleAirPodPro(primaryColor, accentColor, isLeft = true, offsetCenterX = w * 0.34f, bodyPath = leftPath, tipPath = tipLeftPath)
    // Right Pro Bud
    drawSingleAirPodPro(primaryColor, accentColor, isLeft = false, offsetCenterX = w * 0.66f, bodyPath = rightPath, tipPath = tipRightPath)
}

private fun DrawScope.drawSingleAirPodPro(
    primaryColor: Color,
    accentColor: Color,
    isLeft: Boolean,
    offsetCenterX: Float,
    bodyPath: Path,
    tipPath: Path,
) {
    val w = size.width
    val h = size.height
    val stemWidth = w * 0.13f
    val stemHeight = h * 0.34f
    val stemLeft = if (isLeft) offsetCenterX else offsetCenterX - stemWidth
    val stemTop = h * 0.48f

    // Short stem
    drawRoundRect(
        color = primaryColor,
        topLeft = Offset(stemLeft, stemTop),
        size = Size(stemWidth, stemHeight),
        cornerRadius = CornerRadius(stemWidth / 2f, stemWidth / 2f),
    )

    // Body
    bodyPath.rewind()
    if (isLeft) {
        bodyPath.moveTo(stemLeft + stemWidth, stemTop + stemHeight * 0.1f)
        bodyPath.cubicTo(
            stemLeft + stemWidth, h * 0.20f,
            offsetCenterX - w * 0.16f, h * 0.20f,
            offsetCenterX - w * 0.16f, h * 0.42f,
        )
        bodyPath.cubicTo(
            offsetCenterX - w * 0.16f, h * 0.54f,
            stemLeft, stemTop + stemHeight * 0.2f,
            stemLeft + stemWidth * 0.3f, stemTop + stemHeight * 0.1f,
        )
        bodyPath.close()
    } else {
        bodyPath.moveTo(stemLeft, stemTop + stemHeight * 0.1f)
        bodyPath.cubicTo(
            stemLeft, h * 0.20f,
            offsetCenterX + w * 0.16f, h * 0.20f,
            offsetCenterX + w * 0.16f, h * 0.42f,
        )
        bodyPath.cubicTo(
            offsetCenterX + w * 0.16f, h * 0.54f,
            stemLeft + stemWidth, stemTop + stemHeight * 0.2f,
            stemLeft + stemWidth * 0.7f, stemTop + stemHeight * 0.1f,
        )
        bodyPath.close()
    }
    drawPath(bodyPath, color = primaryColor, style = Fill)

    // Silicone Ear Tip
    tipPath.rewind()
    if (isLeft) {
        tipPath.moveTo(offsetCenterX - w * 0.14f, h * 0.28f)
        tipPath.cubicTo(
            offsetCenterX - w * 0.26f, h * 0.26f,
            offsetCenterX - w * 0.26f, h * 0.44f,
            offsetCenterX - w * 0.14f, h * 0.42f,
        )
        tipPath.close()
    } else {
        tipPath.moveTo(offsetCenterX + w * 0.14f, h * 0.28f)
        tipPath.cubicTo(
            offsetCenterX + w * 0.26f, h * 0.26f,
            offsetCenterX + w * 0.26f, h * 0.44f,
            offsetCenterX + w * 0.14f, h * 0.42f,
        )
        tipPath.close()
    }
    drawPath(tipPath, color = accentColor, style = Fill)

    // Black ANC mesh vent
    val meshX = if (isLeft) stemLeft + stemWidth * 0.25f else stemLeft - stemWidth * 0.25f
    drawOval(
        color = primaryColor.copy(alpha = 0.5f),
        topLeft = Offset(meshX, h * 0.27f),
        size = Size(w * 0.10f, h * 0.06f),
    )
}

/**
 * Draws a mirrored pair of AirPods 1 & 2 with classic long straight stems and round heads.
 */
private fun DrawScope.drawAirPodPairGen1(primaryColor: Color, accentColor: Color, leftPath: Path, rightPath: Path) {
    val w = size.width

    drawSingleAirPodGen1(primaryColor, accentColor, isLeft = true, offsetCenterX = w * 0.34f, headPath = leftPath)
    drawSingleAirPodGen1(primaryColor, accentColor, isLeft = false, offsetCenterX = w * 0.66f, headPath = rightPath)
}

private fun DrawScope.drawSingleAirPodGen1(
    primaryColor: Color,
    accentColor: Color,
    isLeft: Boolean,
    offsetCenterX: Float,
    headPath: Path,
) {
    val w = size.width
    val h = size.height
    val stemWidth = w * 0.11f
    val stemHeight = h * 0.52f
    val stemLeft = if (isLeft) offsetCenterX else offsetCenterX - stemWidth
    val stemTop = h * 0.34f

    // Long straight stem
    drawRoundRect(
        color = primaryColor,
        topLeft = Offset(stemLeft, stemTop),
        size = Size(stemWidth, stemHeight),
        cornerRadius = CornerRadius(stemWidth / 2f, stemWidth / 2f),
    )

    // Round open ear head
    headPath.rewind()
    if (isLeft) {
        headPath.moveTo(stemLeft + stemWidth * 0.8f, stemTop + stemHeight * 0.15f)
        headPath.cubicTo(
            stemLeft + stemWidth * 0.8f, h * 0.10f,
            offsetCenterX - w * 0.20f, h * 0.10f,
            offsetCenterX - w * 0.20f, h * 0.28f,
        )
        headPath.cubicTo(
            offsetCenterX - w * 0.20f, h * 0.42f,
            stemLeft, stemTop + stemHeight * 0.24f,
            stemLeft + stemWidth * 0.2f, stemTop + stemHeight * 0.15f,
        )
        headPath.close()
    } else {
        headPath.moveTo(stemLeft + stemWidth * 0.2f, stemTop + stemHeight * 0.15f)
        headPath.cubicTo(
            stemLeft + stemWidth * 0.2f, h * 0.10f,
            offsetCenterX + w * 0.20f, h * 0.10f,
            offsetCenterX + w * 0.20f, h * 0.28f,
        )
        headPath.cubicTo(
            offsetCenterX + w * 0.20f, h * 0.42f,
            stemLeft + stemWidth, stemTop + stemHeight * 0.24f,
            stemLeft + stemWidth * 0.8f, stemTop + stemHeight * 0.15f,
        )
        headPath.close()
    }
    drawPath(headPath, color = primaryColor, style = Fill)

    // Chrome bottom ring
    val ringH = h * 0.05f
    drawRoundRect(
        color = accentColor,
        topLeft = Offset(stemLeft, stemTop + stemHeight - ringH),
        size = Size(stemWidth, ringH),
        cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
    )
}

/**
 * Draws a mirrored pair of AirPods 3 with medium angled stems and contoured heads.
 */
private fun DrawScope.drawAirPodPairGen3(primaryColor: Color, accentColor: Color, leftPath: Path, rightPath: Path) {
    val w = size.width

    drawSingleAirPodGen3(primaryColor, accentColor, isLeft = true, offsetCenterX = w * 0.34f, headPath = leftPath)
    drawSingleAirPodGen3(primaryColor, accentColor, isLeft = false, offsetCenterX = w * 0.66f, headPath = rightPath)
}

private fun DrawScope.drawSingleAirPodGen3(
    primaryColor: Color,
    accentColor: Color,
    isLeft: Boolean,
    offsetCenterX: Float,
    headPath: Path,
) {
    val w = size.width
    val h = size.height
    val stemWidth = w * 0.12f
    val stemHeight = h * 0.40f
    val stemLeft = if (isLeft) offsetCenterX - stemWidth * 0.1f else offsetCenterX - stemWidth * 0.9f
    val stemTop = h * 0.42f

    drawRoundRect(
        color = primaryColor,
        topLeft = Offset(stemLeft, stemTop),
        size = Size(stemWidth, stemHeight),
        cornerRadius = CornerRadius(stemWidth / 2f, stemWidth / 2f),
    )

    headPath.rewind()
    if (isLeft) {
        headPath.moveTo(stemLeft + stemWidth * 0.9f, stemTop + stemHeight * 0.15f)
        headPath.cubicTo(
            stemLeft + stemWidth * 0.9f, h * 0.14f,
            offsetCenterX - w * 0.22f, h * 0.16f,
            offsetCenterX - w * 0.22f, h * 0.36f,
        )
        headPath.cubicTo(
            offsetCenterX - w * 0.22f, h * 0.50f,
            stemLeft - w * 0.04f, stemTop + stemHeight * 0.26f,
            stemLeft + stemWidth * 0.3f, stemTop + stemHeight * 0.15f,
        )
        headPath.close()
    } else {
        headPath.moveTo(stemLeft + stemWidth * 0.1f, stemTop + stemHeight * 0.15f)
        headPath.cubicTo(
            stemLeft + stemWidth * 0.1f, h * 0.14f,
            offsetCenterX + w * 0.22f, h * 0.16f,
            offsetCenterX + w * 0.22f, h * 0.36f,
        )
        headPath.cubicTo(
            offsetCenterX + w * 0.22f, h * 0.50f,
            stemLeft + stemWidth + w * 0.04f, stemTop + stemHeight * 0.26f,
            stemLeft + stemWidth * 0.7f, stemTop + stemHeight * 0.15f,
        )
        headPath.close()
    }
    drawPath(headPath, color = primaryColor, style = Fill)

    // Top acoustic mesh vent
    val ventX = if (isLeft) offsetCenterX - w * 0.16f else offsetCenterX + w * 0.04f
    drawOval(
        color = accentColor,
        topLeft = Offset(ventX, h * 0.22f),
        size = Size(w * 0.12f, h * 0.08f),
    )
}
