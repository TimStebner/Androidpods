// SPDX-License-Identifier: GPL-3.0-or-later
package dev.androidpods.feature.spatial

import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.androidpods.core.bluetooth.AirPodsTransport
import dev.androidpods.core.data.AirPodsState
import dev.androidpods.core.data.HeadOrientation
import dev.androidpods.core.gestures.HeadGesture
import dev.androidpods.core.gestures.HeadGestureDetector
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SpatialMotionVisualizerTest {

    private class TestLifecycleOwner(
        initialState: Lifecycle.State = Lifecycle.State.STARTED,
    ) : LifecycleOwner {
        val registry: LifecycleRegistry = LifecycleRegistry.createUnsafe(this)

        init {
            registry.currentState = initialState
        }

        override val lifecycle: Lifecycle
            get() = registry
    }

    private class UnitApplier : AbstractApplier<Unit>(Unit) {
        override fun insertBottomUp(index: Int, instance: Unit) = Unit
        override fun insertTopDown(index: Int, instance: Unit) = Unit
        override fun move(from: Int, to: Int, count: Int) = Unit
        override fun remove(index: Int, count: Int) = Unit
        override fun onClear() = Unit
    }

    private class TestFrameClock : MonotonicFrameClock {
        private var frameTimeNanos = 0L

        override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
            yield()
            frameTimeNanos += 16_000_000L
            return onFrame(frameTimeNanos)
        }
    }

    private class ComposeHarness(
        private val testScope: TestScope,
    ) {
        private val frameClock = TestFrameClock()
        private val recomposer = Recomposer(testScope.coroutineContext + frameClock)
        private val composition = Composition(UnitApplier(), recomposer)
        private val runJob: Job = testScope.launch(frameClock) {
            recomposer.runRecomposeAndApplyChanges()
        }

        init {
            testScope.advanceUntilIdle()
        }

        fun setContent(content: @Composable () -> Unit) {
            composition.setContent(content)
            flush()
        }

        fun flush() {
            Snapshot.sendApplyNotifications()
            testScope.advanceUntilIdle()
            Snapshot.sendApplyNotifications()
            testScope.advanceUntilIdle()
        }

        fun dispose() {
            composition.setContent {}
            flush()
            recomposer.cancel()
            runJob.cancel()
            testScope.advanceUntilIdle()
        }
    }

    private fun runComposeTest(block: suspend TestScope.(ComposeHarness) -> Unit) {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            runTest(dispatcher) {
                val harness = ComposeHarness(this)
                try {
                    block(harness)
                } finally {
                    harness.dispose()
                }
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `synthetic 50 Hz stream avoids effect restarts and parent recompositions compared to legacy pattern`() =
        runComposeTest { harness ->
            val sampleCount = 50
            val syntheticSamples = List(sampleCount) { idx ->
                HeadOrientation(
                    pitch = idx * 0.2f,
                    yaw = -idx * 0.3f,
                    roll = idx * 0.1f,
                )
            }

            // 1. Reproduce legacy pattern (composition read + LaunchedEffect(currentOrientation))
            val legacyStateFlow = MutableStateFlow(
                AirPodsState.INITIAL.copy(
                    connection = AirPodsTransport.ConnectionState.Connected,
                    motionStreamActive = true,
                ),
            )
            val legacyLifecycleOwner = TestLifecycleOwner(Lifecycle.State.STARTED)
            var legacyParentCompositions = 0
            var legacyEffectLaunches = 0
            var legacyLastPitchText = "--"

            harness.setContent {
                CompositionLocalProvider(LocalLifecycleOwner provides legacyLifecycleOwner) {
                    val orientationState = remember {
                        legacyStateFlow.headOrientationFlow()
                    }.collectAsStateWithLifecycle(initialValue = null)
                    val detector = remember { HeadGestureDetector(pitchNodThreshold = 15f, yawShakeThreshold = 20f) }
                    val currentOrientation = orientationState.value

                    legacyParentCompositions++

                    LaunchedEffect(currentOrientation) {
                        legacyEffectLaunches++
                        if (currentOrientation != null) {
                            detector.onSample(currentOrientation.pitch, currentOrientation.yaw, nowMs = 1_000L)
                        }
                    }

                    legacyLastPitchText = formatOrientationAxis(currentOrientation, OrientationAxis.PITCH)
                }
            }

            syntheticSamples.forEach { sample ->
                legacyStateFlow.value = legacyStateFlow.value.copy(headOrientation = sample)
                harness.flush()
            }

            assertTrue(
                "Expected legacy parent compositions ($legacyParentCompositions) >= ${1 + sampleCount}",
                legacyParentCompositions >= 1 + sampleCount,
            )
            assertEquals(1 + sampleCount, legacyEffectLaunches)
            assertEquals(formatOrientationAxis(syntheticSamples.last(), OrientationAxis.PITCH), legacyLastPitchText)

            // 2. Measure optimized implementation (single lifecycle-bound collector + isolated leaf readers)
            val newStateFlow = MutableStateFlow(
                AirPodsState.INITIAL.copy(
                    connection = AirPodsTransport.ConnectionState.Connected,
                    motionStreamActive = true,
                ),
            )
            val newLifecycleOwner = TestLifecycleOwner(Lifecycle.State.STARTED)
            var newParentCompositions = 0
            var new3DViewCompositions = 0
            var newPillContainerCompositions = 0
            var newCollectorStarts = 0
            var newPitchLeafCompositions = 0
            var newLastPitchText = "--"
            var capturedOrientationState: State<HeadOrientation?>? = null
            var fakeClockMs = 1_000L

            harness.setContent {
                CompositionLocalProvider(LocalLifecycleOwner provides newLifecycleOwner) {
                    val orientationFlow = remember {
                        newStateFlow.headOrientationFlow().onStart { newCollectorStarts++ }
                    }
                    val visualizerState = rememberSpatialMotionVisualizerState(
                        orientationFlow = orientationFlow,
                        nowMs = { fakeClockMs },
                    )
                    capturedOrientationState = visualizerState.orientationState
                    newParentCompositions++

                    // Deferred 3D view scope: holds State without reading .value in composition
                    Deferred3DViewStub(
                        orientationState = visualizerState.orientationState,
                        onCompose = { new3DViewCompositions++ },
                    )

                    // Pill container scope: holds State without reading .value in composition
                    PillContainerStub(
                        orientationState = visualizerState.orientationState,
                        axis = OrientationAxis.PITCH,
                        onContainerCompose = { newPillContainerCompositions++ },
                        onLeafCompose = { formatted ->
                            newPitchLeafCompositions++
                            newLastPitchText = formatted
                        },
                    )
                }
            }

            syntheticSamples.forEach { sample ->
                fakeClockMs += 20L // 50 Hz = 20 ms per sample
                newStateFlow.value = newStateFlow.value.copy(headOrientation = sample)
                harness.flush()
            }

            // Before vs After assertions
            assertTrue(
                "Expected optimized parent recompositions ($newParentCompositions) << legacy ($legacyParentCompositions)",
                newParentCompositions < legacyParentCompositions,
            )
            assertTrue(
                "Expected optimized collector starts ($newCollectorStarts) << legacy effect launches ($legacyEffectLaunches)",
                newCollectorStarts < legacyEffectLaunches,
            )
            assertEquals(1, newParentCompositions)
            assertEquals(1, new3DViewCompositions)
            assertEquals(1, newPillContainerCompositions)
            assertEquals(1, newCollectorStarts)
            assertEquals(1 + sampleCount, newPitchLeafCompositions)
            assertEquals(syntheticSamples.last(), capturedOrientationState?.value)
            assertEquals(formatOrientationAxis(syntheticSamples.last(), OrientationAxis.PITCH), newLastPitchText)
        }

    @Test
    fun `preserves full orientation precision and skips recomposing unchanged axes`() =
        runComposeTest { harness ->
            assertEquals("--", formatOrientationAxis(null, OrientationAxis.PITCH))
            assertEquals("--", formatOrientationAxis(null, OrientationAxis.YAW))
            assertEquals("--", formatOrientationAxis(null, OrientationAxis.ROLL))
            val sample = HeadOrientation(pitch = 12.34f, yaw = -45.67f, roll = 0.04f)
            assertEquals("%.1f°".format(12.34f), formatOrientationAxis(sample, OrientationAxis.PITCH))
            assertEquals("%.1f°".format(-45.67f), formatOrientationAxis(sample, OrientationAxis.YAW))
            assertEquals("%.1f°".format(0.04f), formatOrientationAxis(sample, OrientationAxis.ROLL))

            val stateFlow = MutableStateFlow(
                AirPodsState.INITIAL.copy(
                    connection = AirPodsTransport.ConnectionState.Connected,
                    motionStreamActive = true,
                    headOrientation = HeadOrientation(pitch = 10.0f, yaw = 0.0f, roll = 5.0f),
                ),
            )
            val lifecycleOwner = TestLifecycleOwner(Lifecycle.State.STARTED)
            var pitchCompositions = 0
            var yawCompositions = 0
            var rollCompositions = 0
            var latestYawText = ""
            var capturedState: State<HeadOrientation?>? = null

            harness.setContent {
                CompositionLocalProvider(LocalLifecycleOwner provides lifecycleOwner) {
                    val orientationFlow = remember { stateFlow.headOrientationFlow() }
                    val visualizerState = rememberSpatialMotionVisualizerState(orientationFlow = orientationFlow)
                    capturedState = visualizerState.orientationState

                    LeafAxisReader(visualizerState.orientationState, OrientationAxis.PITCH) { pitchCompositions++ }
                    LeafAxisReader(visualizerState.orientationState, OrientationAxis.YAW) { formatted ->
                        yawCompositions++
                        latestYawText = formatted
                    }
                    LeafAxisReader(visualizerState.orientationState, OrientationAxis.ROLL) { rollCompositions++ }
                }
            }

            val initialPitchCompositions = pitchCompositions
            val initialRollCompositions = rollCompositions
            val initialYawCompositions = yawCompositions

            // Change only yaw across 10 samples at 50 Hz; pitch and roll remain unchanged
            for (i in 1..10) {
                stateFlow.value = stateFlow.value.copy(
                    headOrientation = HeadOrientation(pitch = 10.0f, yaw = i * 1.5f, roll = 5.0f),
                )
                harness.flush()
            }

            assertEquals(initialPitchCompositions, pitchCompositions)
            assertEquals(initialRollCompositions, rollCompositions)
            assertEquals(initialYawCompositions + 10, yawCompositions)
            assertEquals("%.1f°".format(15.0f), latestYawText)
            assertEquals(HeadOrientation(pitch = 10.0f, yaw = 15.0f, roll = 5.0f), capturedState?.value)
        }

    @Test
    fun `detects nod and shake gestures in single collector without restarting effects`() =
        runComposeTest { harness ->
            val stateFlow = MutableStateFlow(
                AirPodsState.INITIAL.copy(
                    connection = AirPodsTransport.ConnectionState.Connected,
                    motionStreamActive = true,
                ),
            )
            val lifecycleOwner = TestLifecycleOwner(Lifecycle.State.STARTED)
            var collectorStarts = 0
            var parentCompositions = 0
            var badgeCompositions = 0
            val detectedCallbacks = mutableListOf<HeadGesture>()
            var latestBadgeGesture = HeadGesture.NONE
            var fakeClockMs = 1_000L

            harness.setContent {
                CompositionLocalProvider(LocalLifecycleOwner provides lifecycleOwner) {
                    val orientationFlow = remember {
                        stateFlow.headOrientationFlow().onStart { collectorStarts++ }
                    }
                    val visualizerState = rememberSpatialMotionVisualizerState(
                        orientationFlow = orientationFlow,
                        onGestureDetected = { gesture -> detectedCallbacks.add(gesture) },
                        nowMs = { fakeClockMs },
                    )
                    parentCompositions++

                    GestureBadgeStub(
                        gestureState = visualizerState.detectedGestureState,
                        onCompose = { gesture ->
                            badgeCompositions++
                            latestBadgeGesture = gesture
                        },
                    )
                }
            }

            assertEquals("Right after setContent", 1, parentCompositions)
            assertEquals("Right after setContent badge", 1, badgeCompositions)

            // Synthetic 50 Hz nod: 25 samples over 500 ms (20 ms intervals) oscillating +22° -> -16°
            val nodPitches = listOf(
                0f, 3f, 7f, 12f, 17f, 22f, 20f, 16f, 10f, 4f,
                -2f, -8f, -14f, -16f, -12f, -6f, 0f,
            )
            nodPitches.forEach { pitch ->
                fakeClockMs += 20L
                stateFlow.value = stateFlow.value.copy(
                    headOrientation = HeadOrientation(pitch = pitch, yaw = 0.5f, roll = 0f),
                )
                harness.flush()
            }

            assertEquals(HeadGesture.NOD, latestBadgeGesture)
            assertEquals(listOf(HeadGesture.NOD), detectedCallbacks)
            assertEquals(1, collectorStarts)
            assertEquals(1, parentCompositions)
            assertEquals(2, badgeCompositions) // initial NONE + NOD update

            // Advance past 2000 ms cooldown and feed synthetic 50 Hz shake oscillation (+25° -> -22°)
            fakeClockMs += 2_500L
            val shakeYaws = listOf(
                0f, 5f, 11f, 18f, 25f, 21f, 14f, 6f, -2f, -10f,
                -18f, -22f, -15f, -7f, 0f,
            )
            shakeYaws.forEach { yaw ->
                fakeClockMs += 20L
                stateFlow.value = stateFlow.value.copy(
                    headOrientation = HeadOrientation(pitch = 0.5f, yaw = yaw, roll = 0f),
                )
                harness.flush()
            }

            assertEquals(HeadGesture.SHAKE, latestBadgeGesture)
            assertEquals(listOf(HeadGesture.NOD, HeadGesture.SHAKE), detectedCallbacks)
            assertEquals(1, collectorStarts)
            assertEquals(1, parentCompositions)
            assertEquals(3, badgeCompositions) // initial NONE + NOD + SHAKE
        }

    @Test
    fun `handles screen entry, background ON_STOP, foreground ON_START, disconnect, reconnect, and exit disposal`() =
        runComposeTest { harness ->
            val stateFlow = MutableStateFlow(
                AirPodsState.INITIAL.copy(
                    connection = AirPodsTransport.ConnectionState.Connected,
                    motionStreamActive = true,
                ),
            )
            val lifecycleOwner = TestLifecycleOwner(Lifecycle.State.STARTED)
            var stopRequests = 0
            var collectorStarts = 0
            var activeVisualizerEntered = 0
            var activeVisualizerDisposed = 0
            var lastObservedOrientation: HeadOrientation? = null
            var isScreenMounted by mutableStateOf(true)

            harness.setContent {
                if (isScreenMounted) {
                    CompositionLocalProvider(LocalLifecycleOwner provides lifecycleOwner) {
                        val streamStatus by remember {
                            stateFlow.streamStatusFlow()
                        }.collectAsStateWithLifecycle(initialValue = false to false)
                        val (_, isStreaming) = streamStatus

                        SpatialMotionStreamLifecycleEffect(
                            onRequestStopMotionStream = { stopRequests++ },
                        )

                        if (isStreaming) {
                            val orientationFlow = remember {
                                stateFlow.headOrientationFlow().onStart { collectorStarts++ }
                            }
                            val visualizerState = rememberSpatialMotionVisualizerState(
                                orientationFlow = orientationFlow,
                            )
                            androidx.compose.runtime.DisposableEffect(Unit) {
                                activeVisualizerEntered++
                                onDispose { activeVisualizerDisposed++ }
                            }
                            SideEffect {
                                lastObservedOrientation = visualizerState.orientationState.value
                            }
                            LeafAxisReader(visualizerState.orientationState, OrientationAxis.PITCH) {
                                lastObservedOrientation = visualizerState.orientationState.value
                            }
                        }
                    }
                }
            }

            // 1. Entry while connected & streaming
            assertEquals(1, activeVisualizerEntered)
            assertEquals(1, collectorStarts)
            assertEquals(0, stopRequests)

            val firstSample = HeadOrientation(pitch = 5.0f, yaw = 2.0f, roll = 1.0f)
            stateFlow.value = stateFlow.value.copy(headOrientation = firstSample)
            harness.flush()
            assertEquals(firstSample, lastObservedOrientation)

            // 2. Background activity (ON_STOP): requests stream stop and pauses lifecycle-bound collection
            lifecycleOwner.registry.currentState = Lifecycle.State.CREATED
            harness.flush()
            assertEquals(1, stopRequests)

            val backgroundSample = HeadOrientation(pitch = 42.0f, yaw = 10.0f, roll = 0.0f)
            stateFlow.value = stateFlow.value.copy(headOrientation = backgroundSample)
            harness.flush()
            // Collection is paused below STARTED so background emission is not applied yet
            assertEquals(firstSample, lastObservedOrientation)

            // 3. Return to foreground (ON_START): collector resumes and receives current orientation
            lifecycleOwner.registry.currentState = Lifecycle.State.STARTED
            harness.flush()
            assertEquals(2, collectorStarts)
            assertEquals(backgroundSample, lastObservedOrientation)

            // 4. Disconnect: AirPodsRepository sets Disconnected, motionStreamActive = false, headOrientation = null
            stateFlow.value = stateFlow.value.copy(
                connection = AirPodsTransport.ConnectionState.Disconnected,
                motionStreamActive = false,
                headOrientation = null,
            )
            harness.flush()
            assertEquals(1, activeVisualizerDisposed)

            // 5. Reconnect and resume streaming: visualizer re-enters cleanly with a single collector
            stateFlow.value = stateFlow.value.copy(
                connection = AirPodsTransport.ConnectionState.Connected,
                motionStreamActive = true,
                headOrientation = null,
            )
            harness.flush()
            assertEquals(2, activeVisualizerEntered)
            assertEquals(3, collectorStarts)
            assertNull(lastObservedOrientation)

            val postReconnectSample = HeadOrientation(pitch = -8.5f, yaw = 14.2f, roll = 3.1f)
            stateFlow.value = stateFlow.value.copy(headOrientation = postReconnectSample)
            harness.flush()
            assertEquals(postReconnectSample, lastObservedOrientation)
            assertEquals(3, collectorStarts) // no restart on sample emission

            // 6. Screen exit (composable leaves composition): triggers stop request & disposes visualizer
            isScreenMounted = false
            harness.flush()
            assertEquals(2, stopRequests)
            assertEquals(2, activeVisualizerDisposed)
        }
}

@Composable
private fun Deferred3DViewStub(
    orientationState: State<HeadOrientation?>,
    onCompose: () -> Unit,
) {
    onCompose()
    // Mirrors HeadOrientation3DView: stores State reference without reading .value in composition
    remember(orientationState) { orientationState }
}

@Composable
private fun PillContainerStub(
    orientationState: State<HeadOrientation?>,
    axis: OrientationAxis,
    onContainerCompose: () -> Unit,
    onLeafCompose: (String) -> Unit,
) {
    onContainerCompose()
    LeafAxisReader(
        orientationState = orientationState,
        axis = axis,
        onLeafCompose = onLeafCompose,
    )
}

@Composable
private fun LeafAxisReader(
    orientationState: State<HeadOrientation?>,
    axis: OrientationAxis,
    onLeafCompose: (String) -> Unit,
) {
    val formattedValue by remember(orientationState, axis) {
        derivedStateOf { formatOrientationAxis(orientationState.value, axis) }
    }
    onLeafCompose(formattedValue)
}

@Composable
private fun GestureBadgeStub(
    gestureState: State<HeadGesture>,
    onCompose: (HeadGesture) -> Unit,
) {
    val gesture = gestureState.value
    SideEffect {
        onCompose(gesture)
    }
}
