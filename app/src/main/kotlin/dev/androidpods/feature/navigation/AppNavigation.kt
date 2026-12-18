// SPDX-License-Identifier: GPL-3.0-or-later
package dev.androidpods.feature.navigation

import android.content.Context
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.androidpods.app.R
import dev.androidpods.core.designsystem.StatusBarScrim
import dev.androidpods.core.designsystem.androidpodsReduceMotion
import dev.androidpods.feature.controls.ControlsScreen
import dev.androidpods.feature.controls.ControlsSection
import dev.androidpods.feature.home.HomeScreen
import dev.androidpods.feature.settings.SettingsScreen
import dev.androidpods.feature.widgets.WidgetsScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn

enum class AppDestination(
    val labelRes: Int,
    val icon: ImageVector,
) {
    HOME(R.string.nav_home, Icons.Default.Home),
    CONTROLS(R.string.nav_controls, Icons.Default.Tune),
    WIDGETS(R.string.nav_widgets, Icons.Default.Widgets),
    SETTINGS(R.string.nav_settings, Icons.Default.Settings),
}

private fun audioPlaybackFlow(context: Context): Flow<Boolean> = callbackFlow {
    val audioManager = context.applicationContext.getSystemService(AudioManager::class.java)
    if (audioManager == null) {
        trySend(false)
        close()
        return@callbackFlow
    }
    val callback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>) {
            trySend(audioManager.isMusicActive)
        }
    }
    audioManager.registerAudioPlaybackCallback(callback, null)
    trySend(audioManager.isMusicActive)
    awaitClose {
        audioManager.unregisterAudioPlaybackCallback(callback)
    }
}.distinctUntilChanged().flowOn(Dispatchers.Default)

@Composable
fun AppScaffold(modifier: Modifier = Modifier) {
    var currentDestination by remember { mutableStateOf(AppDestination.HOME) }
    var visitedDestinations by remember { mutableStateOf(setOf(AppDestination.HOME)) }
    var controlsInitialSection by remember { mutableStateOf<ControlsSection?>(null) }
    val haptic = LocalHapticFeedback.current
    val reduceMotion = androidpodsReduceMotion()
    val context = LocalContext.current
    val isAudioPlayingFlow = remember(context) { audioPlaybackFlow(context) }
    val isAudioPlaying by isAudioPlayingFlow.collectAsStateWithLifecycle(initialValue = false)

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // 1. Retained Visited Top-Level Tabs: pure GPU alpha crossfade with zero recomposition on switch
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds(),
            ) {
                AppDestination.entries.forEach { destination ->
                    if (destination in visitedDestinations) {
                        key(destination) {
                            val isSelected = destination == currentDestination
                            val alphaState = animateFloatAsState(
                                targetValue = if (isSelected) 1f else 0f,
                                animationSpec = if (reduceMotion) {
                                    snap()
                                } else {
                                    tween(
                                        durationMillis = if (isSelected) 160 else 100,
                                        easing = FastOutSlowInEasing,
                                    )
                                },
                                label = "tab-alpha-$destination",
                            )

                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .zIndex(if (isSelected) 1f else 0f)
                                    .graphicsLayer { alpha = alphaState.value }
                                    .drawWithContent {
                                        if (alphaState.value > 0f) {
                                            drawContent()
                                        }
                                    }
                                    .then(
                                        if (isSelected) {
                                            Modifier
                                        } else {
                                            Modifier.clearAndSetSemantics {}
                                        },
                                    ),
                            ) {
                                Surface(
                                    modifier = Modifier.fillMaxSize(),
                                    color = MaterialTheme.colorScheme.surface,
                                ) {
                                    when (destination) {
                                        AppDestination.HOME -> HomeScreen(
                                            isActive = isSelected,
                                            isAudioPlaying = isAudioPlaying,
                                            onNavigateToControls = { section ->
                                                controlsInitialSection = section
                                                visitedDestinations = visitedDestinations + AppDestination.CONTROLS
                                                currentDestination = AppDestination.CONTROLS
                                            },
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                        AppDestination.CONTROLS -> ControlsScreen(
                                            isActive = isSelected,
                                            initialSection = controlsInitialSection,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                        AppDestination.WIDGETS -> WidgetsScreen(modifier = Modifier.fillMaxSize())
                                        AppDestination.SETTINGS -> SettingsScreen(modifier = Modifier.fillMaxSize())
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 2. Material 3 Expressive Status Bar Scrim
            StatusBarScrim(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter),
            )

            // 3. Floating Navigation Pill (Material 3 Expressive)
            FloatingNavigationPill(
                currentDestination = currentDestination,
                onDestinationSelected = { dest ->
                    if (dest != currentDestination) {
                        haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        controlsInitialSection = null
                        visitedDestinations = visitedDestinations + dest
                        currentDestination = dest
                    }
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 16.dp),
            )
        }
    }
}

@Composable
private fun FloatingNavigationPill(
    currentDestination: AppDestination,
    onDestinationSelected: (AppDestination) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.padding(horizontal = 16.dp),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        shadowElevation = 6.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppDestination.entries.forEach { destination ->
                val selected = destination == currentDestination
                FloatingNavPillItem(
                    destination = destination,
                    selected = selected,
                    onClick = { onDestinationSelected(destination) },
                )
            }
        }
    }
}

@Composable
private fun FloatingNavPillItem(
    destination: AppDestination,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val reduceMotion = androidpodsReduceMotion()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val itemScaleState = animateFloatAsState(
        targetValue = if (isPressed) 0.92f else 1f,
        animationSpec = if (reduceMotion) snap() else tween(durationMillis = 150, easing = FastOutSlowInEasing),
        label = "nav-item-press-scale",
    )

    val containerColorState = animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        animationSpec = if (reduceMotion) snap() else tween(durationMillis = 200, easing = FastOutSlowInEasing),
        label = "pill-container-color",
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = if (reduceMotion) snap() else tween(durationMillis = 200, easing = FastOutSlowInEasing),
        label = "pill-content-color",
    )

    val labelExpandSpec = if (reduceMotion) snap<IntSize>() else tween(durationMillis = 220, easing = FastOutSlowInEasing)
    val labelFadeInSpec = if (reduceMotion) snap<Float>() else tween(durationMillis = 180, easing = FastOutSlowInEasing)
    val labelFadeOutSpec = if (reduceMotion) snap<Float>() else tween(durationMillis = 100, easing = FastOutSlowInEasing)

    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = Color.Transparent,
        contentColor = contentColor,
        interactionSource = interactionSource,
        modifier = Modifier.graphicsLayer {
            val scale = itemScaleState.value
            scaleX = scale
            scaleY = scale
        },
    ) {
        Row(
            modifier = Modifier
                .drawBehind {
                    drawRect(color = containerColorState.value)
                }
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = destination.icon,
                contentDescription = stringResource(destination.labelRes),
                modifier = Modifier.size(22.dp),
                tint = contentColor,
            )
            AnimatedVisibility(
                visible = selected,
                enter = fadeIn(animationSpec = labelFadeInSpec) +
                    expandHorizontally(animationSpec = labelExpandSpec, expandFrom = Alignment.Start),
                exit = fadeOut(animationSpec = labelFadeOutSpec) +
                    shrinkHorizontally(animationSpec = labelExpandSpec, shrinkTowards = Alignment.Start),
            ) {
                Text(
                    text = stringResource(destination.labelRes),
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = FontWeight.Bold,
                    ),
                    color = contentColor,
                    modifier = Modifier.padding(start = 8.dp),
                    maxLines = 1,
                )
            }
        }
    }
}
