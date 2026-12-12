// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import androidx.compose.runtime.Composable
import helium314.keyboard.settings.SearchSettingsScreen
import helium314.keyboard.settings.SettingsDestination as D

private data class WorkspaceEntry(val icon: String, val title: String, val summary: String, val route: String)

@Composable
private fun Workspace(title: String, onClickBack: () -> Unit, navigate: (String) -> Unit, vararg entries: WorkspaceEntry) {
    SearchSettingsScreen(onClickBack, title, emptyList()) {
        Md3ePreferenceGroup("") {
            entries.forEachIndexed { index, entry ->
                Md3ePreference(entry.icon, entry.title, entry.summary, { navigate(entry.route) },
                    isFirst = index == 0, isLast = index == entries.lastIndex,
                    premiumMetal = entry.route == D.About)
            }
        }
    }
}

@Composable
internal fun KeyboardSettingsHub(onClickBack: () -> Unit, navigate: (String) -> Unit) = Workspace(
    "Keyboard", onClickBack, navigate,
    WorkspaceEntry("palette", "Glass Studio", "Surface, keycaps and accent", D.GlassEditor),
    WorkspaceEntry("palette", "Appearance & accent", "Theme options and background images", D.Glass),
    WorkspaceEntry("straighten", "Size & positioning", "Height, padding, split and bottom row", D.Size),
)

@Composable
internal fun TypingSettingsHub(onClickBack: () -> Unit, navigate: (String) -> Unit) = Workspace(
    "Typing & intelligence", onClickBack, navigate,
    WorkspaceEntry("spellcheck", "Autocorrection", "Correction strength and writing assistance", D.Correction),
    WorkspaceEntry("auto_awesome", "Predictions & suggestions", "Suggestion visibility and behaviour", D.Suggestions),
    WorkspaceEntry("text_fields", "Writing conventions", "Capitalization and automatic spacing", D.Writing),
    WorkspaceEntry("gesture", "Swipe typing", "Gesture input and decoder", D.GestureTyping),
)

@Composable
internal fun InteractionsSettingsHub(onClickBack: () -> Unit, navigate: (String) -> Unit) = Workspace(
    "Interactions", onClickBack, navigate,
    WorkspaceEntry("gesture", "Gesture assignments", "Spacebar, delete and editing gestures", D.GestureAssignments),
    WorkspaceEntry("graphic_eq", "Sound & haptics", "Keypress feedback and system defaults", D.Sound),
)

@Composable
internal fun ToolsSettingsHub(onClickBack: () -> Unit, navigate: (String) -> Unit) = Workspace(
    "Tools", onClickBack, navigate,
    WorkspaceEntry("dashboard", "Toolbar", "Order, pinned tools and visibility", D.Toolbar),
    WorkspaceEntry("content_paste", "Clipboard", "History, screenshots and retention", D.Clipboard),
    WorkspaceEntry("emoji_emotions", "Emoji", "Fonts, skin tones and search", D.Emoji),
    WorkspaceEntry("edit", "Text tools", "Templates, literal replacements and context tools", D.TextTools),
)

@Composable
internal fun AdvancedSettingsHub(onClickBack: () -> Unit, navigate: (String) -> Unit) = Workspace(
    "Manage brrBoard", onClickBack, navigate,
    WorkspaceEntry("update", "Updates & version history", "Published app versions", D.VersionHistory),
    WorkspaceEntry("backup", "Backup & restore", "Export and import settings", D.Backup),
    WorkspaceEntry("bug_report", "Troubleshooting", "Privacy-safe diagnostic reports", D.Diagnostics),
    WorkspaceEntry("restart_alt", "Reset settings", "Review destructive actions", D.Reset),
    WorkspaceEntry("settings", "Advanced", "Specialized configuration and resources", D.AdvancedMenu),
    WorkspaceEntry("info", "About & licences", "Product information and legal notices", D.About),
)

@Composable
internal fun SpecializedSettingsHub(onClickBack: () -> Unit, navigate: (String) -> Unit) =
    SearchSettingsScreen(onClickBack, "Advanced", emptyList()) {
        val groups = listOf(
            "Layout & symbols" to listOf(
                WorkspaceEntry("keyboard", "Keys & symbols", "Number row, hints, popups and keys", D.KeySymbols),
                WorkspaceEntry("language", "Languages & layouts", "Enabled languages and input layouts", D.Languages),
                WorkspaceEntry("view_quilt", "Layout variants", "Alternate layouts", D.Layouts)),
            "Typography & appearance" to listOf(
                WorkspaceEntry("text_fields", "Lettering & fonts", "Keyboard typography", D.Lettering)),
            "Typing & gesture behaviour" to listOf(
                WorkspaceEntry("auto_awesome", "Intelligence", "Prediction, emoji and language behaviour", D.AdvancedIntelligence),
                WorkspaceEntry("gesture", "Swipe typing", "Trails, previews, phrase gestures and learning", D.AdvancedSwipe),
                WorkspaceEntry("psychology", "BR Brain", "Local intelligence and adaptive touch", D.BrainDashboard),
                WorkspaceEntry("dictionary", "Personal dictionary", "Manage your words", D.PersonalDictionaries),
                WorkspaceEntry("spellcheck", "Precise correction", "Detailed correction thresholds", D.AdvancedCorrection),
                WorkspaceEntry("gesture", "Gesture sensitivity", "Timing and touch sensitivity", D.AdvancedGestures),
                WorkspaceEntry("gesture", "Interactions", "Gestures, sound and haptics", D.InteractionsHub),
                WorkspaceEntry("dashboard", "Toolbar behaviour", "Swipe dismissal, direction and persistent button", D.AdvancedToolbar)),
            "Language resources" to listOf(
                WorkspaceEntry("dictionary", "Installed dictionaries", "Manage language resources", D.Dictionaries)),
            "Voice maintenance" to listOf(
                WorkspaceEntry("mic", "Voice maintenance", "Installed models, repair and voice test", D.Voice),
                WorkspaceEntry("graphic_eq", "Voice behaviour", "Cleaning, batching and microphone gestures", D.AdvancedVoice)),
            "Compatibility" to (listOf(
                WorkspaceEntry("settings", "Compatibility", "Device-specific options and technical controls", D.Compatibility)) +
                if (helium314.keyboard.latin.BuildConfig.COMPATIBILITY_EDITION)
                    listOf(WorkspaceEntry("settings", "Custom additions", "Emoji font and swipe typing library", D.Custom))
                else emptyList())
        )
        groups.forEach { (title, entries) ->
            Md3ePreferenceGroup(title) {
                entries.forEachIndexed { index, entry ->
                    Md3ePreference(entry.icon, entry.title, entry.summary, { navigate(entry.route) },
                        isFirst = index == 0, isLast = index == entries.lastIndex)
                }
            }
        }
    }
