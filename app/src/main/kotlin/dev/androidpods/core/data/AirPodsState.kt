// SPDX-License-Identifier: GPL-3.0-or-later
package dev.androidpods.core.data

import androidx.compose.runtime.Immutable
import dev.androidpods.core.airpods.AirPodsCapabilities
import dev.androidpods.core.airpods.BatteryState
import dev.androidpods.core.airpods.EarDetectionState
import dev.androidpods.core.airpods.HeadGesturesState
import dev.androidpods.core.airpods.HoldDuration
import dev.androidpods.core.airpods.PressSpeed
import dev.androidpods.core.bluetooth.AirPodsTransport

@Immutable
data class HeadOrientation(
    val pitch: Float,
    val yaw: Float,
    val roll: Float,
)

// The single authoritative state (PROJECT.md §10): Compose UI, widgets, Quick Settings and
// notifications all derive from this, never from a feature-local copy.
@Immutable
data class AirPodsState(
    val connection: AirPodsTransport.ConnectionState,
    val capabilities: AirPodsCapabilities,
    val battery: BatteryState?,
    val earDetection: EarDetectionState?,
    val pressSpeed: PressSpeed? = null,
    val holdDuration: HoldDuration? = null,
    val headGesturesState: HeadGesturesState? = null,
    val headOrientation: HeadOrientation? = null,
    val motionStreamActive: Boolean = false,
) {
    companion object {
        val INITIAL = AirPodsState(
            connection = AirPodsTransport.ConnectionState.Disconnected,
            capabilities = AirPodsCapabilities.UNKNOWN,
            battery = null,
            earDetection = null,
            pressSpeed = null,
            holdDuration = null,
            headGesturesState = null,
            headOrientation = null,
            motionStreamActive = false,
        )
    }
}
