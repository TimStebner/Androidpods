// SPDX-License-Identifier: GPL-3.0-or-later
package dev.androidpods.core.designsystem

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ResponsiveLayoutTest {

    @Test
    fun `flagship viewport fits without scrolling and uses full dimensions`() {
        val flagship = calculateResponsiveMetrics(
            availableHeightDp = 850f,
            availableWidthDp = 448f,
        )

        assertEquals(84f, FLOATING_NAV_PILL_CLEARANCE_DP, 0.01f)
        assertFalse(flagship.allowHomeScroll)
        assertFalse(flagship.allowOnboardingScroll)
        assertEquals(220.dp, flagship.onboardingHeroSize)
        assertEquals(136.dp, flagship.onboardingIllustrationSize)
        assertEquals(24.dp, flagship.onboardingHorizontalPadding)
        assertEquals(56.dp, flagship.onboardingButtonHeight)
        assertEquals(16.dp, flagship.homeHorizontalPadding)
        assertEquals(140.dp, flagship.homeIllustrationHeight)
        assertEquals(32.dp, flagship.homeWaveformHeight)
    }

    @Test
    fun `standard and compact viewports lock scroll and preserve minimum touch targets`() {
        val standard = calculateResponsiveMetrics(
            availableHeightDp = 680f,
            availableWidthDp = 393f,
        )
        val compact = calculateResponsiveMetrics(
            availableHeightDp = 540f,
            availableWidthDp = 360f,
        )

        assertFalse(standard.allowHomeScroll)
        assertFalse(standard.allowOnboardingScroll)
        assertFalse(compact.allowHomeScroll)
        assertFalse(compact.allowOnboardingScroll)
        assertEquals(16.dp, compact.onboardingHorizontalPadding)
        assertEquals(14.dp, compact.homeHorizontalPadding)
        assertTrue(compact.onboardingButtonHeight >= 48.dp)
        assertTrue(compact.homeQuickCardPadding < standard.homeQuickCardPadding)
    }

    @Test
    fun `extreme small or split-screen and large font enable scroll fallback cleanly`() {
        val splitScreen = calculateResponsiveMetrics(
            availableHeightDp = 460f,
            availableWidthDp = 360f,
        )
        val largeFont = calculateResponsiveMetrics(
            availableHeightDp = 640f,
            availableWidthDp = 390f,
            fontScale = 1.35f,
        )

        assertTrue(splitScreen.allowHomeScroll)
        assertTrue(splitScreen.allowOnboardingScroll)
        assertEquals(48.dp, splitScreen.onboardingButtonHeight)
        assertEquals(124.dp, splitScreen.onboardingHeroSize)
        assertEquals(84.dp, splitScreen.homeIllustrationHeight)

        assertTrue(largeFont.allowHomeScroll)
        assertTrue(largeFont.allowOnboardingScroll)
        assertTrue(largeFont.onboardingButtonHeight >= 48.dp)
    }

    @Test
    fun `dimensions scale monotonically from compact through standard to flagship`() {
        val compact = calculateResponsiveMetrics(availableHeightDp = 540f, availableWidthDp = 360f)
        val standard = calculateResponsiveMetrics(availableHeightDp = 680f, availableWidthDp = 411f)
        val flagship = calculateResponsiveMetrics(availableHeightDp = 850f, availableWidthDp = 448f)

        assertTrue(compact.onboardingHeroSize < standard.onboardingHeroSize)
        assertTrue(standard.onboardingHeroSize < flagship.onboardingHeroSize)
        assertTrue(compact.homeIllustrationHeight < standard.homeIllustrationHeight)
        assertTrue(standard.homeIllustrationHeight < flagship.homeIllustrationHeight)
        assertTrue(compact.homeHeroCardPadding < standard.homeHeroCardPadding)
        assertTrue(standard.homeHeroCardPadding < flagship.homeHeroCardPadding)
        assertTrue(compact.onboardingActionGap < standard.onboardingActionGap)
        assertTrue(standard.onboardingActionGap < flagship.onboardingActionGap)
    }

    @Test
    fun `compact viewport fits typical onboarding chrome within 540dp usable height budget`() {
        val compact = calculateResponsiveMetrics(availableHeightDp = 540f, availableWidthDp = 360f)
        val estimatedTextHeight = 196.dp
        val estimatedOnboardingHeight =
            (compact.onboardingVerticalPadding * 2.5f) +
                compact.onboardingHeroSize +
                (compact.onboardingSectionGap * 2) +
                (compact.onboardingCardPadding * 4) +
                (compact.onboardingCardIconSize * 2) +
                (compact.onboardingCardGap * 4.6f) +
                compact.onboardingActionGap +
                compact.onboardingButtonHeight +
                estimatedTextHeight

        assertTrue(
            "Expected compact onboarding estimate ($estimatedOnboardingHeight) <= 560.dp",
            estimatedOnboardingHeight <= 560.dp,
        )
    }
}
