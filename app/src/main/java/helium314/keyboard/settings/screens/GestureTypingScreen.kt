// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import android.content.Context
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.widget.Toast
import helium314.keyboard.settings.preferences.GestureImportException
import helium314.keyboard.settings.preferences.gestureProcessAbi
import helium314.keyboard.settings.preferences.stageGestureLibrary
import helium314.keyboard.settings.preferences.installGestureLibrary
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.latin.R
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.brain.SwipeCorrectionLearner
import helium314.keyboard.latin.utils.ChecksumCalculator
import helium314.keyboard.latin.utils.JniUtils
import helium314.keyboard.latin.utils.SwipeDiagnostics
import helium314.keyboard.latin.utils.SwipeTestSession
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.getActivity
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.utils.protectedPrefs
import helium314.keyboard.settings.LocalSearchInnerPadding
import helium314.keyboard.settings.LocalSearchState
import helium314.keyboard.settings.Setting
import helium314.keyboard.settings.SearchSettingsScreen
import helium314.keyboard.settings.SettingsActivity
import helium314.keyboard.settings.SettingsDestination
import helium314.keyboard.settings.filePicker
import helium314.keyboard.settings.dialogs.ConfirmationDialog
import helium314.keyboard.settings.dialogs.SlideActionDialog
import helium314.keyboard.settings.preferences.SliderPreference
import helium314.keyboard.settings.preferences.SwitchPreference
import helium314.keyboard.latin.utils.Theme
import helium314.keyboard.settings.initPreview
import helium314.keyboard.latin.utils.previewDark
import androidx.core.content.edit
import java.io.File

@Composable
fun GestureTypingScreen(
    onClickBack: () -> Unit,
) {
    var showGoogleLibrarySetup by rememberSaveable { mutableStateOf(false) }

    val context = LocalContext.current
    val prefs = context.prefs()
    val b = (LocalContext.current.getActivity() as? SettingsActivity)?.prefChanged?.collectAsState()
    if ((b?.value ?: 0) < 0)
        Log.v("irrelevant", "stupid way to trigger recomposition on preference change")
    val gestureFloatingPreviewEnabled = prefs.getBoolean(Settings.PREF_GESTURE_FLOATING_PREVIEW_TEXT, Defaults.PREF_GESTURE_FLOATING_PREVIEW_TEXT)
    val gestureEnabled = prefs.getBoolean(Settings.PREF_GESTURE_INPUT, Defaults.PREF_GESTURE_INPUT)
    val items = listOf(
        Settings.PREF_GESTURE_INPUT,
        if (gestureEnabled)
            Settings.PREF_USE_GOOGLE_SWIPE_ENGINE else null,
        if (gestureEnabled)
            Settings.PREF_GESTURE_PREVIEW_TRAIL else null,
        if (gestureEnabled)
            Settings.PREF_GESTURE_FLOATING_PREVIEW_TEXT else null,
        if (gestureEnabled && gestureFloatingPreviewEnabled)
            Settings.PREF_GESTURE_FLOATING_PREVIEW_DYNAMIC else null,
        if (gestureEnabled)
            Settings.PREF_GESTURE_SPACE_AWARE else null,
        if (gestureEnabled)
            Settings.PREF_LEARN_SWIPE_CORRECTIONS else null,
        if (gestureEnabled)
            "brr_forget_swipe_corrections" else null,
        if (gestureEnabled)
            Settings.PREF_GESTURE_FAST_TYPING_COOLDOWN else null,
        if (gestureEnabled &&
            (prefs.getBoolean(Settings.PREF_GESTURE_PREVIEW_TRAIL, Defaults.PREF_GESTURE_PREVIEW_TRAIL) || gestureFloatingPreviewEnabled))
            Settings.PREF_GESTURE_TRAIL_FADEOUT_DURATION else null
        )
    SearchSettingsScreen(
        onClickBack = onClickBack,
        title = stringResource(R.string.settings_screen_gesture),
        settings = items
    ) {
        Text(
            text = stringResource(R.string.brr_futo_swipe_attribution),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )
        Button(
            onClick = { showGoogleLibrarySetup = !showGoogleLibrarySetup },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
        ) {
            Text(stringResource(
                if (showGoogleLibrarySetup) R.string.brr_google_swipe_hide_setup
                else R.string.brr_google_swipe_import
            ))
        }
        Button(
            onClick = { SettingsDestination.navigateTo(SettingsDestination.SwipeTroubleshooting) },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
        ) { Text(stringResource(R.string.brr_swipe_troubleshooting)) }
        if (showGoogleLibrarySetup) GestureLibrarySetupGuide()
    }
}

@Composable
internal fun SwipeTroubleshootingScreen(onClickBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var working by remember { mutableStateOf(false) }
    var showRepair by rememberSaveable { mutableStateOf(false) }
    var showRestart by rememberSaveable { mutableStateOf(false) }
    var showDiscard by rememberSaveable { mutableStateOf(false) }
    var showNew by rememberSaveable { mutableStateOf(false) }
    var hasReport by remember { mutableStateOf(false) }
    val recording by SwipeTestSession.active.collectAsState()
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { SwipeTestSession.initialize(context) }
        hasReport = SwipeTestSession.hasReport()
    }
    LaunchedEffect(recording) { hasReport = SwipeTestSession.hasReport() }

    fun startTest() {
        scope.launch {
            working = true
            try {
                val started = withContext(Dispatchers.IO) { SwipeTestSession.start(context) }
                hasReport = SwipeTestSession.hasReport()
                if (started) {
                    SwipeTestSession.event("initial_state", "core=" +
                        runCatching { JniUtils.sLoadedNativeCore }.getOrDefault("unavailable"))
                } else Toast.makeText(context, "Could not save the test. Unlock the device and check storage.", Toast.LENGTH_LONG).show()
            } finally { working = false }
        }
    }

    fun copyReport() {
        scope.launch {
            working = true
            try {
                val report = withContext(Dispatchers.IO) {
                    if (SwipeTestSession.isRecording()) SwipeTestSession.stop()
                    SwipeTestSession.flush()
                    runCatching { SwipeDiagnostics.report(context) }.getOrElse {
                        "Swipe snapshot unavailable: " + it.javaClass.simpleName + "\n\n" + SwipeTestSession.report()
                    }
                }
                hasReport = SwipeTestSession.hasReport()
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                if (clipboard != null) {
                    clipboard.setPrimaryClip(ClipData.newPlainText("brrBoard swipe diagnostics", report))
                    Toast.makeText(context, "Report copied. Paste it into your support chat.", Toast.LENGTH_LONG).show()
                } else Toast.makeText(context, "Clipboard unavailable. Your report is retained.", Toast.LENGTH_LONG).show()
            } finally { working = false }
        }
    }

    SearchSettingsScreen(onClickBack, stringResource(R.string.brr_swipe_troubleshooting), emptyList()) {
        Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Swipe test", style = MaterialTheme.typography.titleMedium)
                Text(if (recording) "Recording · stays active after restart"
                    else if (hasReport) "Report ready to copy" else "Ready to test",
                    color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)
                Text("Start a test, try a swipe below, and optionally import Google. Finish by copying the report. No words or touch coordinates are recorded.",
                    style = MaterialTheme.typography.bodySmall)
                Button(onClick = {
                    if (recording || hasReport) copyReport() else startTest()
                }, enabled = !working, modifier = Modifier.fillMaxWidth()) {
                    Text(if (recording) "Stop & copy report" else if (hasReport) "Copy report" else "Start test")
                }
                if (hasReport && !recording) {
                    androidx.compose.material3.OutlinedButton(onClick = { showNew = true },
                        enabled = !working, modifier = Modifier.fillMaxWidth()) { Text("Start new test") }
                }
                if (!recording && !hasReport) {
                    androidx.compose.material3.TextButton(onClick = { copyReport() }, enabled = !working,
                        modifier = Modifier.fillMaxWidth()) { Text("Copy diagnostics without test") }
                }
                if (hasReport && !recording) {
                    androidx.compose.material3.TextButton(onClick = { showDiscard = true },
                        enabled = !working, modifier = Modifier.fillMaxWidth()) { Text("Discard saved report") }
                }
            }
        }
        KeyboardTryoutCard(swipeDiagnostic = true)
        Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Swipe engine", style = MaterialTheme.typography.titleMedium)
                Text(if (Settings.useGoogleSwipeEngine()) "Selected: Google Swipe" else "Selected: bundled FUTO",
                    style = MaterialTheme.typography.bodyMedium)
                Text("Repair restores the bundled engine and reloads the dictionary without removing your imports or learning.",
                    style = MaterialTheme.typography.bodySmall)
                androidx.compose.material3.OutlinedButton(onClick = { showRepair = true }, enabled = !working,
                    modifier = Modifier.fillMaxWidth()) { Text("Repair / use FUTO") }
                GestureLibrarySetupGuide(showDiagnostics = false, compact = true)
                androidx.compose.material3.TextButton(onClick = { showRestart = true }, enabled = !working,
                    modifier = Modifier.fillMaxWidth()) { Text("Restart keyboard") }
            }
        }
    }
    if (showNew) ConfirmationDialog(
        onDismissRequest = { showNew = false },
        title = { Text("Replace previous test?") },
        content = { Text("Starting another test replaces the saved report. Copy it first if you need it.") },
        onConfirmed = { showNew = false; startTest() }
    )
    if (showDiscard) ConfirmationDialog(
        onDismissRequest = { showDiscard = false },
        title = { Text("Discard saved report?") },
        content = { Text("Only the diagnostic session is removed.") },
        onConfirmed = {
            showDiscard = false
            scope.launch {
                withContext(Dispatchers.IO) { SwipeTestSession.discard() }
                hasReport = false
            }
        }
    )
    if (showRestart) ConfirmationDialog(
        onDismissRequest = { showRestart = false },
        title = { Text("Restart brrBoard?") },
        content = { Text("Reopen Swipe troubleshooting after the app closes. Your test remains saved.") },
        onConfirmed = {
            showRestart = false
            scope.launch {
                withContext(Dispatchers.IO) {
                    SwipeTestSession.event("explicit_restart", if (Settings.useGoogleSwipeEngine()) "google" else "futo")
                    SwipeTestSession.flush()
                }
                Runtime.getRuntime().exit(0)
            }
        }
    )
    if (showRepair) ConfirmationDialog(
        onDismissRequest = { showRepair = false },
        title = { Text("Restore bundled swipe?") },
        content = { Text("Select FUTO and reload the dictionary. No saved libraries or learning are erased.") },
        onConfirmed = {
            showRepair = false
            context.prefs().edit(commit = true) {
                putBoolean(Settings.PREF_GESTURE_INPUT, true)
                putBoolean(Settings.PREF_GESTURE_PREVIEW_TRAIL, true)
                putBoolean(Settings.PREF_USE_GOOGLE_SWIPE_ENGINE, false)
            }
            SwipeTestSession.event("repair_requested", "futo")
            KeyboardSwitcher.getInstance().setThemeNeedsReload()
            helium314.keyboard.latin.LatinIME.getInstance()?.requestSwipeDictionaryRepair()
            if (JniUtils.sHaveGestureLib) showRestart = true
            Toast.makeText(context, "FUTO selected. Try swiping after the dictionary loads.", Toast.LENGTH_LONG).show()
        }
    )
}

@Composable
fun GestureLibrarySetupGuide(showDiagnostics: Boolean = true, compact: Boolean = false) {
    val context = LocalContext.current
    val abi = gestureProcessAbi()
    
    var tempFilePath: String? by rememberSaveable { mutableStateOf(null) }
    
    val importScope = rememberCoroutineScope()
    var importedSuccessfully by rememberSaveable { mutableStateOf(false) }
    fun renameToLibFileAndRestart(file: File, checksum: String) {
        importScope.launch {
        try {
            withContext(Dispatchers.IO) { installGestureLibrary(context, file, checksum) }
            importedSuccessfully = true
            Toast.makeText(context, "Library saved. Select Google Swipe and restart to activate it.", Toast.LENGTH_LONG).show()
        } catch (cancelled: CancellationException) { file.delete(); throw cancelled }
        catch (error: Throwable) {
            if (error !is Exception && error !is LinkageError) throw error
            SwipeDiagnostics.recordImportFailure(context, error)
            file.delete()
            Toast.makeText(context, (error as? GestureImportException)?.message
                ?: context.getString(R.string.gesture_import_failed), Toast.LENGTH_LONG).show()
        }
        }
    }
    val launcher = filePicker { uri ->
        SwipeTestSession.event("picker_result", "selected")
        importScope.launch {
        try {
            val (staged, checksum) = withContext(Dispatchers.IO) {
                val file = stageGestureLibrary(context, uri)
                file to ChecksumCalculator.checksum(file).orEmpty()
            }
            if (checksum == JniUtils.expectedDefaultChecksum()) {
                renameToLibFileAndRestart(staged, checksum)
            } else {
                SwipeDiagnostics.recordImportStage(context, "awaiting explicit approval of non-default checksum")
                tempFilePath = staged.absolutePath
            }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Throwable) {
            if (error !is Exception && error !is LinkageError) throw error
            SwipeDiagnostics.recordImportFailure(context, error)
            Toast.makeText(context, (error as? GestureImportException)?.message
                ?: context.getString(R.string.gesture_import_failed), Toast.LENGTH_LONG).show()
        }
        }
    }

    if (compact) {
        androidx.compose.material3.OutlinedButton(onClick = {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
            importScope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        SwipeTestSession.event("picker_opened", "")
                        if (SwipeTestSession.isRecording()) SwipeTestSession.flush()
                    }
                    launcher.launch(intent)
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (error: Exception) {
                    SwipeDiagnostics.recordImportFailure(context, error)
                    Toast.makeText(context, R.string.gesture_import_failed, Toast.LENGTH_LONG).show()
                }
            }
        }, modifier = Modifier.fillMaxWidth()) { Text("Import Google library") }
    } else Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {

        if (showDiagnostics) Card(
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Swipe diagnostics",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Import the library here, approve its checksum if prompted, then reopen this screen after any restart. Copy the full report whether the import succeeds or fails. It includes the selected file's compatibility, each import stage, native loading and rollback, without typed text or touch coordinates.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)
                )
                Button(
                    onClick = {
                        val report = SwipeDiagnostics.report(context)
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        if (clipboard != null) {
                            clipboard.setPrimaryClip(ClipData.newPlainText("brrBoard swipe diagnostics", report))
                            Toast.makeText(context, "Swipe diagnostics copied", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(context, "Could not access clipboard", Toast.LENGTH_LONG).show()
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Copy complete swipe & import report") }
            }
        }

        Card(
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_settings_gesture),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                    Text(
                        text = stringResource(R.string.gesture_guide_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.gesture_guide_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.brr_futo_swipe_attribution),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = stringResource(R.string.gesture_guide_step1, abi),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/erkserkserks/openboard/tree/master/app/src/main/jniLibs"))
                        context.startActivity(intent)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_settings_about_wiki),
                        contentDescription = null,
                        modifier = Modifier.padding(end = 8.dp).size(20.dp)
                    )
                    Text(text = stringResource(R.string.gesture_guide_download_btn))
                }
            }
        }

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = stringResource(R.string.gesture_guide_step2),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = {
                        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT)
                            .addCategory(Intent.CATEGORY_OPENABLE)
                            .setType("*/*")
                        importScope.launch {
                            try {
                                withContext(Dispatchers.IO) {
                                    SwipeTestSession.event("picker_opened", "")
                                    if (SwipeTestSession.isRecording()) SwipeTestSession.flush()
                                }
                                launcher.launch(intent)
                            } catch (cancelled: CancellationException) { throw cancelled }
                            catch (error: Exception) {
                                SwipeDiagnostics.recordImportFailure(context, error)
                                Toast.makeText(context, R.string.gesture_import_failed, Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.secondary
                    )
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_plus_rounded),
                        contentDescription = null,
                        modifier = Modifier.padding(end = 8.dp).size(20.dp)
                    )
                    Text(text = stringResource(R.string.gesture_guide_import_btn))
                }
            }
        }
    }

    if (importedSuccessfully) {
        Button(onClick = {
            importedSuccessfully = false
            context.prefs().edit(commit = true) { putBoolean(Settings.PREF_USE_GOOGLE_SWIPE_ENGINE, true) }
            importScope.launch {
                withContext(Dispatchers.IO) { SwipeTestSession.event("explicit_restart", "google"); SwipeTestSession.flush() }
                Runtime.getRuntime().exit(0)
            }
        }, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) { Text("Activate Google Swipe and restart") }
    }
    if (tempFilePath != null) {
        ConfirmationDialog(
            onDismissRequest = {
                tempFilePath?.let { path ->
                    SwipeDiagnostics.recordImportStage(context, "user cancelled checksum approval")
                    File(path).delete()
                }
                tempFilePath = null
            },
            content = { Text(stringResource(R.string.checksum_mismatch_message, abi)) },
            onConfirmed = {
                val approvedPath = tempFilePath
                // ConfirmationDialog invokes onDismissRequest after onConfirmed.
                // Transfer ownership before launching the installer so dismissal
                // cannot delete the approved candidate during asynchronous I/O.
                tempFilePath = null
                if (approvedPath != null) {
                    val tempFile = File(approvedPath)
                    SwipeDiagnostics.recordImportStage(context, "user approved non-default checksum")
                    renameToLibFileAndRestart(tempFile, ChecksumCalculator.checksum(tempFile) ?: "")
                }
            }
        )
    }
}

fun createGestureTypingSettings(context: Context) = listOf(
    Setting(context, Settings.PREF_USE_GOOGLE_SWIPE_ENGINE,
        R.string.brr_google_swipe_engine, R.string.brr_google_swipe_engine_summary) {
        SwitchPreference(it, false)
    },
    Setting(context, Settings.PREF_LEARN_SWIPE_CORRECTIONS,
        R.string.brr_learn_swipe_corrections, R.string.brr_learn_swipe_corrections_summary) {
        SwitchPreference(it, Defaults.PREF_LEARN_SWIPE_CORRECTIONS)
    },
    Setting(context, "brr_forget_swipe_corrections", R.string.brr_forget_swipe_corrections) { item ->
        val ctx = LocalContext.current
        var showEraseSlide by rememberSaveable { mutableStateOf(false) }
        Button(onClick = { showEraseSlide = true },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
            Text(item.title)
        }
        if (showEraseSlide) SlideActionDialog(
            title = "Erase learned swipe corrections?",
            explanation = "This removes encrypted swipe correction pairs on this device. Your native dictionary stays intact.",
            instruction = "slide to erase learning",
            onDismiss = { showEraseSlide = false },
            onConfirmed = {
                SwipeCorrectionLearner.get(ctx).clear()
                showEraseSlide = false
                Toast.makeText(ctx, R.string.brr_swipe_corrections_cleared, Toast.LENGTH_SHORT).show()
            },
        )
    },
    Setting(context, Settings.PREF_GESTURE_INPUT, R.string.gesture_input, R.string.gesture_input_summary) {
        SwitchPreference(it, Defaults.PREF_GESTURE_INPUT)
    },
    Setting(context, Settings.PREF_GESTURE_PREVIEW_TRAIL, R.string.gesture_preview_trail) {
        SwitchPreference(it, Defaults.PREF_GESTURE_PREVIEW_TRAIL)
    },
    Setting(context, Settings.PREF_GESTURE_FLOATING_PREVIEW_TEXT,
        R.string.gesture_floating_preview_static, R.string.gesture_floating_preview_static_summary)
    {
        SwitchPreference(it, Defaults.PREF_GESTURE_FLOATING_PREVIEW_TEXT)
    },
    Setting(context, Settings.PREF_GESTURE_FLOATING_PREVIEW_DYNAMIC,
        R.string.gesture_floating_preview_text, R.string.gesture_floating_preview_dynamic_summary)
    { def ->
        val ctx = LocalContext.current
        SwitchPreference(def, Defaults.PREF_GESTURE_FLOATING_PREVIEW_DYNAMIC) {
            // is this complexity and 2 pref keys for one setting really needed?
            // default value is based on system reduced motion
            val default = Settings.readGestureDynamicPreviewDefault(ctx)
            val followingSystem = it == default
            // allow the default to be overridden
            ctx.prefs().edit { putBoolean(Settings.PREF_GESTURE_DYNAMIC_PREVIEW_FOLLOW_SYSTEM, followingSystem) }
            KeyboardSwitcher.getInstance().setThemeNeedsReload()
        }
    },
    Setting(context, Settings.PREF_GESTURE_SPACE_AWARE, R.string.gesture_space_aware, R.string.gesture_space_aware_summary) {
        SwitchPreference(it, Defaults.PREF_GESTURE_SPACE_AWARE)
    },
    Setting(context, Settings.PREF_GESTURE_FAST_TYPING_COOLDOWN, R.string.gesture_fast_typing_cooldown) { def ->
        SliderPreference(
            name = def.title,
            key = def.key,
            default = Defaults.PREF_GESTURE_FAST_TYPING_COOLDOWN,
            range = 0f..500f,
            description = {
                if (it <= 0) stringResource(R.string.gesture_fast_typing_cooldown_instant)
                else stringResource(R.string.abbreviation_unit_milliseconds, it.toString())
            }
        )
    },
    Setting(context, Settings.PREF_GESTURE_TRAIL_FADEOUT_DURATION, R.string.gesture_trail_fadeout_duration) { def ->
        SliderPreference(
            name = def.title,
            key = def.key,
            default = Defaults.PREF_GESTURE_TRAIL_FADEOUT_DURATION,
            range = 100f..1900f,
            description = { stringResource(R.string.abbreviation_unit_milliseconds, (it + 100).toString()) },
            stepSize = 10,
        ) { KeyboardSwitcher.getInstance().setThemeNeedsReload() }
    },
)

@Preview
@Composable
private fun Preview() {
    JniUtils.sHaveGestureLib = true
    initPreview(LocalContext.current)
    Theme(previewDark) {
        Surface {
            GestureTypingScreen { }
        }
    }
}
