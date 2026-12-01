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
class KeyBorderUpgradeTest {
    private val preferences = ApplicationProvider.getApplicationContext<Context>()
        .getSharedPreferences("key-border-upgrade-test", Context.MODE_PRIVATE)

    @Before fun clearPreferences() { preferences.edit().clear().commit() }
    @After fun clearPreferencesAfterTest() { preferences.edit().clear().commit() }

    @Test fun upgradeRemovesPreviouslyEnabledKeyBorders() {
        preferences.edit().putBoolean(Settings.PREF_THEME_KEY_BORDERS, true).commit()

        disableKeyBordersForExistingInstalls(preferences)

        assertFalse(preferences.getBoolean(Settings.PREF_THEME_KEY_BORDERS, true))
        assertFalse(Defaults.PREF_THEME_KEY_BORDERS)
    }

    @Test fun migrationRunsOnceAndLeavesLaterPreferenceChangesAlone() {
        disableKeyBordersForExistingInstalls(preferences)
        preferences.edit().putBoolean(Settings.PREF_THEME_KEY_BORDERS, true).commit()

        disableKeyBordersForExistingInstalls(preferences)

        assertTrue(preferences.getBoolean(Settings.PREF_THEME_KEY_BORDERS, false))
    }
}
