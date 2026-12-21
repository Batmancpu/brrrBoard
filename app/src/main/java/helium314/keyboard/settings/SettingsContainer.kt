// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import helium314.keyboard.latin.R
import helium314.keyboard.latin.utils.JniUtils
import java.text.Normalizer
import helium314.keyboard.settings.screens.createAboutSettings
import helium314.keyboard.settings.screens.createAdvancedSettings
import helium314.keyboard.settings.screens.createAppearanceSettings
import helium314.keyboard.settings.screens.createCloudSettings
import helium314.keyboard.settings.screens.createCorrectionSettings
import helium314.keyboard.settings.screens.createGestureTypingSettings
import helium314.keyboard.settings.screens.createLayoutSettings
import helium314.keyboard.settings.screens.createPreferencesSettings
import helium314.keyboard.settings.screens.createToolbarSettings
import helium314.keyboard.settings.preferences.Preference

class SettingsContainer(context: Context) {
    private val permissionContext = context.applicationContext
    private val sections = listOf(
        SettingsDestination.About to createAboutSettings(context),
        SettingsDestination.NecessaryPermissions to listOf(
            Setting(context, SettingsWithoutKey.NECESSARY_PERMISSIONS, R.string.brr_necessary_permissions_title,
                R.string.brr_necessary_permissions_summary) { MicrophonePermissionControl() }
        ),
        SettingsDestination.Appearance to createAppearanceSettings(context),
        SettingsDestination.TextCorrection to createCorrectionSettings(context),
        SettingsDestination.Keys to createPreferencesSettings(context),
        SettingsDestination.Toolbar to createToolbarSettings(context),
        SettingsDestination.Layouts to createLayoutSettings(context),
        SettingsDestination.Advanced to createAdvancedSettings(context),
        SettingsDestination.Advanced to createCloudSettings(context),
        SettingsDestination.GestureTyping to if (JniUtils.sHaveGestureLib ||
            helium314.keyboard.latin.brain.SwipeGeometryRescue.isStandaloneDecoderAvailable())
            createGestureTypingSettings(context) else emptyList(),
        SettingsDestination.AdvancedVoice to listOf(
            Setting(context, "advanced_voice_page", R.string.brr_advanced_voice_title, R.string.brr_advanced_voice_summary) {
                Preference(it.title, onClick = { SettingsDestination.navigateTo(SettingsDestination.AdvancedVoice) }, description = it.description)
            }
        ),
        SettingsDestination.Voice to listOf(
            Setting(context, SettingsWithoutKey.VOICE_PAGE, R.string.brr_voice_page_title, R.string.brr_voice_page_summary) {
                Preference(it.title, onClick = { SettingsDestination.navigateTo(SettingsDestination.Voice) }, description = it.description)
            }
        ),
        SettingsDestination.SmartSnippets to listOf(
            Setting(context, "smart_snippets_page", R.string.smart_snippets_title, R.string.smart_snippets_description) {
                Preference(it.title, onClick = { SettingsDestination.navigateTo(SettingsDestination.SmartSnippets) }, description = it.description)
            }
        ),
        SettingsDestination.Reset to listOf(
            Setting(context, "reset_settings_page", R.string.brr_workspace_reset_title) {
                Preference(it.title, onClick = { SettingsDestination.navigateTo(SettingsDestination.Reset) })
            }
        ),
        SettingsDestination.BrainDashboard to listOf(
            Setting(context, SettingsWithoutKey.BRAIN_PAGE, R.string.brr_brain_page_title, R.string.brr_brain_page_summary) {
                Preference(it.title, onClick = { SettingsDestination.navigateTo(SettingsDestination.BrainDashboard) }, description = it.description)
            }
        ),
        SettingsDestination.Dictionaries to listOf(
            Setting(context, "language_resources_page", R.string.brr_language_resources) {
                Preference(it.title, onClick = { SettingsDestination.navigateTo(SettingsDestination.Dictionaries) })
            }
        ),
        SettingsDestination.Languages to listOf(
            Setting(context, SettingsWithoutKey.LANGUAGE_PAGE, R.string.language_and_layouts_title) {
                Preference(it.title, onClick = { SettingsDestination.navigateTo(SettingsDestination.Languages) })
            }
        ),
        SettingsDestination.Layouts to listOf(
            Setting(context, SettingsWithoutKey.SECONDARY_LAYOUTS_PAGE, R.string.settings_screen_secondary_layouts) {
                Preference(it.title, onClick = { SettingsDestination.navigateTo(SettingsDestination.Layouts) })
            }
        ),
    )
    private val list = sections.flatMap { it.second }
    // Legacy cloud definitions stay compatible but are not public settings in the offline app.
    private val hiddenSearchKeys = createCloudSettings(context).map { it.key }.toSet() + setOf(
        SettingsWithoutKey.HIDDEN_FEATURES,
        helium314.keyboard.latin.settings.Settings.PREF_SPACE_BAR_TEXT,
        helium314.keyboard.latin.settings.Settings.PREF_MOTION_PROFILE,
    )
    private val routes = sections.flatMap { (route, settings) -> settings.map { it.key to route } }.toMap()
    private val map: Map<String, Setting> = HashMap<String, Setting>(list.size).apply {
        list.forEach {
            if (put(it.key, it) != null)
                throw IllegalArgumentException("key $it added twice")
        }
    }

    operator fun get(key: Any): Setting? = map[key]

    /** Context-aware destinations reuse the original preference objects without duplicating them. */
    fun routeFor(key: String): String = WorkspaceSettings.destination(key, originalRouteFor(key))

    private fun originalRouteFor(key: String): String = when (key) {
        SettingsWithoutKey.VERSION_HISTORY -> SettingsDestination.VersionHistory
        SettingsWithoutKey.BACKUP_RESTORE -> SettingsDestination.Backup
        helium314.keyboard.latin.settings.Settings.PREF_ALWAYS_INCOGNITO_MODE,
        helium314.keyboard.latin.settings.Settings.PREF_SECURE_APPS,
        helium314.keyboard.latin.settings.Settings.PREF_USE_CONTACTS,
        helium314.keyboard.latin.settings.Settings.PREF_USE_APPS -> SettingsDestination.Privacy
        helium314.keyboard.latin.settings.Settings.PREF_VIBRATE_ON,
        helium314.keyboard.latin.settings.Settings.PREF_VIBRATION_DURATION_SETTINGS,
        helium314.keyboard.latin.settings.Settings.PREF_IMPORTANT_HAPTICS_IN_DND,
        helium314.keyboard.latin.settings.Settings.PREF_SOUND_ON,
        helium314.keyboard.latin.settings.Settings.PREF_KEYPRESS_SOUND_VOLUME -> SettingsDestination.Sound
        helium314.keyboard.latin.settings.Settings.PREF_ENABLE_CLIPBOARD_HISTORY,
        helium314.keyboard.latin.settings.Settings.PREF_SHOW_SCREENSHOTS_IN_CLIPBOARD,
        helium314.keyboard.latin.settings.Settings.PREF_CHANGE_SCREENSHOTS_FOLDER,
        helium314.keyboard.latin.settings.Settings.PREF_CLIPBOARD_HISTORY_RETENTION_TIME,
        helium314.keyboard.latin.settings.Settings.PREF_CLIPBOARD_HISTORY_PINNED_FIRST,
        helium314.keyboard.latin.settings.Settings.PREF_SUGGEST_CLIPBOARD_CONTENT -> SettingsDestination.Clipboard
        helium314.keyboard.latin.settings.Settings.PREF_KEY_LONGPRESS_TIMEOUT,
        helium314.keyboard.latin.settings.Settings.PREF_ADAPTIVE_LONGPRESS,
        helium314.keyboard.latin.settings.Settings.PREF_SPACE_HORIZONTAL_SWIPE,
        helium314.keyboard.latin.settings.Settings.PREF_SPACE_VERTICAL_SWIPE,
        helium314.keyboard.latin.settings.Settings.PREF_LANGUAGE_SWIPE_DISTANCE,
        helium314.keyboard.latin.settings.Settings.PREF_TOUCHPAD_SENSITIVITY,
        helium314.keyboard.latin.settings.Settings.PREF_TOUCHPAD_EDGE_SCROLL,
        helium314.keyboard.latin.settings.Settings.PREF_DELETE_SWIPE,
        helium314.keyboard.latin.settings.Settings.PREF_SPACE_TO_CHANGE_LANG -> SettingsDestination.Keys
        else -> routes[key] ?: SettingsDestination.Settings
    }

    fun breadcrumbFor(key: String): String = when (routeFor(key)) {
        SettingsDestination.NecessaryPermissions -> "Necessary permissions"
        SettingsDestination.ProjectInfo -> "Manage brrBoard · About · Project information"
        SettingsDestination.AdvancedIntelligence -> "Manage brrBoard · Advanced · Intelligence"
        SettingsDestination.AdvancedSwipe -> "Manage brrBoard · Advanced · Swipe typing"
        SettingsDestination.AdvancedToolbar -> "Manage brrBoard · Advanced · Toolbar behaviour"
        SettingsDestination.AdvancedCorrection -> "Manage brrBoard · Advanced · Precise correction"
        SettingsDestination.AdvancedGestures -> "Manage brrBoard · Advanced · Gesture sensitivity"
        SettingsDestination.Dictionaries -> "Manage brrBoard · Advanced · Language resources"
        SettingsDestination.GlassEditor -> "Keyboard · Glass Studio"
        SettingsDestination.Glass -> "Keyboard · Appearance & accent"
        SettingsDestination.Size -> "Keyboard · Size & positioning"
        SettingsDestination.Lettering -> "Manage brrBoard · Advanced · Lettering & fonts"
        SettingsDestination.KeySymbols -> "Manage brrBoard · Advanced · Keys & symbols"
        SettingsDestination.Layouts, SettingsDestination.Languages -> "Manage brrBoard · Advanced · Languages & layouts"
        SettingsDestination.Correction -> "Typing & intelligence · Autocorrection"
        SettingsDestination.Suggestions -> "Typing & intelligence · Predictions & suggestions"
        SettingsDestination.Writing -> "Typing & intelligence · Writing conventions"
        SettingsDestination.GestureTyping -> "Typing & intelligence · Swipe typing"
        SettingsDestination.AdvancedVoice -> "Manage brrBoard · Advanced"
        SettingsDestination.PersonalDictionaries -> "Manage brrBoard · Advanced · Personal dictionary"
        SettingsDestination.BrainDashboard -> "Manage brrBoard · Advanced · BR Brain"
        SettingsDestination.GestureAssignments -> "Manage brrBoard · Advanced · Interactions · Gesture assignments"
        SettingsDestination.Motion -> "Manage brrBoard · Advanced · Interactions · Motion"
        SettingsDestination.Sound -> "Manage brrBoard · Advanced · Interactions · Sound & haptics"
        SettingsDestination.Voice -> "Manage brrBoard · Advanced · Voice maintenance"
        SettingsDestination.Toolbar -> "Tools · Toolbar"
        SettingsDestination.Clipboard, SettingsDestination.SmartSnippets -> "Tools · Clipboard"
        SettingsDestination.Emoji -> "Tools · Emoji"
        SettingsDestination.Custom -> "Manage brrBoard · Advanced · Custom additions"
        SettingsDestination.TextTools -> "Tools · Text tools"
        SettingsDestination.Privacy -> "Privacy & app profiles"
        SettingsDestination.Backup -> "Manage brrBoard · Backup & restore"
        SettingsDestination.Reset -> "Manage brrBoard · Reset settings"
        SettingsDestination.Diagnostics -> "Manage brrBoard · Report an issue"
        SettingsDestination.About -> "Manage brrBoard · About"
        SettingsDestination.VersionHistory -> "Manage brrBoard · Version history"
        else -> "Manage brrBoard · Compatibility"
    }

    private data class IndexedSetting(
        val setting: Setting, val title: String, val description: String,
        val category: String, val route: String, val titleParts: List<String>,
        val candidateTokens: List<String>, val aliases: Set<String>,
    )

    // Immutable, localized once per SettingsActivity. Lazy initialization happens on the
    // search worker; no per-query re-normalization or repeated route resolution.
    private val searchIndex by lazy {
        list.filterNot { it.key in hiddenSearchKeys }.map { setting ->
            val title = normalize(setting.title)
            val description = normalize(setting.description.orEmpty())
            val category = normalize(breadcrumbFor(setting.key))
            IndexedSetting(setting, title, description, category, routeFor(setting.key),
                title.split(' ', '-', '&'), tokens("$title $description $category"),
                SETTING_SYNONYMS[setting.key].orEmpty())
        }
    }

    // Offline, deterministic ranking. Matching aliases are scoped to known settings only.
    fun filter(searchTerm: String): List<Setting> {
        val term = normalize(searchTerm)
        if (term.isBlank()) return emptyList()
        val queryTokens = tokens(term).filterNot { it in STOP_WORDS }
        val matchedIntents = CONTEXT_INTENTS.filter { intent ->
            intent.terms.all { wanted -> queryTokens.any { tokenMatches(it, wanted) } }
        }
        return searchIndex.mapNotNull { entry ->
            val setting = entry.setting
            if (setting.key == SettingsWithoutKey.NECESSARY_PERMISSIONS &&
                NecessaryPermissionAccess.microphoneGranted(permissionContext)) return@mapNotNull null
            val title = entry.title
            val description = entry.description
            val category = entry.category
            val settingRoute = entry.route
            val contextualMatch = matchedIntents.any { intent ->
                settingRoute == intent.route && (intent.settingKey == null || setting.key == intent.settingKey)
            }
            val aliasMatches = SEARCH_ALIASES.any { (alias, route) ->
                term.contains(alias) && settingRoute == route
            }
            val aliases = entry.aliases
            val candidateTokens = entry.candidateTokens
            val matched = queryTokens.count { query ->
                candidateTokens.any { tokenMatches(it, query) } || aliases.any { tokenMatches(it, query) }
            }
            val coverage = if (queryTokens.isEmpty()) 0f else matched.toFloat() / queryTokens.size
            val rank = settingsSearchRank(term, title, entry.titleParts, description, category,
                aliasMatches || contextualMatch, coverage, queryTokens.size) ?: return@mapNotNull null
            val preferred = helium314.keyboard.latin.BuildConfig.COMPATIBILITY_EDITION && when (setting.key) {
                helium314.keyboard.latin.settings.Settings.PREF_COMPAT_COMMA_PERIOD -> term in setOf("comma", "period", "full stop", "punctuation", "comma key")
                SettingsWithoutKey.CUSTOM_EMOJI_FONT -> term in setOf("custom", "emoji font", "custom emoji", "import emoji")
                SettingsWithoutKey.LOAD_GESTURE_LIB -> term in setOf("custom", "swipe library", "swipe typing library", "gesture library", "import swipe")
                "compat_battery_settings" -> term in setOf("battery", "battery optimization", "power saver")
                SettingsWithoutKey.COPY_DIAGNOSTIC_REPORT -> term in setOf("log", "logs", "crash", "diagnostic report", "diagnostics")
                else -> false
            }
            (if (preferred) -100 else if (rank == 0) 0 else if (contextualMatch || term in aliases) 1 else rank + 1) to setting
        }.sortedWith(compareBy<Pair<Int, Setting>> { it.first }.thenBy { it.second.title })
            .take(40).map { it.second }
    }

    private data class ContextIntent(val terms: Set<String>, val route: String, val settingKey: String? = null)

    companion object {
        private val STOP_WORDS = setOf(
            "a", "an", "and", "can", "do", "does", "for", "how", "i", "in", "is", "it",
            "me", "my", "of", "on", "or", "please", "the", "this", "to", "want", "what", "with",
        )
        private val SEARCH_ALIASES = mapOf(
            "glass" to SettingsDestination.Glass,
            "blur" to SettingsDestination.Glass,
            "frosted" to SettingsDestination.Glass,
            "haptic" to SettingsDestination.Sound,
            "vibrate" to SettingsDestination.Sound,
            "vibration" to SettingsDestination.Sound,
            "autocorrect" to SettingsDestination.Correction,
            "dnd" to SettingsDestination.Sound,
            "important haptic" to SettingsDestination.Sound,
            "mic" to SettingsDestination.Voice,
            "microphone" to SettingsDestination.NecessaryPermissions,
            "dictation" to SettingsDestination.Voice,
            "voice model" to SettingsDestination.Voice,
            "ultra" to SettingsDestination.Voice,
            "brrclean" to SettingsDestination.AdvancedVoice,
            "private" to SettingsDestination.Privacy,
            "incognito" to SettingsDestination.Privacy,
            "swipe" to SettingsDestination.GestureTyping,
            "height" to SettingsDestination.Size,
            "clipboard" to SettingsDestination.Clipboard,
            "reset settings" to SettingsDestination.Reset,
            "backup" to SettingsDestination.Backup,
        )
        private val CONTEXT_INTENTS = listOf(
            ContextIntent(setOf("keyboard", "big"), SettingsDestination.Size, helium314.keyboard.latin.settings.Settings.PREF_KEYBOARD_HEIGHT_SCALE_PREFIX),
            ContextIntent(setOf("keyboard", "small"), SettingsDestination.Size, helium314.keyboard.latin.settings.Settings.PREF_KEYBOARD_HEIGHT_SCALE_PREFIX),
            ContextIntent(setOf("smart", "emoji"), SettingsDestination.BrainDashboard),
            ContextIntent(setOf("emoji", "suggestion"), SettingsDestination.BrainDashboard),
            ContextIntent(setOf("next", "word"), SettingsDestination.BrainDashboard),
            ContextIntent(setOf("learn", "word"), SettingsDestination.BrainDashboard),
            ContextIntent(setOf("voice", "clean"), SettingsDestination.AdvancedVoice),
            ContextIntent(setOf("voice", "noise"), SettingsDestination.AdvancedVoice),
            ContextIntent(setOf("typing", "private"), SettingsDestination.Privacy),
            ContextIntent(setOf("settings", "reset"), SettingsDestination.Reset),
        )
        private val SETTING_SYNONYMS = mapOf(
            "language_resources_page" to setOf("dictionary", "dictionaries", "language resources", "import dictionary"),
            helium314.keyboard.latin.settings.Settings.PREF_KEYBOARD_HEIGHT_SCALE_PREFIX to setOf("height", "size", "big", "small", "tall", "short"),
            helium314.keyboard.latin.settings.Settings.PREF_VIBRATE_ON to setOf("vibration", "vibrate", "haptics"),
            "advanced_voice_page" to setOf("adaptive speech batching", "double tap mic", "voice cleaning", "brrclean", "hold mic to talk", "send after hold to talk", "developer", "advanced"),
            "smart_snippets_page" to setOf("smart", "snippets", "snippet", "clipboard", "paste", "suggestion", "suggestions", "app", "schedule", "template", "daily"),
            helium314.keyboard.latin.settings.Settings.PREF_COMPAT_COMMA_PERIOD to setOf("comma", "period", "fullstop", "punctuation", "spacebar"),
            SettingsWithoutKey.CUSTOM_EMOJI_FONT to setOf("custom", "emoji", "font", "import", "apple"),
            SettingsWithoutKey.LOAD_GESTURE_LIB to setOf("custom", "swipe", "gesture", "library", "import", "glide"),
            "compat_battery_settings" to setOf("battery", "optimization", "power", "saver", "blur"),
            SettingsWithoutKey.CLIPBOARD_ISSUE_DIAGNOSTICS to setOf("clipboard", "screenshot", "image", "picture", "copy", "paste", "long prompt", "missing clipboard", "smart paste", "smart snippet", "encrypted clipboard"),
            SettingsWithoutKey.COPY_DIAGNOSTIC_REPORT to setOf("log", "logs", "crash", "diagnostics", "report", "error"),
            SettingsWithoutKey.BRAIN_PAGE to
                setOf("prediction", "predictive", "emoji", "learning", "correction", "suggestion",
                    "suggestions", "nextword", "smart", "contextual"),
            SettingsWithoutKey.VOICE_PAGE to
                setOf("microphone", "speech", "transcription", "noise", "cleaning", "parakeet"),
            SettingsWithoutKey.BACKUP_RESTORE to setOf("restore", "backup"),
            "reset_settings_page" to setOf("reset", "defaults"),
        )

        private val MARKS = Regex("\\p{M}+")
        private val TOKEN_PATTERN = Regex("[\\p{L}\\p{N}]+")
        private fun normalize(value: String): String = Normalizer.normalize(
            value.lowercase(), Normalizer.Form.NFD,
        ).replace(MARKS, "").trim()

        private fun tokens(value: String): List<String> =
            TOKEN_PATTERN.findAll(value).map { it.value }.toList()

        private fun tokenMatches(candidate: String, query: String): Boolean =
            candidate == query || candidate.startsWith(query) || query.startsWith(candidate)
    }
}

/** Original search precedence, extracted so the indexed path can be regression-tested. */
internal fun settingsSearchRank(term: String, title: String, titleParts: List<String>,
    description: String, category: String, aliasOrContextMatch: Boolean,
    coverage: Float, queryTokenCount: Int): Int? = when {
    title == term -> 0
    title.startsWith(term) -> 1
    titleParts.any { it.startsWith(term) } -> 2
    description.contains(term) -> 3
    category.contains(term) -> 4
    aliasOrContextMatch -> 5
    coverage >= .66f -> 6
    coverage >= .5f && queryTokenCount >= 2 -> 7
    else -> null
}

@Immutable
class Setting(
    context: Context,
    val key: String,
    @StringRes titleId: Int,
    @StringRes descriptionId: Int? = null,
    private val content: @Composable (Setting) -> Unit
) {
    val title = context.getString(titleId)
    val description = descriptionId?.let { context.getString(it) }

    @Composable
    fun Preference() {
        content(this)
    }
}

object SettingsWithoutKey {
    const val NECESSARY_PERMISSIONS = "necessary_permissions_page"
    const val EDIT_PERSONAL_DICTIONARY = "edit_personal_dictionary"
    const val CLEAR_LEARNED_TYPING_HISTORY = "clear_learned_typing_history"
    const val APP = "app"
    const val PROJECT_INFO = "project_information_page"
    const val RELEASES = "project_releases"
    const val SETUP_WIZARD = "setup_wizard_help"
    const val VOICE_PAGE = "offline_voice_settings_page"
    const val BRAIN_PAGE = "brain_dashboard_settings_page"
    const val LANGUAGE_PAGE = "language_settings_page"
    const val SECONDARY_LAYOUTS_PAGE = "secondary_layouts_settings_page"
    const val VERSION = "version"
    const val VERSION_HISTORY = "version_history_page"
    const val PRIVACY_POLICY = "privacy_policy"
    const val LICENSE = "license"
    const val HIDDEN_FEATURES = "hidden_features"
    const val GITHUB = "github"
    const val GITHUB_WIKI = "github_wiki"
    const val MANGOLOADS = "mangoloads"
    const val STAR_REPOSITORY = "star_repository"
    const val REPORT_ISSUE = "report_issue"
    const val INLINE_VOICE = "inline_voice"
    const val VOICE_SERVICE = "voice_service"
    const val CLIPBOARD_ISSUE_DIAGNOSTICS = "clipboard_issue_diagnostics"
    const val COPY_DIAGNOSTIC_REPORT = "copy_diagnostic_report"
    const val SAVE_LOG = "save_log"
    const val BACKUP_RESTORE = "backup_restore"
    const val DEBUG_SETTINGS = "screen_debug"
    const val LOAD_GESTURE_LIB = "load_gesture_library"
    const val BACKGROUND_IMAGE = "background_image"
    const val BACKGROUND_IMAGE_LANDSCAPE = "background_image_landscape"
    const val CUSTOM_FONT = "custom_font"
    const val CUSTOM_EMOJI_FONT = "custom_emoji_font"
    const val CUSTOM_EMOJI_SEARCH_SHORTCUTS = "custom_emoji_search_shortcuts"
}
