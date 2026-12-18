// SPDX-License-Identifier: GPL-3.0-or-later
package dev.androidpods.feature.controls

import dev.androidpods.core.airpods.AirPodsCapabilities
import dev.androidpods.core.airpods.PressSpeed
import dev.androidpods.core.data.AirPodsState
import dev.androidpods.core.data.HeadOrientation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ControlsStateComparisonTest {
    @Test
    fun `motion-only updates do not invalidate the controls screen`() {
        val previous = AirPodsState.INITIAL
        val motionUpdate = previous.copy(
            headOrientation = HeadOrientation(pitch = 1f, yaw = 2f, roll = 3f),
            motionStreamActive = true,
        )

        assertTrue(previous.hasSameControlsContentAs(motionUpdate))
    }

    @Test
    fun `device setting updates still invalidate the controls screen`() {
        val previous = AirPodsState.INITIAL

        assertFalse(previous.hasSameControlsContentAs(previous.copy(pressSpeed = PressSpeed.SLOW)))
    }

    @Test
    fun `controlsSectionItemIndex resolves indices for supported and unsupported capabilities`() {
        val fullCaps = AirPodsCapabilities(
            modelName = "AirPods 4",
            supportsEarDetection = true,
            supportsPressSpeed = true,
            supportsHeadGestures = true,
            supportsEarbudChime = true,
        )
        assertEquals(1, controlsSectionItemIndex(ControlsSection.EAR_DETECTION, fullCaps))
        assertEquals(3, controlsSectionItemIndex(ControlsSection.SPATIAL_MOTION, fullCaps))
        assertEquals(4, controlsSectionItemIndex(ControlsSection.FIND_MY, fullCaps))
        assertEquals(6, controlsSectionItemIndex(ControlsSection.HEAD_GESTURES, fullCaps))

        val minimalCaps = AirPodsCapabilities.UNKNOWN
        assertEquals(1, controlsSectionItemIndex(ControlsSection.EAR_DETECTION, minimalCaps))
        assertNull(controlsSectionItemIndex(ControlsSection.SPATIAL_MOTION, minimalCaps))
        assertNull(controlsSectionItemIndex(ControlsSection.FIND_MY, minimalCaps))
        assertNull(controlsSectionItemIndex(ControlsSection.HEAD_GESTURES, minimalCaps))

        val chimeOnlyCaps = minimalCaps.copy(supportsEarbudChime = true)
        assertEquals(3, controlsSectionItemIndex(ControlsSection.FIND_MY, chimeOnlyCaps))
    }
}
