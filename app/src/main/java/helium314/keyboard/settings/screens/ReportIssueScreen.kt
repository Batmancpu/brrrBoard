// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
    var preparingShare by remember { mutableStateOf(false) }
    var capture by remember { mutableStateOf(TypingCapture.active()) }
    var entered by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    fun message(text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()
    fun copyReport() {
        val report = ready?.let { ReportSnapshots.resolve(it.handle) }
        if (report == null || activity == null) message(context.getString(R.string.report_expired_action))
        else if (!ClipboardTextCapacity.accepts(report.text)) message(context.getString(R.string.report_copy_large))
        else if (!SafeDiagnosticCopy.copy(activity, rememberScopeForCopy, report.text))
            message(context.getString(R.string.report_copy_failed))
    }
    fun saveReport() {
        if (ReportSnapshots.resolve(ready?.handle) == null) message(context.getString(R.string.report_expired_action))
        else context.startActivity(Intent(context, DiagnosticExportActivity::class.java)
            .putExtra(DiagnosticExportActivity.HANDLE, ready?.handle))
    }
    fun openIssue() {
        try { context.startActivity(DiagnosticIssueLink.intent()) }
        catch (_: Exception) { message(context.getString(R.string.report_browser_unavailable)) }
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
    }
    SearchSettingsScreen(onClickBack, stringResource(R.string.about_report_issue), emptyList(), content = {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.report_privacy_summary), style = MaterialTheme.typography.bodyMedium)
            when (state) {
                ReportSnapshots.State.Empty -> Text(stringResource(R.string.report_cleared))
                ReportSnapshots.State.Preparing -> {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    TextButton(onClick = { ReportSnapshots.clear() }) { Text(stringResource(R.string.report_cancel)) }
                }
                ReportSnapshots.State.Failed -> Text(stringResource(R.string.report_failed))
                is ReportSnapshots.State.Ready -> Text(if (ready?.snapshot?.complete == true)
                    stringResource(R.string.report_ready) else stringResource(R.string.report_incomplete))
            }
            Button(onClick = { copyReport() }, enabled = ready != null) {
                Text(stringResource(R.string.report_copy_full))
            }
            OutlinedButton(onClick = { saveReport() }, enabled = ready != null) {
                Text(stringResource(R.string.report_save))
            }
            OutlinedButton(onClick = {
                val report = ReportSnapshots.resolve(ready?.handle)
                if (report == null) message(context.getString(R.string.report_expired_action))
                else if (!preparingShare) {
                    val handle = ready?.handle
                    preparingShare = true
                    rememberScopeForCopy.launch {
                        try {
                            val chooser = withContext(Dispatchers.IO) {
                                DiagnosticSharing.chooser(context.applicationContext, report)
                            }
                            if (ReportSnapshots.resolve(handle) == null) message(context.getString(R.string.report_expired_action))
                            else context.startActivity(chooser)
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            message(context.getString(R.string.report_share_failed))
                        } finally {
                            preparingShare = false
                        }
                    }
                }
            }, enabled = ready != null && !preparingShare) { Text(stringResource(R.string.report_share)) }
            OutlinedButton(onClick = { disclosure = true }, enabled = ready != null) {
                Text(stringResource(R.string.report_github))
            }
            TextButton(onClick = { preview = !preview }) { Text(stringResource(if (preview) R.string.report_preview_hide else R.string.report_preview_show)) }
            if (preview && ready != null) SelectionContainer {
                Text(ready.snapshot.text, style = MaterialTheme.typography.bodySmall)
            }
            TextButton(onClick = { ReportSnapshots.prepare(context, refresh = true) },
                enabled = state != ReportSnapshots.State.Preparing) { Text(stringResource(R.string.report_refresh)) }
            TextButton(onClick = { ReportSnapshots.clear() }) { Text(stringResource(R.string.report_clear)) }
            TextButton(onClick = {
                if (TypingCapture.active()) TypingCapture.freeze() else TypingCapture.arm()
                capture = TypingCapture.active()
            }) { Text(stringResource(if (capture) R.string.report_capture_stop else R.string.report_capture_start)) }
            Text(stringResource(R.string.report_capture_description),
                style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { TypingCapture.clear(); capture = false }) { Text(stringResource(R.string.report_capture_clear)) }
            var models by remember { mutableStateOf(false) }
            TextButton(onClick = { models = !models }) { Text(stringResource(R.string.report_model_details)) }
            if (models) {
                val health by helium314.keyboard.latin.voice.BoardModelRecovery.health.collectAsState()
                Text(stringResource(R.string.report_model_health, health.state.name))
                TextButton(onClick = {
                    (activity as? SettingsActivity)?.checkModelRecovery(openDetails = true)
                }) { Text(stringResource(R.string.report_model_restore)) }
            }
        }
    })
    if (disclosure) AlertDialog(onDismissRequest = { disclosure = false },
        title = { Text(stringResource(R.string.report_public_title)) },
        text = {
            Column {
                Text(stringResource(R.string.report_public_description))
                TextButton(onClick = { disclosure = false; copyReport() }) { Text(stringResource(R.string.report_copy_full)) }
                TextButton(onClick = { disclosure = false; saveReport() }) { Text(stringResource(R.string.report_save)) }
            }
        },
        confirmButton = { TextButton(onClick = { disclosure = false; openIssue() }) { Text(stringResource(R.string.report_open_github)) } },
        dismissButton = { TextButton(onClick = { disclosure = false }) { Text(stringResource(R.string.report_cancel)) } })
}
