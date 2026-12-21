// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import helium314.keyboard.latin.R
import helium314.keyboard.latin.ClipboardTextCapacity
import helium314.keyboard.latin.utils.*
import helium314.keyboard.settings.SearchSettingsScreen
import helium314.keyboard.settings.SettingsActivity

@Composable
fun ReportIssueScreen(onClickBack: () -> Unit) {
    val context = LocalContext.current
    val activity = context.getActivity()
    val rememberScopeForCopy = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current
    val state by ReportSnapshots.state.collectAsState()
    val ready = state as? ReportSnapshots.State.Ready
    var preview by remember { mutableStateOf(false) }
    var disclosure by remember { mutableStateOf(false) }
    var capture by remember { mutableStateOf(TypingCapture.active()) }
    var entered by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    fun message(text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()
    fun openIssue() {
        val uri = Uri.parse("https://github.com/Batmancpu/brrrBoard/issues/new").buildUpon()
            .appendQueryParameter("title", "brrBoard issue")
            .appendQueryParameter("body", "Expected behavior:\n\nActual behavior:\n\nSteps to reproduce:\n\nApp version:\n\nAttach or paste the diagnostic report after reviewing it.")
            .build()
        try { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
        catch (_: Exception) { message("Browser unavailable. Use Save or Share instead.") }
    }
    DisposableEffect(lifecycle, context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                    ReportSnapshots.clear()
                    TypingCapture.clear()
                    capture = false
                }
            }
        }
        context.registerReceiver(receiver, IntentFilter(Intent.ACTION_SCREEN_OFF))
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && TypingCapture.active()) {
                TypingCapture.freeze()
                capture = false
                ReportSnapshots.prepare(context, refresh = true)
            }
        }
        lifecycle.lifecycle.addObserver(observer)
        onDispose {
            lifecycle.lifecycle.removeObserver(observer)
            context.unregisterReceiver(receiver)
            if (activity?.isChangingConfigurations != true) {
                ReportSnapshots.clear()
                TypingCapture.clear()
            }
        }
    }
    LaunchedEffect(Unit) {
        if (!entered) {
            entered = true
            if (state == ReportSnapshots.State.Empty) ReportSnapshots.prepare(context)
        }
        DiagnosticSharing.cleanup(context.applicationContext)
    }
    SearchSettingsScreen(onClickBack, stringResource(R.string.about_report_issue), emptyList(), content = {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.report_privacy_summary), style = MaterialTheme.typography.bodyMedium)
            when (state) {
                ReportSnapshots.State.Empty -> Text("Report cleared. Refresh to prepare it again.")
                ReportSnapshots.State.Preparing -> {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    TextButton(onClick = { ReportSnapshots.clear() }) { Text("Cancel") }
                }
                ReportSnapshots.State.Failed -> Text("Preparation failed or timed out. Refresh to retry.")
                is ReportSnapshots.State.Ready -> Text(if (ready?.snapshot?.complete == true)
                    "Report ready" else "Report ready with unavailable sections. Refresh to retry.")
            }
            Button(onClick = {
                val report = ready?.let { ReportSnapshots.resolve(it.handle) }
                if (report == null || activity == null) message("Refresh the report first.")
                else if (!ClipboardTextCapacity.accepts(report.text)) message("Report is too large to copy. Use Save or Share.")
                else if (!SafeDiagnosticCopy.copy(activity, rememberScopeForCopy, report.text))
                    message("Copy failed. Use Save or Share.")
            }, enabled = ready != null) { Text(stringResource(R.string.report_copy_full)) }
            OutlinedButton(onClick = {
                if (ReportSnapshots.resolve(ready?.handle) == null) message("Refresh the report first.")
                else context.startActivity(Intent(context, DiagnosticExportActivity::class.java)
                    .putExtra(DiagnosticExportActivity.HANDLE, ready?.handle))
            }, enabled = ready != null) { Text(stringResource(R.string.report_save)) }
            OutlinedButton(onClick = {
                val report = ReportSnapshots.resolve(ready?.handle)
                if (report == null) message("Refresh the report first.")
                else try { context.startActivity(DiagnosticSharing.chooser(context, report)) }
                catch (_: Exception) { message("Sharing unavailable. Use Save instead.") }
            }, enabled = ready != null) { Text(stringResource(R.string.report_share)) }
            OutlinedButton(onClick = { disclosure = true }, enabled = ready != null) {
                Text(stringResource(R.string.report_github))
            }
            TextButton(onClick = { preview = !preview }) { Text(if (preview) "Hide report preview" else "Show report preview") }
            if (preview && ready != null) SelectionContainer {
                Text(ready.snapshot.text, style = MaterialTheme.typography.bodySmall)
            }
            TextButton(onClick = { ReportSnapshots.prepare(context, refresh = true) },
                enabled = state != ReportSnapshots.State.Preparing) { Text("Refresh") }
            TextButton(onClick = { ReportSnapshots.clear() }) { Text("Clear report") }
            TextButton(onClick = {
                if (TypingCapture.active()) TypingCapture.freeze() else TypingCapture.arm()
                capture = TypingCapture.active()
            }) { Text(if (capture) "Stop typing capture" else "Capture next typing problem") }
            Text("After arming, open an eligible non-Settings editor for up to two minutes. Return here to freeze the capture, then refresh the report. No typed content is recorded.",
                style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { TypingCapture.clear(); capture = false }) { Text("Clear capture") }
            var models by remember { mutableStateOf(false) }
            TextButton(onClick = { models = !models }) { Text("Offline model details") }
            if (models) {
                val health by helium314.keyboard.latin.voice.BoardModelRecovery.health.collectAsState()
                Text("Model health · ${health.state.name}")
                TextButton(onClick = {
                    (activity as? SettingsActivity)?.checkModelRecovery(openDetails = true)
                }) { Text("Check or restore offline models") }
            }
        }
    })
    if (disclosure) AlertDialog(onDismissRequest = { disclosure = false },
        title = { Text("Open a public GitHub issue?") },
        text = { Text("Issues are public. Review the report and remove anything you do not want to share. Copy or save it first, then attach or paste it yourself and submit on GitHub.") },
        confirmButton = { TextButton(onClick = { disclosure = false; openIssue() }) { Text("Open GitHub") } },
        dismissButton = { TextButton(onClick = { disclosure = false }) { Text("Cancel") } })
}
