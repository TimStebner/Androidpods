// SPDX-License-Identifier: GPL-3.0-or-later
package dev.androidpods.feature.notifications

import android.app.KeyguardManager
import android.content.Context
import android.os.PowerManager
import androidx.core.content.getSystemService
import dev.androidpods.app.MainActivity
import dev.androidpods.core.bluetooth.AirPodsTransport
import dev.androidpods.core.data.AirPodsState
import dev.androidpods.core.data.AppSettings
import dev.androidpods.feature.popup.wantsBatteryPopup
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach

// Wired once from AndroidpodsApp.onCreate() (same shape as observeAutoPause/observeWidgetUpdates)
// -- core/data must not import feature/notifications, so this observer lives here instead
// (PROJECT.md §11).
//
// Not unit-tested: Context/NotificationManager are framework calls (same precedent as
// observeAutoPause/observeWidgetUpdates). The mapping it pushes is
// BatteryNotificationContentTest's job, including the disconnect-cancels-the-notification case.
fun observeBatteryNotifications(context: Context, states: Flow<AirPodsState>, scope: CoroutineScope) {
    ensureBatteryNotificationChannel(context)
    // Settings are part of the stream, so a switch applies at once instead of at the next reading.
    combine(
        states.map { it.toBatteryNotificationUiState() },
        dev.androidpods.core.data.AppSettingsRepositoryProvider.settings,
    ) { uiState, settings ->
        uiState.takeIf { settings.batteryNotificationEnabled } to settings.batteryChipEnabled
    }
        .distinctUntilChanged()
        .onEach { (uiState, chip) -> updateBatteryNotification(context, uiState, chip) }
        .launchIn(scope)
}

// The observer above only re-posts on a state or settings change; the POST_NOTIFICATIONS grant
// that lands after the user taps Allow is neither (distinctUntilChanged already remembered the
// pre-grant emission), so without this the notification would only appear at the next battery
// reading, which can be minutes away. Called from HomeScreen's permission-result callback with
// the state HomeScreen already has from its own collectAsState() -- keeps this file free of a
// direct AirPodsRepositoryProvider read, matching observeBatteryNotifications' own shape.
fun refreshBatteryNotification(context: Context, state: AirPodsState) {
    val settings = dev.androidpods.core.data.AppSettingsRepositoryProvider.settings.value
    if (settings.batteryNotificationEnabled) {
        updateBatteryNotification(context, state.toBatteryNotificationUiState(), settings.batteryChipEnabled)
    }
}

// A locked or dark screen hides the battery pop-up, so the banner still covers that case.
fun showsConnectionBanner(settings: AppSettings, appInForeground: Boolean, screenUnlocked: Boolean): Boolean =
    settings.connectionBannerEnabled && !(wantsBatteryPopup(settings, appInForeground) && screenUnlocked)

private fun Context.isScreenUnlocked(): Boolean =
    getSystemService<PowerManager>()?.isInteractive == true &&
        getSystemService<KeyguardManager>()?.isKeyguardLocked == false

// PROJECT.md §19 "pop-up": distinctUntilChanged on just the connection field (not the whole
// AirPodsState) so this fires once per transition into Connected, not on every battery/ear-
// detection update while already connected.
fun observeConnectionNotifications(context: Context, states: Flow<AirPodsState>, scope: CoroutineScope) {
    ensureConnectionNotificationChannel(context)
    states
        .map { it.connection }
        .distinctUntilChanged()
        .filter { it == AirPodsTransport.ConnectionState.Connected }
        .onEach {
            val settings = dev.androidpods.core.data.AppSettingsRepositoryProvider.settings.value
            if (showsConnectionBanner(settings, MainActivity.isForeground, context.isScreenUnlocked())) {
                postConnectionNotification(context)
            }
        }
        .launchIn(scope)
}
