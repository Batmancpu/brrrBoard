// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings

import helium314.keyboard.latin.settings.Settings

/** Device-bound private enrollment and legacy branding are not portable settings. */
internal object SettingsDataBoundary {
    fun isNonPortable(key: String): Boolean =
        key.startsWith("brr_vault_") || key == "pref_private_note_circle_enabled" ||
            key == Settings.PREF_SPACE_BAR_TEXT
}

internal enum class SettingsResetScope(val title: String, val description: String) {
    SIZE("Keyboard size", "Height, side padding, bottom padding, bottom row and split geometry."),
    CORRECTION("Autocorrection", "Correction strength, shortcuts and backspace correction behavior."),
    SOUND("Sound & haptics", "Keypress sound, volume and vibration feedback."),
    ALL("Keyboard settings", "The size, autocorrection, writing, appearance and feedback controls listed here.");

    fun contains(key: String): Boolean {
        if (SettingsDataBoundary.isNonPortable(key)) return false
        val size = key in sizeKeys || sizePrefixes.any { prefix ->
            key == prefix || key.startsWith(prefix + "_") &&
                key.removePrefix(prefix).matches(geometrySuffix)
        }
        val correction = key in correctionKeys
        val sound = key in soundKeys
        return when (this) {
            SIZE -> size
            CORRECTION -> correction
            SOUND -> sound
            ALL -> size || correction || sound || key in extraKeys
        }
    }

    companion object {
        private val geometrySuffix = Regex("(?:_(?:true|false)){1,3}")
        private val sizePrefixes = setOf(
            Settings.PREF_KEYBOARD_HEIGHT_SCALE_PREFIX, Settings.PREF_BOTTOM_ROW_SCALE_PREFIX,
            Settings.PREF_BOTTOM_PADDING_SCALE_PREFIX, Settings.PREF_SIDE_PADDING_SCALE_PREFIX,
            Settings.PREF_SPLIT_SPACER_SCALE_PREFIX
        )
        private val sizeKeys = setOf(Settings.PREF_KEYBOARD_CORNER_RADIUS, Settings.PREF_NARROW_KEY_GAPS,
            Settings.PREF_ENABLE_SPLIT_KEYBOARD, Settings.PREF_ENABLE_SPLIT_KEYBOARD_LANDSCAPE,
            Settings.PREF_ENABLE_SPLIT_KEYBOARD_FOLDED, Settings.PREF_ENABLE_SPLIT_KEYBOARD_FOLDED_LANDSCAPE)
        private val correctionKeys = setOf(Settings.PREF_AUTO_CORRECTION, Settings.PREF_MORE_AUTO_CORRECTION,
            Settings.PREF_AUTOCORRECT_SHORTCUTS, Settings.PREF_AUTO_CORRECT_THRESHOLD,
            Settings.PREF_BACKSPACE_REVERTS_AUTOCORRECT, Settings.PREF_SPELLCHECK_SUGGEST)
        private val soundKeys = setOf(Settings.PREF_VIBRATE_ON, Settings.PREF_VIBRATION_DURATION_SETTINGS,
            Settings.PREF_IMPORTANT_HAPTICS_IN_DND, Settings.PREF_SOUND_ON, Settings.PREF_KEYPRESS_SOUND_VOLUME,
            "brr_settings_last_vibration_ms", "brr_settings_last_sound_volume")
        private val extraKeys = setOf(Settings.PREF_AUTO_CAP, Settings.PREF_KEY_USE_DOUBLE_SPACE_PERIOD,
            Settings.PREF_AUTOSPACE_AFTER_PUNCTUATION, Settings.PREF_AUTOSPACE_AFTER_SUGGESTION,
            Settings.PREF_SHIFT_REMOVES_AUTOSPACE, Settings.PREF_THEME_ACTION_TINT,
            Settings.PREF_THEME_KEY_BORDERS, Settings.PREF_NAVBAR_COLOR, Settings.PREF_FONT_SCALE)
    }
}
