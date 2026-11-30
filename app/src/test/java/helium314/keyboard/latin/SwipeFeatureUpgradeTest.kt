// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SwipeFeatureUpgradeTest {
    private val preferences = ApplicationProvider.getApplicationContext<Context>()
        .getSharedPreferences("swipe-feature-upgrade-test", Context.MODE_PRIVATE)

    @Before fun clearPreferences() { preferences.edit().clear().commit() }
    @After fun clearPreferencesAfterTest() { preferences.edit().clear().commit() }

    @Test fun upgradeEnablesInputTrailAndFloatingPreviewForExistingInstalls() {
        preferences.edit()
            .putBoolean(Settings.PREF_GESTURE_INPUT, false)
            .putBoolean(Settings.PREF_GESTURE_PREVIEW_TRAIL, false)
            .putBoolean(Settings.PREF_GESTURE_FLOATING_PREVIEW_TEXT, false)
            .commit()

        enableSwipeTypingDefaults(preferences)

        assertTrue(preferences.getBoolean(Settings.PREF_GESTURE_INPUT, false))
        assertTrue(preferences.getBoolean(Settings.PREF_GESTURE_PREVIEW_TRAIL, false))
        assertTrue(preferences.getBoolean(Settings.PREF_GESTURE_FLOATING_PREVIEW_TEXT, false))
        assertTrue(Defaults.PREF_GESTURE_INPUT)
        assertTrue(Defaults.PREF_GESTURE_PREVIEW_TRAIL)
        assertTrue(Defaults.PREF_GESTURE_FLOATING_PREVIEW_TEXT)
    }

    @Test fun migrationDoesNotUndoLaterManualChanges() {
        enableSwipeTypingDefaults(preferences)
        preferences.edit().putBoolean(Settings.PREF_GESTURE_INPUT, false).commit()

        enableSwipeTypingDefaults(preferences)

        assertFalse(preferences.getBoolean(Settings.PREF_GESTURE_INPUT, true))
    }
}
