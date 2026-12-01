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

    @Test fun restoresDefaultForInstallAffectedByBorderlessUpgrade() {
        preferences.edit()
            .putBoolean(Settings.PREF_THEME_KEY_BORDERS, false)
            .putBoolean("key_borders_disabled_v1", true)
            .commit()

        restoreKeycapsAfterBorderlessUpgrade(preferences)

        assertFalse(preferences.contains(Settings.PREF_THEME_KEY_BORDERS))
        assertTrue(Defaults.PREF_THEME_KEY_BORDERS)
    }

    @Test fun leavesUnaffectedAndLaterChoicesAlone() {
        preferences.edit()
            .putBoolean(Settings.PREF_THEME_KEY_BORDERS, true)
            .putBoolean("key_borders_disabled_v1", true)
            .commit()
        restoreKeycapsAfterBorderlessUpgrade(preferences)
        assertTrue(preferences.getBoolean(Settings.PREF_THEME_KEY_BORDERS, false))

        preferences.edit().putBoolean(Settings.PREF_THEME_KEY_BORDERS, false).commit()
        restoreKeycapsAfterBorderlessUpgrade(preferences)
        assertFalse(preferences.getBoolean(Settings.PREF_THEME_KEY_BORDERS, true))
    }
}
