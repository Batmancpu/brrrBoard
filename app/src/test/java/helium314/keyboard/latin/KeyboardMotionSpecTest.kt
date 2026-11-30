// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardMotionSpecTest {
    @Test fun onlyRealSameSurfaceReplacementsMorph() {
        assertTrue(KeyboardMotionSpec.shouldMorphWords("would", "world", true, true))
        assertFalse(KeyboardMotionSpec.shouldMorphWords("would", "would", true, true))
        assertFalse(KeyboardMotionSpec.shouldMorphWords("", "world", true, true))
        assertFalse(KeyboardMotionSpec.shouldMorphWords("would", "", true, true))
        assertFalse(KeyboardMotionSpec.shouldMorphWords("would", "world", false, true))
        assertFalse(KeyboardMotionSpec.shouldMorphWords("would", "world", true, false))
    }

    @Test fun durationsAreShortAndVoicePulseIsSlower() {
        assertTrue(KeyboardMotionSpec.WORD_CROSSFADE_MS in 100L..150L)
        assertTrue(KeyboardMotionSpec.SUGGESTION_SIDE_STAGGER_MS in 4L..12L)
        assertTrue(KeyboardMotionSpec.SUGGESTION_START_ALPHA in 0.2f..0.4f)
        assertTrue(KeyboardMotionSpec.SEARCH_RESULT_MS in 100L..220L)
        assertTrue(KeyboardMotionSpec.VOICE_PULSE_CYCLE_MS > 1_300L)
    }

    @Test fun decorativeMotionRespectsSystemPowerAndTouchExploration() {
        assertTrue(KeyboardMotionSpec.decorativeAllowed(true,false,false))
        assertFalse(KeyboardMotionSpec.decorativeAllowed(false,false,false))
        assertFalse(KeyboardMotionSpec.decorativeAllowed(true,true,false))
        assertFalse(KeyboardMotionSpec.decorativeAllowed(true,false,true))
    }

    @Test fun springReachesExactEndpointsWithoutOvershoot() {
        assertEquals(0f, KeyboardMotionSpec.springProgress(-1f), 0f)
        assertEquals(1f, KeyboardMotionSpec.springProgress(1f), 0f)
        var previous = 0f
        for (sample in 1..120) {
            val position = KeyboardMotionSpec.springProgress(sample / 120f)
            assertTrue(position >= previous && position <= 1f)
            previous = position
        }
        assertTrue(KeyboardMotionSpec.springProgress(.5f) > .8f)
    }

    @Test fun previousDefaultIsAnExplicitReversiblePreset() {
        assertTrue(KeyboardMotionSpec.isIos27Profile(null))
        assertTrue(KeyboardMotionSpec.isIos27Profile(KeyboardMotionSpec.PROFILE_IOS27))
        assertFalse(KeyboardMotionSpec.isIos27Profile(KeyboardMotionSpec.PROFILE_PREVIOUS_DEFAULT))
    }
}
