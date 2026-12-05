// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FooterIndicatorPolicyTest {
    @Test fun recordingMicUsesPremiumDeepRubyNotNeonRed() {
        val light = FooterIndicatorPolicy.voiceTint(false)
        val dark = FooterIndicatorPolicy.voiceTint(true)
        assertEquals(0xFFAC1537.toInt(), light)
        assertEquals(0xFFD83250.toInt(), dark)
    }

    @Test fun processingPulseMatchesRubyPeakAndAlwaysBounded() {
        assertEquals(0f, FooterIndicatorPolicy.pulseIntensity(-1f, false), 0f)
        assertEquals(1f, FooterIndicatorPolicy.pulseIntensity(2f, false), 0f)
        assertEquals(1f, FooterIndicatorPolicy.pulseIntensity(1f, true), 0f)
        assertEquals(FooterIndicatorPolicy.pulseIntensity(0.5f, false), FooterIndicatorPolicy.pulseIntensity(0.5f, true), 0f)
        for (breath in listOf(0f,.5f,1f)) {
            assertEquals(FooterIndicatorPolicy.frameLevel(breath,1f,false), FooterIndicatorPolicy.frameLevel(breath,0f,true), .0001f)
            assertTrue(FooterIndicatorPolicy.frameLevel(breath,0f,true) >= FooterIndicatorPolicy.frameLevel(breath,.3f,false))
        }
        assertEquals(.64f, FooterIndicatorPolicy.STATIC_ACTIVE_LEVEL, .0001f)
    }

    @Test fun blueOfflineNeverSharesTheRedServerColor() {
        for (dark in listOf(false, true)) {
            val red = FooterIndicatorPolicy.voiceTint(dark)
            val blue = FooterIndicatorPolicy.voiceTint(dark, offline = true)
            assertTrue(blue != red)
            assertEquals(0xFF, blue ushr 24)
            assertTrue((blue and 0xff) > ((blue shr 16) and 0xff))
        }
    }

    @Test fun cyanProcessingIsDistinctFromBlueRecordingAndRedLegacy() {
        assertEquals(0xFF42B7CE.toInt(), FooterIndicatorPolicy.processingTint(true))
        assertEquals(0xFF08758B.toInt(), FooterIndicatorPolicy.processingTint(false))
        for (dark in listOf(false, true)) {
            val processing = FooterIndicatorPolicy.processingTint(dark)
            assertEquals(0xFF, processing ushr 24)
            assertTrue(processing != FooterIndicatorPolicy.voiceTint(dark, offline = true))
            assertTrue(processing != FooterIndicatorPolicy.voiceTint(dark))
            assertTrue((processing shr 8 and 0xFF) > (processing shr 16 and 0xFF))
        }
    }
}
