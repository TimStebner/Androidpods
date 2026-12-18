// SPDX-License-Identifier: GPL-3.0-or-later
package dev.androidpods.core.designsystem

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp

/**
 * Fixed height clearance above system navigation bars required so content never
 * overlaps the bottom [FloatingNavigationPill] (54dp pill + 16dp bottom margin + 14dp gap).
 */
const val FLOATING_NAV_PILL_CLEARANCE_DP = 84f

/**
 * Responsive layout dimensions scaled smoothly between compact and flagship smartphone viewports.
 */
@Immutable
data class ResponsiveMetrics(
    val allowHomeScroll: Boolean,
    val allowOnboardingScroll: Boolean,
    val onboardingHeroSize: Dp,
    val onboardingIllustrationSize: Dp,
    val onboardingHorizontalPadding: Dp,
    val onboardingVerticalPadding: Dp,
    val onboardingSectionGap: Dp,
    val onboardingActionGap: Dp,
    val onboardingCardPadding: Dp,
    val onboardingCardIconSize: Dp,
    val onboardingCardGap: Dp,
    val onboardingButtonHeight: Dp,
    val homeHorizontalPadding: Dp,
    val homeItemSpacing: Dp,
    val homeHeaderVerticalPadding: Dp,
    val homeHeroCardPadding: Dp,
    val homeHeroGap: Dp,
    val homeIllustrationHeight: Dp,
    val homeWaveformHeight: Dp,
    val homeBatteryGap: Dp,
    val homePillarVerticalPadding: Dp,
    val homePillarIconSize: Dp,
    val homePillarInnerGap: Dp,
    val homeQuickCardPadding: Dp,
)

/**
 * Computes clamped responsive [ResponsiveMetrics] from usable viewport dimensions in dp
 * (between system bars, and above [FLOATING_NAV_PILL_CLEARANCE_DP] on the Home screen).
 *
 * Normal smartphone viewports lock scrolling (`allowHomeScroll = false`, `allowOnboardingScroll = false`)
 * so single-screen layouts stay fixed above the navigation pill. Extreme split-screen/tiny viewports
 * (`< 520.dp`) or large accessibility font scales (`> 1.15f`) re-enable scrolling as a safety fallback.
 */
fun calculateResponsiveMetrics(
    availableHeightDp: Float,
    availableWidthDp: Float,
    fontScale: Float = 1f,
): ResponsiveMetrics {
    val allowScroll = availableHeightDp < 520f || fontScale > 1.15f
    val heightFraction = ((availableHeightDp - 520f) / (820f - 520f)).coerceIn(0f, 1f)
    val fontPaddingBoost = if (fontScale > 1.15f) {
        ((fontScale - 1.15f) * 6f).coerceIn(0f, 4f).dp
    } else {
        0.dp
    }

    return ResponsiveMetrics(
        allowHomeScroll = allowScroll,
        allowOnboardingScroll = allowScroll,
        onboardingHeroSize = lerp(124.dp, 220.dp, heightFraction),
        onboardingIllustrationSize = lerp(78.dp, 136.dp, heightFraction),
        onboardingHorizontalPadding = if (availableWidthDp < 370f) 16.dp else 24.dp,
        onboardingVerticalPadding = lerp(6.dp, 16.dp, heightFraction) + fontPaddingBoost,
        onboardingSectionGap = lerp(10.dp, 24.dp, heightFraction) + fontPaddingBoost,
        onboardingActionGap = lerp(12.dp, 32.dp, heightFraction) + fontPaddingBoost,
        onboardingCardPadding = lerp(10.dp, 14.dp, heightFraction) + (fontPaddingBoost * 0.5f),
        onboardingCardIconSize = lerp(28.dp, 36.dp, heightFraction),
        onboardingCardGap = lerp(6.dp, 10.dp, heightFraction) + (fontPaddingBoost * 0.5f),
        onboardingButtonHeight = lerp(48.dp, 56.dp, heightFraction),
        homeHorizontalPadding = if (availableWidthDp < 370f) 14.dp else 16.dp,
        homeItemSpacing = lerp(8.dp, 12.dp, heightFraction) + (fontPaddingBoost * 0.5f),
        homeHeaderVerticalPadding = lerp(2.dp, 8.dp, heightFraction),
        homeHeroCardPadding = lerp(12.dp, 18.dp, heightFraction) + (fontPaddingBoost * 0.5f),
        homeHeroGap = lerp(6.dp, 12.dp, heightFraction) + (fontPaddingBoost * 0.5f),
        homeIllustrationHeight = lerp(84.dp, 140.dp, heightFraction),
        homeWaveformHeight = lerp(22.dp, 32.dp, heightFraction),
        homeBatteryGap = lerp(8.dp, 14.dp, heightFraction) + (fontPaddingBoost * 0.5f),
        homePillarVerticalPadding = lerp(6.dp, 12.dp, heightFraction),
        homePillarIconSize = lerp(28.dp, 36.dp, heightFraction),
        homePillarInnerGap = lerp(4.dp, 8.dp, heightFraction) + (fontPaddingBoost * 0.5f),
        homeQuickCardPadding = lerp(10.dp, 16.dp, heightFraction) + (fontPaddingBoost * 0.5f),
    )
}
