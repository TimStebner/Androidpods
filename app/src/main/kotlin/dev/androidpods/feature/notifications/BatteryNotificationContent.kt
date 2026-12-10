// SPDX-License-Identifier: GPL-3.0-or-later
package dev.androidpods.feature.notifications

import dev.androidpods.core.airpods.BatteryChargeStatus
import dev.androidpods.core.airpods.BatteryComponentState
import dev.androidpods.core.bluetooth.AirPodsTransport
import dev.androidpods.core.data.AirPodsState

// null means "no notification" (disconnected, or connected with no battery reading yet): the
// observer must cancel rather than skip, or a disconnect leaves a stale ongoing notification
// showing the last-known percentages forever.
data class BatteryNotificationUiState(
    val left: BatteryComponentState,
    val right: BatteryComponentState,
    val case: BatteryComponentState,
)

fun AirPodsState.toBatteryNotificationUiState(): BatteryNotificationUiState? {
    if (connection !is AirPodsTransport.ConnectionState.Connected) return null
    return battery?.let { BatteryNotificationUiState(it.left, it.right, it.case) }
}

// Status bar chip: the weaker bud runs out first. A DISCONNECTED bud only carries a stale
// last-known level (AirPodsRepository), so it doesn't count.
private fun BatteryNotificationUiState.weakerBud(): IndexedValue<BatteryComponentState>? =
    listOf(left, right).withIndex()
        .filter { it.value.status != BatteryChargeStatus.DISCONNECTED }
        .minByOrNull { it.value.level }

// Also the bud's position in metrics(), which starts with left and right.
fun BatteryNotificationUiState.weakerBudIndex(): Int? = weakerBud()?.index

fun BatteryNotificationUiState.chipText(): String? = weakerBud()?.let { "${it.value.level}%" }

// level == null: never reported, so show a dash rather than a made-up 0%.
data class BatteryMetric(val level: Int?, val isLow: Boolean)

// The large values of the notification: left, right, case. "Low" matches the pop-up's amber.
fun BatteryNotificationUiState.metrics(): List<BatteryMetric> = listOf(left, right, case).map {
    BatteryMetric(
        level = it.level.takeUnless { level -> level == 0 && it.status == BatteryChargeStatus.DISCONNECTED },
        isLow = it.status == BatteryChargeStatus.NOT_CHARGING && it.level <= 20,
    )
}
