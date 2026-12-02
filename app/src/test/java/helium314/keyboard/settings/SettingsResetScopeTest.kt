package helium314.keyboard.settings
import helium314.keyboard.latin.settings.Settings
import org.junit.Assert.*
import org.junit.Test

class SettingsResetScopeTest {
    @Test fun scopesCannotResetPrivateEnrollmentOrResourceConfiguration() {
        for (scope in SettingsResetScope.entries) {
            assertFalse(scope.contains("brr_vault_gesture_enabled_v1"))
            assertFalse(scope.contains("brr_vault_settings_failures_v1"))
            assertFalse(scope.contains("pref_private_note_circle_enabled"))
            assertFalse(scope.contains(Settings.PREF_SPACE_BAR_TEXT))
            assertFalse(scope.contains(Settings.PREF_ENABLE_CLIPBOARD_HISTORY))
            assertFalse(scope.contains(Settings.PREF_KEY_USE_PERSONALIZED_DICTS))
        }
    }
    @Test fun scopedGeometryDoesNotMatchUnrelatedKeys() {
        assertTrue(SettingsResetScope.SIZE.contains(Settings.PREF_KEYBOARD_HEIGHT_SCALE_PREFIX+"_true_false_true"))
        assertFalse(SettingsResetScope.SIZE.contains(Settings.PREF_KEYBOARD_HEIGHT_SCALE_PREFIX+"_unrelated"))
        assertTrue(SettingsResetScope.SOUND.contains(Settings.PREF_VIBRATE_ON))
        assertFalse(SettingsResetScope.SOUND.contains(Settings.PREF_AUTO_CORRECTION))
        assertTrue(SettingsResetScope.CORRECTION.contains(Settings.PREF_AUTO_CORRECTION))
    }
}
