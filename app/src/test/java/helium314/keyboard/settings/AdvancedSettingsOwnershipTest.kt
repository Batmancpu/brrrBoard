// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings

import helium314.keyboard.latin.settings.Settings as S
import helium314.keyboard.latin.settings.Defaults
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import java.io.File
import org.junit.Test

class AdvancedSettingsOwnershipTest {
    @Test fun granularControlsHaveAdvancedSearchDestinations() {
        WorkspaceSettings.advancedIntelligence.forEach {
            assertEquals(SettingsDestination.AdvancedIntelligence, WorkspaceSettings.destination(it, SettingsDestination.TextCorrection))
        }
        WorkspaceSettings.advancedSwipe.forEach {
            assertEquals(SettingsDestination.AdvancedSwipe, WorkspaceSettings.destination(it, SettingsDestination.GestureTyping))
        }
        WorkspaceSettings.advancedToolbar.forEach {
            assertEquals(SettingsDestination.AdvancedToolbar, WorkspaceSettings.destination(it, SettingsDestination.Toolbar))
        }
        assertEquals(SettingsDestination.Glass, WorkspaceSettings.destination(S.PREF_CONFIDENT_SUGGESTION_MATCH_TINT, SettingsDestination.TextCorrection))
        assertEquals(SettingsDestination.Privacy, WorkspaceSettings.destination(SettingsWithoutKey.CLEAR_LEARNED_TYPING_HISTORY, SettingsDestination.TextCorrection))
        assertEquals(SettingsDestination.Privacy, WorkspaceSettings.destination(S.PREF_KEY_USE_PERSONALIZED_DICTS, SettingsDestination.TextCorrection))
    }

    @Test fun retiredFiveChipModeCannotBeEnabledBySavedPreferences() {
        assertFalse(Defaults.PREF_USE_5_WORD_SUGGESTION_CHIPS)
        assertFalse(S.PREF_USE_5_WORD_SUGGESTION_CHIPS in WorkspaceSettings.advancedIntelligence)
        val relative = "src/main/java/helium314/keyboard/latin/settings/SettingsValues.java"
        val file = generateSequence(File(System.getProperty("user.dir"))) { it.parentFile }
            .flatMap { sequenceOf(File(it, relative), File(it, "app/$relative")) }
            .first { it.isFile }
        val source = file.readText()
        assertTrue(source.contains("mUseFiveWordSuggestionChips = false;"))
        assertFalse(source.contains("prefs.getBoolean(Settings.PREF_USE_5_WORD_SUGGESTION_CHIPS"))
    }

    @Test fun intelligenceDefaultsAreEnabled() {
        assertTrue(Defaults.PREF_INLINE_EMOJI_SEARCH)
        assertTrue(Defaults.PREF_SUGGEST_EMOJIS)
        assertTrue(Defaults.PREF_BIGRAM_PREDICTIONS)
        assertTrue(Defaults.PREF_OFFLINE_CONTEXT)
        assertTrue(Defaults.PREF_SHOW_DRAFT_FIX)
        assertTrue(S.PREF_SHOW_DRAFT_FIX in WorkspaceSettings.advancedIntelligence)
        assertTrue(Defaults.PREF_LEARN_SWIPE_CORRECTIONS)
    }
}
