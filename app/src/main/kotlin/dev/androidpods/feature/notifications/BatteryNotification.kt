// SPDX-License-Identifier: GPL-3.0-or-later
package dev.androidpods.feature.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.getSystemService
import dev.androidpods.app.MainActivity
import dev.androidpods.app.R

private const val CHANNEL_ID = "battery_status"
private const val NOTIFICATION_ID = 1

// IMPORTANCE_LOW: battery state changes fire often (§13.4 event-driven), IMPORTANCE_DEFAULT
// would buzz the phone on every one.
fun ensureBatteryNotificationChannel(context: Context) {
    val channel = NotificationChannel(
        CHANNEL_ID,
        context.getString(R.string.notification_channel_battery),
        NotificationManager.IMPORTANCE_LOW,
    )
    context.getSystemService<NotificationManager>()?.createNotificationChannel(channel)
}

// Android 17 draws these as three large values; Android 16 keeps showing the content text.
@RequiresApi(Build.VERSION_CODES.CINNAMON_BUN)
private fun batteryMetricStyle(context: Context, state: BatteryNotificationUiState): NotificationCompat.MetricStyle {
    val style = NotificationCompat.MetricStyle()
    val labels = listOf(R.string.home_battery_left, R.string.home_battery_right, R.string.home_battery_case)
    state.metrics().zip(labels).forEach { (metric, label) ->
        style.addMetric(
            NotificationCompat.Metric(
                // Text, not FixedInt: Android would move the unit into the label ("Left (%)").
                NotificationCompat.Metric.FixedText(metric.level?.let { "$it%" } ?: "–"),
                context.getString(label),
                if (metric.isLow) {
                    NotificationCompat.SEMANTIC_STYLE_CAUTION
                } else {
                    NotificationCompat.SEMANTIC_STYLE_UNSPECIFIED
                },
            ),
        )
    }
    return style.setCriticalMetric(state.weakerBudIndex() ?: NotificationCompat.MetricStyle.METRIC_INDEX_NONE)
}

// Presentation only (§30): renders BatteryNotificationUiState, never touches Bluetooth or the
// repository beyond the state it's handed. `state == null` (disconnected, or POST_NOTIFICATIONS
// not granted) must cancel, not skip -- otherwise a disconnect leaves a stale notification
// showing the last-known percentages forever. `statusBarChip` asks Android to promote it to a Live
// Update (the status bar chip), which requires setOngoing(true). With no foreground service (§14)
// the user can still swipe it away; it returns with the next battery reading.
fun updateBatteryNotification(context: Context, state: BatteryNotificationUiState?, statusBarChip: Boolean) {
    val manager = NotificationManagerCompat.from(context)
    val granted = ActivityCompat.checkSelfPermission(
        context,
        Manifest.permission.POST_NOTIFICATIONS,
    ) == PackageManager.PERMISSION_GRANTED
    if (state == null || !granted) {
        manager.cancel(NOTIFICATION_ID)
        return
    }
    val contentIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val builder = NotificationCompat.Builder(context, CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_notification)
        .setContentTitle(context.getString(R.string.notification_battery_title))
        .setContentText(
            context.getString(
                R.string.notification_battery_text,
                state.left.level,
                state.right.level,
                state.case.level,
            ),
        )
        .setContentIntent(contentIntent)
        .setOnlyAlertOnce(true)
        .setPriority(NotificationCompat.PRIORITY_LOW)
        .setOngoing(statusBarChip)
        .setRequestPromotedOngoing(statusBarChip)
        .setShortCriticalText(if (statusBarChip) state.chipText() else null)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN) {
        builder.setStyle(batteryMetricStyle(context, state))
    }
    manager.notify(NOTIFICATION_ID, builder.build())
}
