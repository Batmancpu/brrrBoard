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
            "about" -> items.filterNot { it in projectKeys || it in helium314.keyboard.settings.WorkspaceSettings.diagnosticKeys || it == SettingsWithoutKey.INLINE_VOICE || it == SettingsWithoutKey.VOICE_SERVICE || it == SettingsWithoutKey.VERSION_HISTORY }
            else -> items
        },
        header = {
            if (section == "diagnostics") EngineOverview()
            else if (section != "project") PremiumBrandCard()
        },
        footer = {
            if (section == "diagnostics") {
                val context = LocalContext.current
                val modelHealth by helium314.keyboard.latin.voice.BoardModelRecovery.health.collectAsState()
                Preference(name = "Offline model health",
                    description = when (modelHealth.state) {
                        helium314.keyboard.latin.voice.BoardModelRecovery.State.CHECKING -> "Checking offline models"
                        helium314.keyboard.latin.voice.BoardModelRecovery.State.PREPARING -> "Preparing models · ${modelHealth.percent}%"
                        helium314.keyboard.latin.voice.BoardModelRecovery.State.READY -> "Offline models ready"
                        else -> "Check voice and swipe models or restore from a full APK"
                    },
                    onClick = {
                        var current: android.content.Context = context
                        while (current is android.content.ContextWrapper && current !is helium314.keyboard.settings.SettingsActivity)
                            current = current.baseContext
                        (current as? helium314.keyboard.settings.SettingsActivity)
                            ?.checkModelRecovery(openDetails = true)
                    })
                val scope = rememberCoroutineScope()
                Preference(name = "Copy 24-hour performance report",
                    description = "Local CPU, key dispatch, model loads, reuse and memory-release decisions; no app names or text",
                    onClick = {
                        scope.launch {
                            val copied = runCatching {
                                val report = kotlinx.coroutines.withContext(Dispatchers.IO) {
                                    helium314.keyboard.latin.utils.PerformanceDay.report(context)
                                }
                                helium314.keyboard.latin.utils.SafeDiagnosticCopy.copy(context, scope, report)
                            }.getOrDefault(false)
                            Toast.makeText(context, if (copied) R.string.diagnostic_report_copied
                                else R.string.diagnostic_report_copy_failed, Toast.LENGTH_SHORT).show()
                        }
                    }, icon = R.drawable.ic_settings_about_log)
                Preference(name = "Copy safe crash report", description = "Code frames and crash type only", onClick = {
                    val report = helium314.keyboard.latin.utils.DiagnosticExportFormat.crashSummary(
                        SafeCrashReport.copyText(context), System.currentTimeMillis())
                    val copied = helium314.keyboard.latin.utils.SafeDiagnosticCopy.copy(context, scope, report)
                    Toast.makeText(context, if (copied) "Safe report copied" else "Clipboard copy failed", Toast.LENGTH_SHORT).show()
                })
            }
        }
    )
}

/** Current configuration and last observed contribution, not a promise about each swipe. */
@Composable
private fun EngineOverview() {
    val ctx = LocalContext.current
    var snapshot by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    androidx.compose.runtime.LaunchedEffect(ctx) {
        snapshot = kotlinx.coroutines.withContext(Dispatchers.IO) {
                val selected = helium314.keyboard.latin.settings.Settings.useGoogleSwipeEngine()
                val core = runCatching { helium314.keyboard.latin.utils.JniUtils.sLoadedNativeCore }.getOrDefault("not_loaded")
                val voice = runCatching { helium314.keyboard.latin.voice.VoiceModelChoice.active(ctx) }.getOrNull()
                val voiceName = when (voice?.id) {
                    helium314.keyboard.latin.voice.FluidProVoiceModelManifest.ID -> "Fluid Speech Pro INT8"
                    helium314.keyboard.latin.voice.UltraVoiceModelManifest.ID -> "Parakeet Ultra 0.6B"
                    helium314.keyboard.latin.voice.VoiceModelManifest.ID -> "Parakeet 110M"
                    else -> "No verified offline model"
                }
                listOf(
                    "Swipe preference" to (if (selected) "Google-compatible" else "Bundled FUTO"),
                    "Native typing core" to when (core) {
                        "google_imported" -> "Google-compatible · imported"
                        "google_system" -> "Google-compatible · system"
                        "bundled" -> "Bundled LatinIME"
                        else -> "Not loaded"
                    },
                    "Engine activation" to when {
                        !selected && core.startsWith("google_") -> "Restart needed to apply FUTO"
                        selected && core == "bundled" -> "Bundled core loaded; Google unavailable or restart needed"
                        else -> "Current native core shown above"
                    },
                    "FUTO decoder" to helium314.keyboard.latin.brain.SwipeEngineStatus.futoState.replace('_', ' '),
                    "Last swipe candidates" to helium314.keyboard.latin.brain.SwipeEngineStatus.lastContribution,
                    "Offline voice model" to voiceName,
                    "Voice cleaning" to if (helium314.keyboard.latin.voice.VoiceNoiseChoice.isCleaningEnabled(ctx)) "brrClean · enabled" else "brrClean · disabled"
                )
        }
    }
    androidx.compose.material3.Card(
        modifier = androidx.compose.ui.Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(helium314.keyboard.settings.SettingsVisuals.groupRadius)
    ) {
        androidx.compose.foundation.layout.Column(
            modifier = androidx.compose.ui.Modifier.padding(16.dp),
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)
        ) {
            androidx.compose.material3.Text("Engines & models", style = androidx.compose.material3.MaterialTheme.typography.titleMedium)
            if (snapshot.isEmpty()) androidx.compose.material3.Text("Reading current engine state…")
            snapshot.forEach { (label, value) ->
                androidx.compose.foundation.layout.Column {
                    androidx.compose.material3.Text(label, style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
                        color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant)
                    androidx.compose.material3.Text(value, style = androidx.compose.material3.MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

private val projectKeys = setOf(SettingsWithoutKey.MANGOLOADS, SettingsWithoutKey.GITHUB, SettingsWithoutKey.PRIVACY_POLICY, SettingsWithoutKey.LICENSE, SettingsWithoutKey.RELEASES)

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
            onClick = { ctx.startActivity(Intent(Intent.ACTION_VIEW, Links.ISSUES.toUri())) },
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
                scope.launch {
                    val copied = runCatching {
                        val report = kotlinx.coroutines.withContext(Dispatchers.IO) {
                            helium314.keyboard.latin.utils.TransitionDiagnostics.reportText(ctx)
                        }
                        helium314.keyboard.latin.utils.SafeDiagnosticCopy.copy(ctx, scope, report)
                    }.getOrDefault(false)
                    Toast.makeText(ctx, if (copied) R.string.diagnostic_report_copied
                        else R.string.diagnostic_report_copy_failed, Toast.LENGTH_SHORT).show()
                }
            },
            icon = R.drawable.ic_settings_about_log
        )
    },
    Setting(context, SettingsWithoutKey.SAVE_LOG, R.string.save_log) { setting ->
        val ctx = LocalContext.current
        val scope = rememberCoroutineScope()
        val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
            val uri = result.data?.data ?: return@rememberLauncherForActivityResult
            scope.launch(Dispatchers.IO) {
                ctx.getActivity()?.contentResolver?.openOutputStream(uri)?.use { os ->
                    os.writer().use { writer ->
                        val logcat = Runtime.getRuntime().exec("logcat -d -b all *:W").inputStream.use { it.reader().readText() }
                        val internal = Log.getLog().joinToString("\n")
                        writer.write(logcat + "\n\n" + internal)
                    }
                }
            }
        }
        Preference(
            name = setting.title,
            description = setting.description,
            onClick = {
                val date = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Calendar.getInstance().time)
                val intent = Intent(Intent.ACTION_CREATE_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .putExtra(
                        Intent.EXTRA_TITLE,
                        ctx.getString(R.string.english_ime_name)
                            .replace(" ", "_") + "_log_$date.txt"
                    )
                    .setType("text/plain")
                launcher.launch(intent)
            },
            icon = R.drawable.ic_settings_about_log
        )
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
