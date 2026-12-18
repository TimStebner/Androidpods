// SPDX-License-Identifier: GPL-3.0-or-later
package dev.androidpods.feature.home

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForwardIos
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Face
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SpatialAudio
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.androidpods.app.R
import dev.androidpods.core.airpods.BatteryChargeStatus
import dev.androidpods.core.airpods.BatteryComponentState
import dev.androidpods.core.airpods.BatteryState
import dev.androidpods.core.airpods.CapabilityResolver
import dev.androidpods.core.airpods.EarDetectionState
import dev.androidpods.core.bluetooth.AirPodsTransport
import dev.androidpods.core.bluetooth.hasNotificationPermission
import dev.androidpods.core.bluetooth.resumeObservingAssociatedDevices
import dev.androidpods.core.data.AirPodsRepositoryProvider
import dev.androidpods.core.data.AirPodsState
import dev.androidpods.core.data.AppSettingsRepositoryProvider
import dev.androidpods.core.data.DataStoreTierProbeCache
import dev.androidpods.core.designsystem.AirPodsIllustration
import dev.androidpods.core.designsystem.AndroidpodsTheme
import dev.androidpods.core.designsystem.AudioWaveformVisualizer
import dev.androidpods.core.designsystem.ExpressiveScreenHeader
import dev.androidpods.core.designsystem.FLOATING_NAV_PILL_CLEARANCE_DP
import dev.androidpods.core.designsystem.ResponsiveMetrics
import dev.androidpods.core.designsystem.WaveformMode
import dev.androidpods.core.designsystem.androidpodsReduceMotion
import dev.androidpods.core.designsystem.androidpodsSpatialSpec
import dev.androidpods.core.designsystem.calculateResponsiveMetrics
import dev.androidpods.core.designsystem.generation
import dev.androidpods.core.designsystem.rememberAppHaptics
import dev.androidpods.feature.controls.ControlsSection
import dev.androidpods.feature.notifications.refreshBatteryNotification
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

private var notificationPermissionChecked = false

internal fun AirPodsState.hasSameHomeContentAs(other: AirPodsState): Boolean =
    connection == other.connection &&
        capabilities == other.capabilities &&
        battery == other.battery &&
        earDetection == other.earDetection &&
        motionStreamActive == other.motionStreamActive

/**
 * Material 3 Expressive Home Screen (PROJECT.md §6, §9, §10, §11, §19).
 *
 * Implements the hero container card with animated audio waveform, three battery pillars
 * for Left/Case/Right, capability-filtered controls, and a prominent disconnected state.
 */
@Composable
fun HomeScreen(
    modifier: Modifier = Modifier,
    isActive: Boolean = true,
    isAudioPlaying: Boolean = false,
    onNavigateToControls: (ControlsSection) -> Unit = {},
) {
    val initialHomeState = remember { AirPodsRepositoryProvider.state.value }
    val homeStateFlow = remember {
        AirPodsRepositoryProvider.state.distinctUntilChanged { previous, next ->
            previous.hasSameHomeContentAs(next)
        }
    }
    val state by homeStateFlow.collectAsStateWithLifecycle(initialValue = initialHomeState)
    val initialAutoPause = remember { AppSettingsRepositoryProvider.settings.value.autoPauseEnabled }
    val autoPauseFlow = remember {
        AppSettingsRepositoryProvider.settings
            .map { it.autoPauseEnabled }
            .distinctUntilChanged()
    }
    val autoPauseEnabled by autoPauseFlow.collectAsStateWithLifecycle(initialValue = initialAutoPause)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted -> if (granted) refreshBatteryNotification(context, state) }

    LaunchedEffect(Unit) {
        if (!notificationPermissionChecked) {
            notificationPermissionChecked = true
            if (!hasNotificationPermission(context)) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    HomeScreenContent(
        state = state,
        isActive = isActive,
        isAudioPlaying = isActive && isAudioPlaying,
        autoPauseActive = autoPauseEnabled,
        onToggleAutoPause = { enabled ->
            scope.launch { AppSettingsRepositoryProvider.get(context).setAutoPause(enabled) }
        },
        onRetry = {
            scope.launch {
                DataStoreTierProbeCache(context).clear()
                resumeObservingAssociatedDevices(context)
            }
        },
        onNavigateToControls = onNavigateToControls,
        modifier = modifier,
    )
}

@Composable
internal fun HomeScreenContent(
    state: AirPodsState,
    modifier: Modifier = Modifier,
    isActive: Boolean = true,
    isAudioPlaying: Boolean = false,
    autoPauseActive: Boolean = true,
    onToggleAutoPause: (Boolean) -> Unit = {},
    onRetry: () -> Unit = {},
    onNavigateToControls: (ControlsSection) -> Unit = {},
) {
    val haptics = rememberAppHaptics()
    val isConnected = state.connection == AirPodsTransport.ConnectionState.Connected
    val reduceMotion = androidpodsReduceMotion()
    val lifecycleOwner = LocalLifecycleOwner.current
    val ambientTimeSec = remember { mutableFloatStateOf(0f) }

    LaunchedEffect(isConnected, isActive, isAudioPlaying, reduceMotion, lifecycleOwner) {
        if (!isConnected || !isActive || reduceMotion) {
            return@LaunchedEffect
        }
        val frameDelayMs = if (isAudioPlaying) 16L else 33L
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var lastNanos = System.nanoTime()
            while (true) {
                delay(frameDelayMs)
                val now = System.nanoTime()
                val dtSec = ((now - lastNanos).coerceIn(0L, 100_000_000L)) / 1_000_000_000f
                lastNanos = now
                ambientTimeSec.floatValue += dtSec
            }
        }
    }

    val logoInteractionSource = remember { MutableInteractionSource() }
    val isLogoPressed by logoInteractionSource.collectIsPressedAsState()
    val logoPressScaleState = animateFloatAsState(
        targetValue = if (isLogoPressed) 0.88f else 1f,
        animationSpec = androidpodsSpatialSpec(),
        label = "logo-press-scale",
    )
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val bottomClearance = navBarBottom + FLOATING_NAV_PILL_CLEARANCE_DP.dp
    val fontScale = LocalDensity.current.fontScale

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val usableHeightDp = (maxHeight - statusBarTop - bottomClearance).value.coerceAtLeast(320f)
        val metrics = remember(usableHeightDp, maxWidth, fontScale) {
            calculateResponsiveMetrics(
                availableHeightDp = usableHeightDp,
                availableWidthDp = maxWidth.value,
                fontScale = fontScale,
            )
        }
        val fillHeroToViewport = isConnected && !metrics.allowHomeScroll

        Column(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (metrics.allowHomeScroll) {
                        Modifier.verticalScroll(rememberScrollState())
                    } else {
                        Modifier
                    },
                )
                .padding(
                    start = metrics.homeHorizontalPadding,
                    end = metrics.homeHorizontalPadding,
                    top = statusBarTop + 6.dp,
                    bottom = bottomClearance,
                ),
            verticalArrangement = Arrangement.spacedBy(metrics.homeItemSpacing),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // 1. Brand Hero Header with Custom Androidpods App Icon
            ExpressiveScreenHeader(
                title = stringResource(R.string.app_name),
                subtitle = if (isConnected) stringResource(R.string.home_header_connected_subtitle, state.capabilities.modelName) else stringResource(R.string.home_header_disconnected_subtitle),
                verticalPadding = metrics.homeHeaderVerticalPadding,
                badgeContent = {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xFF04112A),
                        shadowElevation = 4.dp,
                        modifier = Modifier
                            .size(48.dp)
                            .graphicsLayer {
                                val scale = logoPressScaleState.value
                                scaleX = scale
                                scaleY = scale
                            }
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(
                                interactionSource = logoInteractionSource,
                                indication = null,
                            ) {
                                haptics.tick()
                            },
                    ) {
                        Image(
                            painter = painterResource(R.drawable.ic_launcher_foreground),
                            contentDescription = stringResource(R.string.home_logo_description),
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = 1.5f
                                    scaleY = 1.5f
                                },
                        )
                    }
                },
                trailingAction = {
                    ConnectionBadge(
                        connection = state.connection,
                        isActive = isActive,
                        externalTimeSec = ambientTimeSec,
                    )
                },
            )

            // 2. Hero Device Card Container (flexibly absorbs remaining viewport height above the pill)
            HeroDeviceCard(
                state = state,
                isActive = isActive,
                isAudioPlaying = isAudioPlaying,
                ambientTimeSec = ambientTimeSec,
                metrics = metrics,
                fillAvailableHeight = fillHeroToViewport,
                onRetry = onRetry,
                modifier = if (fillHeroToViewport) Modifier.weight(1f) else Modifier,
            )

            // 3. Feature Cards when Connected
            if (isConnected) {
                AutoPauseCard(
                    active = autoPauseActive,
                    metrics = metrics,
                    onToggle = { active ->
                        haptics.confirm()
                        onToggleAutoPause(active)
                    },
                )

                if (state.capabilities.supportsHeadGestures) {
                    HeadGesturesQuickCard(
                        metrics = metrics,
                        onClick = { onNavigateToControls(ControlsSection.HEAD_GESTURES) },
                    )
                }

                SpatialAudioQuickCard(
                    state = state,
                    metrics = metrics,
                    onClick = { onNavigateToControls(ControlsSection.SPATIAL_MOTION) },
                )
            } else {
                // 4. Rich Disconnected / Failed State
                DisconnectedGuideCard(
                    connection = state.connection,
                    cardPadding = metrics.homeHeroCardPadding,
                    onRetry = onRetry,
                )
            }
        }
    }
}

/**
 * Top Device Hero Card holding device title, refresh trigger, animated illustration & waveform,
 * and the 3 battery/status pillars for Left pod, Case, and Right pod.
 */
@Composable
private fun HeroDeviceCard(
    state: AirPodsState,
    isActive: Boolean,
    isAudioPlaying: Boolean,
    ambientTimeSec: androidx.compose.runtime.State<Float>,
    metrics: ResponsiveMetrics,
    fillAvailableHeight: Boolean,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberAppHaptics()
    val scope = rememberCoroutineScope()
    var isRefreshing by remember { mutableStateOf(false) }

    val refreshRotationState = animateFloatAsState(
        targetValue = if (isRefreshing) 360f else 0f,
        animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing),
        label = "refresh-rotation",
        finishedListener = { isRefreshing = false },
    )

    val isConnected = state.connection == AirPodsTransport.ConnectionState.Connected

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(32.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(
            modifier = Modifier
                .then(if (fillAvailableHeight) Modifier.fillMaxHeight() else Modifier)
                .padding(metrics.homeHeroCardPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Header Row: Device Name & Badges
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isConnected) state.capabilities.modelName else stringResource(R.string.home_device_fallback),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Black),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = when (state.connection) {
                            AirPodsTransport.ConnectionState.Connected -> stringResource(R.string.home_connection_active)
                            AirPodsTransport.ConnectionState.Connecting -> stringResource(R.string.home_connection_connecting)
                            is AirPodsTransport.ConnectionState.Failed -> stringResource(R.string.home_connection_failed)
                            AirPodsTransport.ConnectionState.Disconnected -> stringResource(R.string.home_connection_disconnected)
                        },
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                IconButton(
                    onClick = {
                        haptics.tick()
                        isRefreshing = true
                        scope.launch { onRetry() }
                    },
                    modifier = Modifier.size(38.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = stringResource(R.string.home_refresh_connection_description),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .size(22.dp)
                            .graphicsLayer { rotationZ = refreshRotationState.value },
                    )
                }
            }

            Spacer(modifier = Modifier.height(metrics.homeHeroGap))

            // AirPods Illustration + Event-Driven Audio Waveform (standby ripple when silent, full wave during playback)
            if (isConnected) {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (fillAvailableHeight) {
                                Modifier
                                    .weight(1f)
                                    .heightIn(min = 76.dp, max = 176.dp)
                            } else {
                                Modifier.height(metrics.homeIllustrationHeight)
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    val artHeight = maxHeight.coerceIn(72.dp, 168.dp)
                    val artWidth = minOf(artHeight * 1.80f, maxWidth)
                    AirPodsIllustration(
                        tint = MaterialTheme.colorScheme.primary,
                        pulsing = isActive,
                        generation = state.capabilities.generation,
                        modifier = Modifier.size(
                            width = artWidth,
                            height = artHeight,
                        ),
                        isAudioPlaying = isAudioPlaying,
                        externalTimeSec = ambientTimeSec,
                    )
                }

                Spacer(modifier = Modifier.height(metrics.homeHeroGap * 0.75f))

                AudioWaveformVisualizer(
                    mode = when {
                        !isActive -> WaveformMode.OFF
                        isAudioPlaying -> WaveformMode.ACTIVE
                        else -> WaveformMode.STANDBY
                    },
                    heightDp = metrics.homeWaveformHeight,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.9f),
                    modifier = Modifier.padding(horizontal = 12.dp),
                    externalTimeSec = ambientTimeSec,
                )
            } else {
                AudioWaveformVisualizer(
                    mode = WaveformMode.OFF,
                    heightDp = metrics.homeWaveformHeight,
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }

            Spacer(modifier = Modifier.height(metrics.homeBatteryGap))

            // 3 Battery & Status Pillars: Left, Case, Right (Unified harmonious container)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                UnifiedBatteryPillar(
                    label = stringResource(R.string.home_battery_left),
                    icon = Icons.Outlined.Headphones,
                    battery = state.battery?.left,
                    inEar = state.earDetection?.leftInEar,
                    isCase = false,
                    isConnected = isConnected,
                    metrics = metrics,
                    modifier = Modifier.weight(1f),
                )

                UnifiedBatteryPillar(
                    label = stringResource(R.string.home_battery_case),
                    icon = Icons.Outlined.Lock,
                    battery = state.battery?.case,
                    isCase = true,
                    isConnected = isConnected,
                    metrics = metrics,
                    modifier = Modifier.weight(1f),
                )

                UnifiedBatteryPillar(
                    label = stringResource(R.string.home_battery_right),
                    icon = Icons.Outlined.Headphones,
                    battery = state.battery?.right,
                    inEar = state.earDetection?.rightInEar,
                    isCase = false,
                    isConnected = isConnected,
                    metrics = metrics,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/**
 * Unified battery pillar displaying battery percentage, charging state, in-ear/case status,
 * and bottom action hint with spring physics interaction and harmonious Material 3 surfaces.
 */
@Composable
private fun UnifiedBatteryPillar(
    label: String,
    icon: ImageVector,
    battery: BatteryComponentState?,
    isConnected: Boolean,
    metrics: ResponsiveMetrics,
    modifier: Modifier = Modifier,
    inEar: Boolean? = null,
    isCase: Boolean = false,
) {
    val haptics = rememberAppHaptics()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScaleState = animateFloatAsState(
        targetValue = if (isPressed) 0.94f else 1f,
        animationSpec = androidpodsSpatialSpec(),
        label = "pillar-press-$label",
    )

    val animatedLevel by animateIntAsState(
        targetValue = battery?.level ?: 0,
        animationSpec = androidpodsSpatialSpec(),
        label = "pillar-level-$label",
    )

    val isCharging = battery?.status == BatteryChargeStatus.CHARGING

    Surface(
        modifier = modifier
            .alpha(if (isConnected) 1f else 0.55f)
            .graphicsLayer {
                val scale = pressScaleState.value
                scaleX = scale
                scaleY = scale
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = isConnected,
            ) { haptics.tick() },
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
        ),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = metrics.homePillarVerticalPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Unified top circular icon badge (same primaryContainer across Left, Case, Right!)
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(metrics.homePillarIconSize),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier
                        .padding(metrics.homePillarIconSize * 0.22f)
                        .size(metrics.homePillarIconSize * 0.56f),
                )
            }

            Spacer(modifier = Modifier.height(metrics.homePillarInnerGap * 0.8f))

            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(modifier = Modifier.height(2.dp))

            // Percentage & Charging indicator
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = if (isConnected && battery != null) "$animatedLevel%" else "--",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Black),
                    color = if (isCharging) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
                if (isConnected && isCharging) {
                    Icon(
                        imageVector = Icons.Outlined.Bolt,
                        contentDescription = stringResource(R.string.charging_description),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            // Status tag
            val statusText = when {
                !isConnected -> stringResource(R.string.home_status_offline)
                isCase -> if (isCharging) stringResource(R.string.home_status_charging) else stringResource(R.string.home_status_case_ready)
                inEar == true -> stringResource(R.string.home_status_in_ear)
                inEar == false -> stringResource(R.string.home_status_out_of_ear)
                isCharging -> stringResource(R.string.home_status_charging)
                else -> stringResource(R.string.home_status_ready)
            }
            val isStatusActive = inEar == true || isCharging

            Text(
                text = statusText,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                color = if (isStatusActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(modifier = Modifier.height(metrics.homePillarInnerGap))

            // Bottom Action Pill
            val actionText = when {
                isCase -> if (isCharging) stringResource(R.string.home_status_charging) else stringResource(R.string.home_status_in_case)
                inEar == true -> stringResource(R.string.home_status_in_ear)
                else -> stringResource(R.string.home_action_press_stem)
            }

            Surface(
                shape = CircleShape,
                color = if (isStatusActive) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
            ) {
                Text(
                    text = actionText,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = if (isStatusActive) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
    }
}

/**
 * Quick Action card for Automatic Media Pause.
 */
@Composable
private fun AutoPauseCard(
    active: Boolean,
    metrics: ResponsiveMetrics,
    onToggle: (Boolean) -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(metrics.homeQuickCardPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.home_quick_auto_pause_title),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (active) stringResource(R.string.home_quick_auto_pause_active) else stringResource(R.string.home_quick_auto_pause_inactive),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = active,
                onCheckedChange = onToggle,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                    checkedTrackColor = MaterialTheme.colorScheme.primary,
                ),
            )
        }
    }
}

/**
 * Quick Action card displaying Head Gestures status with spring physics.
 */
@Composable
private fun HeadGesturesQuickCard(
    metrics: ResponsiveMetrics,
    onClick: () -> Unit,
) {
    val haptics = rememberAppHaptics()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScaleState = animateFloatAsState(
        targetValue = if (isPressed) 0.96f else 1f,
        animationSpec = androidpodsSpatialSpec(),
        label = "headgestures-press-scale",
    )

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                val scale = pressScaleState.value
                scaleX = scale
                scaleY = scale
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
            ) {
                haptics.tick()
                onClick()
            },
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(metrics.homeQuickCardPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    modifier = Modifier.size(42.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Face,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier
                            .padding(10.dp)
                            .size(22.dp),
                    )
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column {
                    Text(
                        text = stringResource(R.string.controls_head_gestures_header),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.home_head_gestures_summary),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.size(32.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowForwardIos,
                    contentDescription = stringResource(R.string.home_open_setting_description),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(8.dp)
                        .size(14.dp),
                )
            }
        }
    }
}

/**
 * Quick Action card displaying Spatial Motion stream status with spring physics.
 */
@Composable
private fun SpatialAudioQuickCard(
    state: AirPodsState,
    metrics: ResponsiveMetrics,
    onClick: () -> Unit,
) {
    val haptics = rememberAppHaptics()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScaleState = animateFloatAsState(
        targetValue = if (isPressed) 0.96f else 1f,
        animationSpec = androidpodsSpatialSpec(),
        label = "spatial-press-scale",
    )

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                val scale = pressScaleState.value
                scaleX = scale
                scaleY = scale
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
            ) {
                haptics.tick()
                onClick()
            },
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(metrics.homeQuickCardPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(42.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.SpatialAudio,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier
                            .padding(10.dp)
                            .size(22.dp),
                    )
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column {
                    Text(
                        text = stringResource(R.string.spatial_motion_title),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(if (state.motionStreamActive) R.string.home_spatial_active else R.string.home_spatial_ready),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.size(32.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowForwardIos,
                    contentDescription = stringResource(R.string.home_open_setting_description),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(8.dp)
                        .size(14.dp),
                )
            }
        }
    }
}

/**
 * Rich Disconnected Guide Card with clear steps and prominent reconnect CTA button.
 */
@Composable
private fun DisconnectedGuideCard(
    connection: AirPodsTransport.ConnectionState,
    onRetry: () -> Unit,
    cardPadding: androidx.compose.ui.unit.Dp = 24.dp,
) {
    val haptics = rememberAppHaptics()
    val isFailed = connection is AirPodsTransport.ConnectionState.Failed

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isFailed) {
                MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f)
            } else {
                MaterialTheme.colorScheme.surfaceContainer
            },
        ),
    ) {
        Column(
            modifier = Modifier.padding(cardPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Surface(
                shape = CircleShape,
                color = if (isFailed) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(56.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Bluetooth,
                    contentDescription = null,
                    tint = if (isFailed) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier
                        .padding(14.dp)
                        .size(28.dp),
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = stringResource(if (isFailed) R.string.home_connection_issue else R.string.home_airpods_disconnected),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Black),
                color = if (isFailed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = if (connection is AirPodsTransport.ConnectionState.Failed) {
                    connection.reason
                } else {
                    stringResource(R.string.home_disconnected_hint)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )

            Spacer(modifier = Modifier.height(20.dp))

            Button(
                onClick = {
                    haptics.confirm()
                    onRetry()
                },
                shape = CircleShape,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.home_reconnect_button),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                )
            }
        }
    }
}

@Composable
private fun ConnectionBadge(
    connection: AirPodsTransport.ConnectionState,
    isActive: Boolean = true,
    externalTimeSec: androidx.compose.runtime.State<Float>? = null,
) {
    val badgeColor by animateColorAsState(
        targetValue = when (connection) {
            AirPodsTransport.ConnectionState.Connected -> MaterialTheme.colorScheme.primaryContainer
            AirPodsTransport.ConnectionState.Connecting -> MaterialTheme.colorScheme.tertiaryContainer
            is AirPodsTransport.ConnectionState.Failed -> MaterialTheme.colorScheme.errorContainer
            AirPodsTransport.ConnectionState.Disconnected -> MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = androidpodsSpatialSpec(),
        label = "connection-badge-color",
    )
    val textColor = when (connection) {
        AirPodsTransport.ConnectionState.Connected -> MaterialTheme.colorScheme.onPrimaryContainer
        AirPodsTransport.ConnectionState.Connecting -> MaterialTheme.colorScheme.onTertiaryContainer
        is AirPodsTransport.ConnectionState.Failed -> MaterialTheme.colorScheme.onErrorContainer
        AirPodsTransport.ConnectionState.Disconnected -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    val reduceMotion = androidpodsReduceMotion()
    val isConnected = connection == AirPodsTransport.ConnectionState.Connected
    val lifecycleOwner = LocalLifecycleOwner.current
    val dotAlphaState = remember { mutableFloatStateOf(1f) }

    LaunchedEffect(isConnected, isActive, reduceMotion, lifecycleOwner, externalTimeSec) {
        if (externalTimeSec != null || !isConnected || !isActive || reduceMotion) {
            dotAlphaState.floatValue = 1f
            return@LaunchedEffect
        }
        val speedRadPerSec = (2.0 * PI / 2.2).toFloat()
        var phase = 0f
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var lastNanos = System.nanoTime()
            while (true) {
                delay(33L)
                val now = System.nanoTime()
                val dtSec = ((now - lastNanos).coerceIn(0L, 100_000_000L)) / 1_000_000_000f
                lastNanos = now
                phase = (phase + dtSec * speedRadPerSec) % (2.0 * PI).toFloat()
                dotAlphaState.floatValue = 0.7f + 0.3f * sin(phase)
            }
        }
    }

    Surface(
        shape = CircleShape,
        color = badgeColor,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (isConnected) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .size(7.dp)
                        .graphicsLayer {
                            alpha = if (!isActive || reduceMotion) {
                                1f
                            } else if (externalTimeSec != null) {
                                0.7f + 0.3f * sin(externalTimeSec.value * (2.0 * PI / 2.2).toFloat())
                            } else {
                                dotAlphaState.floatValue
                            }
                        },
                ) {}
            }
            Text(
                text = connection.description(),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = textColor,
            )
        }
    }
}

@Composable
private fun AirPodsTransport.ConnectionState.description(): String = when (this) {
    AirPodsTransport.ConnectionState.Connected -> stringResource(R.string.home_connected_title)
    AirPodsTransport.ConnectionState.Connecting -> stringResource(R.string.home_connecting_title)
    is AirPodsTransport.ConnectionState.Failed -> stringResource(R.string.home_tier_b_unavailable_title)
    AirPodsTransport.ConnectionState.Disconnected -> stringResource(R.string.home_disconnected_title)
}

@Preview(name = "Connected Light Mode", showBackground = true)
@Composable
private fun HomeScreenConnectedPreview() {
    AndroidpodsTheme(darkTheme = false, dynamicColor = false) {
        HomeScreenContent(
            state = AirPodsState.INITIAL.copy(
                connection = AirPodsTransport.ConnectionState.Connected,
                capabilities = CapabilityResolver.resolve("A3050"),
                battery = BatteryState(
                    left = BatteryComponentState(94, BatteryChargeStatus.NOT_CHARGING),
                    right = BatteryComponentState(88, BatteryChargeStatus.NOT_CHARGING),
                    case = BatteryComponentState(76, BatteryChargeStatus.CHARGING),
                ),
                earDetection = EarDetectionState(leftInEar = true, rightInEar = true),
            ),
        )
    }
}

@Preview(name = "Connected Dark Mode", showBackground = true)
@Composable
private fun HomeScreenConnectedDarkPreview() {
    AndroidpodsTheme(darkTheme = true, dynamicColor = false) {
        HomeScreenContent(
            state = AirPodsState.INITIAL.copy(
                connection = AirPodsTransport.ConnectionState.Connected,
                capabilities = CapabilityResolver.resolve("A3050"),
                battery = BatteryState(
                    left = BatteryComponentState(94, BatteryChargeStatus.NOT_CHARGING),
                    right = BatteryComponentState(88, BatteryChargeStatus.NOT_CHARGING),
                    case = BatteryComponentState(76, BatteryChargeStatus.CHARGING),
                ),
                earDetection = EarDetectionState(leftInEar = true, rightInEar = true),
            ),
        )
    }
}
