// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard.internal

import helium314.keyboard.latin.R
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class GestureStartThresholdResourceTest {
    @Test fun recentTypingCanStartAShortNormalGlide() {
        val resources = RuntimeEnvironment.getApplication().resources
        assertEquals(250, resources.getInteger(R.integer.config_gesture_dynamic_threshold_decay_duration))
        assertEquals(100, resources.getInteger(R.integer.config_gesture_dynamic_time_threshold_from))
        assertEquals(1.5f,
            resources.getFraction(R.fraction.config_gesture_dynamic_distance_threshold_from, 1, 1),
            0.001f)
        assertEquals(0.35f,
            resources.getFraction(R.fraction.config_gesture_dynamic_distance_threshold_to, 1, 1),
            0.001f)
    }
}
