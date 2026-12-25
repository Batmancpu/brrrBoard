// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.ClipData
import android.content.ClipboardManager
import helium314.keyboard.latin.utils.SafeCrashReport
import android.content.Intent
import android.provider.Settings as AndroidSettings
import android.text.method.LinkMovementMethod
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Surface
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.core.net.toUri
import helium314.keyboard.latin.BuildConfig
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.Links
import helium314.keyboard.latin.settings.DebugSettings
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.SpannableStringUtils
import helium314.keyboard.latin.utils.getActivity
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.SettingsContainer
import helium314.keyboard.settings.SettingsWithoutKey
import helium314.keyboard.settings.Setting
import helium314.keyboard.settings.preferences.Preference
import helium314.keyboard.settings.SearchSettingsScreen
import helium314.keyboard.settings.SettingsActivity
import helium314.keyboard.latin.utils.Theme
import helium314.keyboard.latin.utils.previewDark
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import androidx.core.content.edit
import java.util.Locale

@Composable
fun AboutScreen(
    onClickBack: () -> Unit,
    section: String = "legacy",
) {
    val items = listOf(
        SettingsWithoutKey.APP,
        SettingsWithoutKey.PROJECT_INFO,
        SettingsWithoutKey.RELEASES,
        SettingsWithoutKey.VERSION,
        SettingsWithoutKey.VERSION_HISTORY,
        helium314.keyboard.latin.settings.Settings.PREF_LEGACY_KEY_SHAPE,
        SettingsWithoutKey.SETUP_WIZARD,
        SettingsWithoutKey.MANGOLOADS,
        SettingsWithoutKey.GITHUB,
        SettingsWithoutKey.STAR_REPOSITORY,
        SettingsWithoutKey.REPORT_ISSUE,
        SettingsWithoutKey.PRIVACY_POLICY,
        SettingsWithoutKey.LICENSE,
        SettingsWithoutKey.INLINE_VOICE,
        SettingsWithoutKey.VOICE_SERVICE,
        SettingsWithoutKey.COPY_DIAGNOSTIC_REPORT,
        SettingsWithoutKey.CLIPBOARD_ISSUE_DIAGNOSTICS,
        SettingsWithoutKey.SAVE_LOG,
    )
    SearchSettingsScreen(
        onClickBack = onClickBack,
        title = when(section) { "diagnostics" -> "Troubleshooting"; "project" -> "Project information"; else -> stringResource(R.string.settings_screen_about) },
        settings = when (section) {
            "diagnostics" -> items.filter { it in helium314.keyboard.settings.WorkspaceSettings.diagnosticKeys }
            "project" -> items.filter { it in projectKeys }
            "about" -> items.filterNot { it in projectKeys || (it in helium314.keyboard.settings.WorkspaceSettings.diagnosticKeys && it != SettingsWithoutKey.REPORT_ISSUE) || it == SettingsWithoutKey.INLINE_VOICE || it == SettingsWithoutKey.VOICE_SERVICE || it == SettingsWithoutKey.VERSION_HISTORY }
            else -> items
        },
        header = { if (section != "project") PremiumBrandCard() }
    )
}

private val projectKeys = setOf(SettingsWithoutKey.MANGOLOADS, SettingsWithoutKey.GITHUB,
    SettingsWithoutKey.PRIVACY_POLICY, SettingsWithoutKey.LICENSE, SettingsWithoutKey.RELEASES)

fun createAboutSettings(context: Context) = listOf(
    Setting(context, SettingsWithoutKey.PROJECT_INFO, R.string.brr_project_info) {
        Preference(name = it.title, onClick = { helium314.keyboard.settings.SettingsDestination.navigateTo(helium314.keyboard.settings.SettingsDestination.ProjectInfo) })
    },
    Setting(context, SettingsWithoutKey.RELEASES, R.string.brr_project_releases) {
        val ctx = LocalContext.current
        Preference(name = it.title, onClick = { ctx.startActivity(Intent(Intent.ACTION_VIEW, "https://github.com/Batmancpu/brrrBoard/releases".toUri())) })
    },
    Setting(context, SettingsWithoutKey.SETUP_WIZARD,
        R.string.settings_screen_setup_wizard, R.string.settings_screen_setup_wizard_summary) {
        Preference(
            name = it.title,
            description = it.description,
            onClick = { helium314.keyboard.settings.SettingsDestination.navigateTo(helium314.keyboard.settings.SettingsDestination.WelcomeWizard) }
        )
    },
    Setting(context, SettingsWithoutKey.APP, R.string.english_ime_name, R.string.app_slogan) {
        val ctx = LocalContext.current
        Preference(name = it.title, description = it.description,
            onClick = { ctx.startActivity(Intent(Intent.ACTION_VIEW, "https://batmancpu.github.io/mangoloads/apps/brrrboard/".toUri())) },
            icon = R.mipmap.ic_launcher_round)
    },
    Setting(context, SettingsWithoutKey.VERSION, R.string.version) {
        var count by rememberSaveable { mutableIntStateOf(0) }
        val ctx = LocalContext.current
        val prefs = ctx.prefs()
        Preference(
            name = it.title,
            description = stringResource(R.string.version_text, BuildConfig.VERSION_NAME),
            onClick = {
                if (prefs.getBoolean(DebugSettings.PREF_SHOW_DEBUG_SETTINGS, Defaults.PREF_SHOW_DEBUG_SETTINGS) || BuildConfig.DEBUG)
                    return@Preference
                count++
                if (count < 5) return@Preference
                prefs.edit { putBoolean(DebugSettings.PREF_SHOW_DEBUG_SETTINGS, true) }
                Toast.makeText(ctx, R.string.prefs_debug_settings_enabled, Toast.LENGTH_LONG).show()
            },
            icon = R.drawable.ic_settings_about
        )
    },
    Setting(context, SettingsWithoutKey.VERSION_HISTORY,
        R.string.version_history, R.string.version_history_summary) {
        Preference(
            name = it.title,
            description = it.description,
            onClick = { helium314.keyboard.settings.SettingsDestination.navigateTo(
                helium314.keyboard.settings.SettingsDestination.VersionHistory) },
            icon = R.drawable.ic_settings_about_log
        )
    },
    Setting(context, helium314.keyboard.latin.settings.Settings.PREF_LEGACY_KEY_SHAPE,
        R.string.prefs_legacy_key_shape, R.string.prefs_legacy_key_shape_summary) {
        helium314.keyboard.settings.preferences.SwitchPreference(it, Defaults.PREF_LEGACY_KEY_SHAPE)
    },
    Setting(context, SettingsWithoutKey.PRIVACY_POLICY, R.string.privacy_policy, R.string.privacy_policy_summary) {
        val ctx = LocalContext.current
        Preference(
            name = it.title,
            description = it.description,
            onClick = {
                val intent = Intent()
                intent.data = Links.PRIVACY_POLICY.toUri()
                intent.action = Intent.ACTION_VIEW
                ctx.startActivity(intent)
            },
            icon = R.drawable.ic_settings_about
        )
    },
    Setting(context, SettingsWithoutKey.LICENSE, R.string.license, R.string.gnu_gpl) {
        val ctx = LocalContext.current
        Preference(
            name = it.title,
            description = it.description,
            onClick = {
                val intent = Intent()
                intent.data = Links.LICENSE.toUri()
                intent.action = Intent.ACTION_VIEW
                ctx.startActivity(intent)
            },
            icon = R.drawable.ic_settings_about_license
        )
    },
    Setting(context, SettingsWithoutKey.MANGOLOADS, R.string.about_mangoloads, R.string.about_mangoloads_description) {
        val ctx = LocalContext.current
        Preference(
            name = it.title,
            description = it.description,
            onClick = { ctx.startActivity(Intent(Intent.ACTION_VIEW, Links.MANGOLOADS.toUri())) },
            icon = R.drawable.ic_settings_about
        )
    },
    Setting(context, SettingsWithoutKey.INLINE_VOICE, R.string.inline_voice_setup, R.string.inline_voice_setup_summary) {
        helium314.keyboard.settings.MicrophonePermissionControl()
    },
    Setting(context, SettingsWithoutKey.VOICE_SERVICE, R.string.inline_voice_configure, R.string.inline_voice_configure_summary) {
        val ctx = LocalContext.current
        Preference(
            name = it.title,
            description = it.description,
            onClick = {
                runCatching { ctx.startActivity(Intent(AndroidSettings.ACTION_VOICE_INPUT_SETTINGS)) }
                    .onFailure { Toast.makeText(ctx, R.string.inline_voice_open_settings_failed, Toast.LENGTH_LONG).show() }
            },
            icon = R.drawable.ic_settings_about
        )
    },
    Setting(context, SettingsWithoutKey.GITHUB, R.string.about_github_link) {
        val ctx = LocalContext.current
        Preference(
            name = it.title,
            description = it.description,
            onClick = {
                val intent = Intent()
                intent.data = Links.GITHUB.toUri()
                intent.action = Intent.ACTION_VIEW
                ctx.startActivity(intent)
            },
            icon = R.drawable.ic_settings_about_github
        )
    },
    Setting(context, SettingsWithoutKey.STAR_REPOSITORY,
        R.string.about_star_repo, R.string.about_star_repo_description) {
        val ctx = LocalContext.current
        Md3ePreference(icon = "star", title = it.title, description = it.description,
            onClick = { ctx.startActivity(Intent(Intent.ACTION_VIEW, Links.STAR_REPOSITORY.toUri())) },
            isFirst = true, isLast = true, premiumMetal = true)
    },
    Setting(context, SettingsWithoutKey.REPORT_ISSUE,
        R.string.about_report_issue, R.string.about_report_issue_description) {
        val ctx = LocalContext.current
        Preference(
            name = it.title,
            description = it.description,
            onClick = { helium314.keyboard.settings.SettingsDestination.navigateTo(helium314.keyboard.settings.SettingsDestination.Diagnostics) },
            icon = R.drawable.ic_brr_issue
        )
    },
    Setting(context, SettingsWithoutKey.CLIPBOARD_ISSUE_DIAGNOSTICS,
        R.string.clipboard_issue_diagnostics, R.string.clipboard_issue_diagnostics_summary) {
        Preference(name = it.title, description = it.description,
            onClick = { helium314.keyboard.settings.SettingsDestination.navigateTo(helium314.keyboard.settings.SettingsDestination.ClipboardDiagnostics) })
    },
    Setting(context, SettingsWithoutKey.COPY_DIAGNOSTIC_REPORT,
        if (BuildConfig.COMPATIBILITY_EDITION) R.string.compat_diagnostic_title else R.string.copy_diagnostic_report,
        if (BuildConfig.COMPATIBILITY_EDITION) R.string.compat_diagnostic_summary else R.string.copy_diagnostic_report_summary) {
        val ctx = LocalContext.current
        val scope = rememberCoroutineScope()
        Preference(
            name = it.title,
            description = it.description,
            onClick = {
                helium314.keyboard.latin.utils.DiagnosticReportPresenter.show(ctx, scope)
            },
            icon = R.drawable.ic_settings_about_log
        )
    },
    Setting(context, SettingsWithoutKey.SAVE_LOG, R.string.save_log) {
        Preference(name = it.title, onClick = {
            helium314.keyboard.settings.SettingsDestination.navigateTo(helium314.keyboard.settings.SettingsDestination.Diagnostics)
        })
    },
)

@Preview
@Composable
private fun Preview() {
    SettingsActivity.settingsContainer = SettingsContainer(LocalContext.current)
    Theme(previewDark) {
        Surface {
            AboutScreen(onClickBack = {})
        }
    }
}
