// SPDX-License-Identifier: GPL-3.0-or-later
package dev.androidpods.feature.spatial

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import dev.androidpods.app.R
import dev.androidpods.core.bluetooth.AirPodsTransport
import dev.androidpods.core.data.AirPodsRepositoryProvider
import dev.androidpods.core.data.AirPodsState
import dev.androidpods.core.data.HeadOrientation
import dev.androidpods.core.gestures.HeadGesture
import dev.androidpods.core.gestures.HeadGestureDetector
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@Composable
fun SpatialMotionCard(
    modifier: Modifier = Modifier,
    isActive: Boolean = true,
) {
    val initialStreamState = remember {
        val current = AirPodsRepositoryProvider.state.value
        (current.connection is AirPodsTransport.ConnectionState.Connected) to current.motionStreamActive
    }
    val streamStateFlow = remember {
        AirPodsRepositoryProvider.state.streamStatusFlow()
    }
    val streamState by streamStateFlow.collectAsStateWithLifecycle(
        initialValue = initialStreamState,
    )
    val (isConnected, isStreaming) = streamState

    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current

    LaunchedEffect(isActive) {
        if (!isActive) {
            AirPodsRepositoryProvider.current?.requestStopMotionStream()
        }
    }

    // Auto-stop stream reliably on repository process-scope when leaving composable or backgrounding activity
    SpatialMotionStreamLifecycleEffect(
        onRequestStopMotionStream = {
            AirPodsRepositoryProvider.current?.requestStopMotionStream()
        },
    )

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            // Header with Stream Toggle Button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = stringResource(R.string.spatial_motion_title),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = stringResource(R.string.spatial_motion_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }

                Surface(
                    shape = CircleShape,
                    color = if (isStreaming) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            scope.launch {
                                if (isStreaming) {
                                    AirPodsRepositoryProvider.current?.stopMotionStream()
                                } else {
                                    AirPodsRepositoryProvider.current?.startMotionStream()
                                }
                            }
                        },
                        enabled = isConnected,
                    ) {
                        Icon(
                            imageVector = if (isStreaming) Icons.Default.Stop else Icons.Default.PlayArrow,
                            contentDescription = stringResource(if (isStreaming) R.string.spatial_stop_motion_stream else R.string.spatial_start_motion_stream),
                            tint = if (isStreaming) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }

            if (isStreaming) {
                ActiveMotionVisualizer()
            } else {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = if (isConnected) {
                            stringResource(R.string.spatial_motion_idle_hint)
                        } else {
                            stringResource(R.string.spatial_motion_disconnected_hint)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        }
    }
}

internal fun Flow<AirPodsState>.streamStatusFlow(): Flow<Pair<Boolean, Boolean>> =
    map { (it.connection is AirPodsTransport.ConnectionState.Connected) to it.motionStreamActive }
        .distinctUntilChanged()

internal fun Flow<AirPodsState>.headOrientationFlow(): Flow<HeadOrientation?> =
    map { it.headOrientation }
        .distinctUntilChanged()

@Composable
internal fun SpatialMotionStreamLifecycleEffect(
    onRequestStopMotionStream: () -> Unit,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnStop by rememberUpdatedState(onRequestStopMotionStream)

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                currentOnStop()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            currentOnStop()
        }
    }
}

@Stable
internal class SpatialMotionVisualizerState(
    val orientationState: State<HeadOrientation?>,
    val detectedGestureState: State<HeadGesture>,
)

@Composable
internal fun rememberSpatialMotionVisualizerState(
    orientationFlow: Flow<HeadOrientation?>,
    detector: HeadGestureDetector = remember {
        HeadGestureDetector(pitchNodThreshold = 15f, yawShakeThreshold = 20f)
    },
    onGestureDetected: (HeadGesture) -> Unit = {},
    nowMs: () -> Long = System::currentTimeMillis,
): SpatialMotionVisualizerState {
    val lifecycleOwner = LocalLifecycleOwner.current
    val orientationState = remember { mutableStateOf<HeadOrientation?>(null) }
    val detectedGestureState = remember { mutableStateOf(HeadGesture.NONE) }
    val currentOnGestureDetected by rememberUpdatedState(onGestureDetected)
    val currentNowMs by rememberUpdatedState(nowMs)

    LaunchedEffect(orientationFlow, lifecycleOwner, detector) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            orientationFlow.collect { orientation ->
                orientationState.value = orientation
                if (orientation != null) {
                    val gesture = detector.onSample(
                        pitch = orientation.pitch,
                        yaw = orientation.yaw,
                        nowMs = currentNowMs(),
                    )
                    if (gesture != HeadGesture.NONE) {
                        detectedGestureState.value = gesture
                        currentOnGestureDetected(gesture)
                    }
                } else {
                    detector.reset()
                }
            }
        }
    }

    return remember(orientationState, detectedGestureState) {
        SpatialMotionVisualizerState(
            orientationState = orientationState,
            detectedGestureState = detectedGestureState,
        )
    }
}

internal enum class OrientationAxis {
    PITCH,
    YAW,
    ROLL,
}

internal fun formatOrientationAxis(
    orientation: HeadOrientation?,
    axis: OrientationAxis,
): String {
    if (orientation == null) return "--"
    val value = when (axis) {
        OrientationAxis.PITCH -> orientation.pitch
        OrientationAxis.YAW -> orientation.yaw
        OrientationAxis.ROLL -> orientation.roll
    }
    return "%.1f°".format(value)
}

@Composable
private fun ActiveMotionVisualizer(
    stateFlow: Flow<AirPodsState> = AirPodsRepositoryProvider.state,
) {
    val orientationFlow = remember(stateFlow) { stateFlow.headOrientationFlow() }
    val haptic = LocalHapticFeedback.current
    val visualizerState = rememberSpatialMotionVisualizerState(
        orientationFlow = orientationFlow,
        onGestureDetected = {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        },
    )

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // 3D Head Visualizer Canvas (Zero Allocation & Deferred graphicsLayer State Reads)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(200.dp)
                .clip(MaterialTheme.shapes.large)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            HeadOrientation3DView(
                orientationState = visualizerState.orientationState,
                modifier = Modifier.size(160.dp),
            )

            // Detected Gesture Badge
            DetectedGestureBadge(
                gestureState = visualizerState.detectedGestureState,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 12.dp),
            )
        }

        // Telemetry Readings (Pitch, Yaw, Roll)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OrientationPill(
                label = stringResource(R.string.spatial_pitch),
                orientationState = visualizerState.orientationState,
                axis = OrientationAxis.PITCH,
                modifier = Modifier.weight(1f),
            )
            OrientationPill(
                label = stringResource(R.string.spatial_yaw),
                orientationState = visualizerState.orientationState,
                axis = OrientationAxis.YAW,
                modifier = Modifier.weight(1f),
            )
            OrientationPill(
                label = stringResource(R.string.spatial_roll),
                orientationState = visualizerState.orientationState,
                axis = OrientationAxis.ROLL,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun DetectedGestureBadge(
    gestureState: State<HeadGesture>,
    modifier: Modifier = Modifier,
) {
    val detectedGesture = gestureState.value
    AnimatedVisibility(
        visible = detectedGesture != HeadGesture.NONE,
        modifier = modifier,
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primary,
        ) {
            Text(
                text = when (detectedGesture) {
                    HeadGesture.NOD -> stringResource(R.string.spatial_nod_detected)
                    HeadGesture.SHAKE -> stringResource(R.string.spatial_shake_detected)
                    HeadGesture.NONE -> ""
                },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun HeadOrientation3DView(
    orientationState: State<HeadOrientation?>,
    modifier: Modifier = Modifier,
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.tertiary
    val surfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant

    Box(
        modifier = modifier
            .graphicsLayer {
                val orientation = orientationState.value
                rotationX = -(orientation?.pitch ?: 0f)
                rotationY = (orientation?.yaw ?: 0f)
                rotationZ = -(orientation?.roll ?: 0f)
                cameraDistance = 12f * density
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(modifier = Modifier.size(140.dp).drawWithCache {
            val center = Offset(size.width / 2f, size.height / 2f)
            val radius = size.minDimension / 2.5f
            val orbitalStroke = Stroke(width = 2.dp.toPx())
            val headGradient = Brush.radialGradient(
                colors = listOf(
                    primaryColor.copy(alpha = 0.9f),
                    primaryColor.copy(alpha = 0.4f),
                    Color.Transparent,
                ),
                center = center - Offset(radius * 0.3f, radius * 0.3f),
                radius = radius * 1.3f,
            )

            onDrawBehind {
                drawCircle(
                    color = surfaceVariant.copy(alpha = 0.25f),
                    radius = radius * 1.2f,
                    center = center,
                    style = orbitalStroke,
                )
                drawCircle(brush = headGradient, radius = radius, center = center)
                drawCircle(
                    color = secondaryColor,
                    radius = 8.dp.toPx(),
                    center = center + Offset(0f, -radius * 0.7f),
                )
                drawCircle(
                    color = primaryColor,
                    radius = 6.dp.toPx(),
                    center = center + Offset(-radius * 0.9f, 0f),
                )
                drawCircle(
                    color = primaryColor,
                    radius = 6.dp.toPx(),
                    center = center + Offset(radius * 0.9f, 0f),
                )
            }
        })
    }
}

@Composable
private fun OrientationPill(
    label: String,
    orientationState: State<HeadOrientation?>,
    axis: OrientationAxis,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OrientationValueText(
                orientationState = orientationState,
                axis = axis,
            )
        }
    }
}

@Composable
private fun OrientationValueText(
    orientationState: State<HeadOrientation?>,
    axis: OrientationAxis,
) {
    val formattedValue by remember(orientationState, axis) {
        derivedStateOf { formatOrientationAxis(orientationState.value, axis) }
    }
    Text(
        text = formattedValue,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
    )
}
