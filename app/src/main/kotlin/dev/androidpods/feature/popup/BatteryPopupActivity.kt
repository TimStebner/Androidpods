// SPDX-License-Identifier: GPL-3.0-or-later
package dev.androidpods.feature.popup

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.androidpods.app.MainActivity
import dev.androidpods.core.data.AirPodsRepositoryProvider
import dev.androidpods.core.data.AppSettingsRepositoryProvider
import dev.androidpods.core.designsystem.AndroidpodsTheme
import kotlin.math.roundToInt

/**
 * Translucent dialog Activity for presenting the Material 3 Expressive
 * AirPods Battery Pop-up across the system when AirPods connect.
 */
class BatteryPopupActivity : ComponentActivity() {

    private var tappedOutside by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
        overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        super.onCreate(savedInstanceState)

        setContent {
            val settings by AppSettingsRepositoryProvider.settings.collectAsStateWithLifecycle()
            val state by AirPodsRepositoryProvider.state.collectAsStateWithLifecycle()

            AndroidpodsTheme(
                themeMode = settings.themeMode,
                dynamicColor = settings.dynamicColor,
            ) {
                AirPodsBatteryPopupContent(
                    state = state,
                    blurEnabled = settings.popupBlurEnabled,
                    autoDismissSeconds = settings.popupDurationSeconds,
                    dismissRequested = tappedOutside,
                    onDismiss = {
                        finish()
                    },
                    onOpenApp = {
                        val intent = Intent(this@BatteryPopupActivity, MainActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                        }
                        startActivity(intent)
                        finish()
                    },
                )
            }
        }
        fitWindowToCard()
    }

    // The window is exactly as big as the card, so the system's background blur covers the card and
    // nothing else.
    private fun fitWindowToCard() {
        val metrics = resources.displayMetrics
        // Its outline is the shape of the blurred area; the card itself draws the colour.
        window.setBackgroundDrawable(
            GradientDrawable().apply {
                cornerRadius = 32 * metrics.density
                setColor(Color.TRANSPARENT)
            },
        )
        window.setLayout(metrics.widthPixels - (32 * metrics.density).roundToInt(), WindowManager.LayoutParams.WRAP_CONTENT)
        window.setGravity(Gravity.BOTTOM)
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)
        window.attributes = window.attributes.apply {
            // Below the screen until the card is measured; the card then moves the window up.
            y = -metrics.heightPixels
            setCanPlayMoveAnimation(false)
        }
    }

    // Touches the card didn't take are taps outside of it.
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_UP) tappedOutside = true
        return true
    }

    override fun finish() {
        super.finish()
        overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
    }

    companion object {
        fun start(context: Context) {
            val intent = Intent(context, BatteryPopupActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            context.startActivity(intent)
        }
    }
}
