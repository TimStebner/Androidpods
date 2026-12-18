// SPDX-License-Identifier: GPL-3.0-or-later
package dev.androidpods.core.data

import androidx.compose.runtime.Immutable
import dev.androidpods.core.airpods.HoldDuration
import dev.androidpods.core.airpods.PressSpeed

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
}

// How long the battery pop-up stays before it closes by itself.
val POPUP_DURATION_CHOICES = listOf(5, 8, 15, 30)
private const val DEFAULT_POPUP_DURATION = 8

// Only an offered value counts: 0 would mean a pop-up that never closes.
fun popupDurationOrDefault(stored: Int?): Int = stored?.takeIf { it in POPUP_DURATION_CHOICES } ?: DEFAULT_POPUP_DURATION

@Immutable
data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val autoPauseEnabled: Boolean = true,
    val autoResumeEnabled: Boolean = true,
    val pressSpeed: PressSpeed = PressSpeed.DEFAULT,
    val holdDuration: HoldDuration = HoldDuration.DEFAULT,
    val headGesturesEnabled: Boolean = true,
    val connectionBannerEnabled: Boolean = true,
    val batteryNotificationEnabled: Boolean = true,
    val batteryChipEnabled: Boolean = true,
    val batteryPopupEnabled: Boolean = true,
    val popupBlurEnabled: Boolean = true,
    val popupDurationSeconds: Int = DEFAULT_POPUP_DURATION,
    val protocolLoggingEnabled: Boolean = false,
)
