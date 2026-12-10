// SPDX-License-Identifier: GPL-3.0-or-later
package dev.androidpods.feature.notifications

import dev.androidpods.core.airpods.BatteryChargeStatus
import dev.androidpods.core.airpods.BatteryComponentState
import dev.androidpods.core.airpods.BatteryState
import dev.androidpods.core.bluetooth.AirPodsTransport
import dev.androidpods.core.data.AirPodsState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BatteryNotificationContentTest {
    @Test
    fun `disconnected state maps to null so the notification is cancelled`() {
        assertNull(AirPodsState.INITIAL.toBatteryNotificationUiState())
    }

    @Test
    fun `connected state with no battery reading yet maps to null`() {
        val state = AirPodsState.INITIAL.copy(connection = AirPodsTransport.ConnectionState.Connected, battery = null)
        assertNull(state.toBatteryNotificationUiState())
    }

    @Test
    fun `connected state with a battery reading maps to Battery with the same values`() {
        val battery = BatteryState(
            left = BatteryComponentState(95, BatteryChargeStatus.NOT_CHARGING),
            right = BatteryComponentState(96, BatteryChargeStatus.NOT_CHARGING),
            case = BatteryComponentState(60, BatteryChargeStatus.CHARGING),
        )
        val state = AirPodsState.INITIAL.copy(connection = AirPodsTransport.ConnectionState.Connected, battery = battery)
        assertEquals(
            BatteryNotificationUiState(left = battery.left, right = battery.right, case = battery.case),
            state.toBatteryNotificationUiState(),
        )
    }

    private fun buds(left: Int, right: Int, leftStatus: BatteryChargeStatus = BatteryChargeStatus.NOT_CHARGING) =
        BatteryNotificationUiState(
            left = BatteryComponentState(left, leftStatus),
            right = BatteryComponentState(right, BatteryChargeStatus.NOT_CHARGING),
            case = BatteryComponentState(10, BatteryChargeStatus.NOT_CHARGING),
        )

    @Test
    fun `chip shows the weaker bud and ignores the case`() {
        assertEquals("40%", buds(left = 90, right = 40).chipText())
    }

    @Test
    fun `chip skips a bud that only has a last-known level`() {
        assertEquals("90%", buds(left = 40, right = 90, leftStatus = BatteryChargeStatus.DISCONNECTED).chipText())
    }

    @Test
    fun `chip has no text when neither bud reports a level`() {
        val both = buds(left = 40, right = 90, leftStatus = BatteryChargeStatus.DISCONNECTED)
        assertNull(both.copy(right = both.right.copy(status = BatteryChargeStatus.DISCONNECTED)).chipText())
    }

    @Test
    fun `metrics are left, right, case and only an uncharged value up to 20 percent is low`() {
        val state = BatteryNotificationUiState(
            left = BatteryComponentState(20, BatteryChargeStatus.NOT_CHARGING),
            right = BatteryComponentState(20, BatteryChargeStatus.CHARGING),
            case = BatteryComponentState(21, BatteryChargeStatus.NOT_CHARGING),
        )
        assertEquals(
            listOf(BatteryMetric(20, isLow = true), BatteryMetric(20, isLow = false), BatteryMetric(21, isLow = false)),
            state.metrics(),
        )
    }

    @Test
    fun `a metric keeps the last-known level but has none if it never reported`() {
        val state = buds(left = 0, right = 15, leftStatus = BatteryChargeStatus.DISCONNECTED)
            .copy(case = BatteryComponentState(10, BatteryChargeStatus.DISCONNECTED))
        assertEquals(
            listOf(BatteryMetric(null, isLow = false), BatteryMetric(15, isLow = true), BatteryMetric(10, isLow = false)),
            state.metrics(),
        )
    }

    @Test
    fun `critical metric is the weaker connected bud`() {
        assertEquals(1, buds(left = 90, right = 40).weakerBudIndex())
        assertEquals(1, buds(left = 40, right = 90, leftStatus = BatteryChargeStatus.DISCONNECTED).weakerBudIndex())
        val none = buds(left = 40, right = 90, leftStatus = BatteryChargeStatus.DISCONNECTED)
        assertNull(none.copy(right = none.right.copy(status = BatteryChargeStatus.DISCONNECTED)).weakerBudIndex())
    }

    @Test
    fun `a disconnect after being connected maps back to null`() {
        val battery = BatteryState(
            left = BatteryComponentState(95, BatteryChargeStatus.NOT_CHARGING),
            right = BatteryComponentState(96, BatteryChargeStatus.NOT_CHARGING),
            case = BatteryComponentState(60, BatteryChargeStatus.CHARGING),
        )
        val state = AirPodsState.INITIAL.copy(connection = AirPodsTransport.ConnectionState.Disconnected, battery = battery)
        assertNull(state.toBatteryNotificationUiState())
    }
}
