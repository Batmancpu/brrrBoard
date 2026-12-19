// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import helium314.keyboard.latin.ClipboardIssueDiagnostics
import helium314.keyboard.latin.ClipboardSyntheticSelfTest
import helium314.keyboard.latin.utils.SafeDiagnosticCopy
import helium314.keyboard.latin.utils.getActivity
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import helium314.keyboard.settings.SearchSettingsScreen
import helium314.keyboard.settings.preferences.Preference

@Composable
fun ClipboardIssueDiagnosticsScreen(onClickBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    fun copy(text: String, sensitive: Boolean) {
        val copied = runCatching {
            val clipboard = context.getSystemService(ClipboardManager::class.java) ?: error("Unavailable")
            clipboard.setPrimaryClip(if (sensitive) ClipData.newPlainText("brrBoard diagnostic report", text)
                else ClipData.newPlainText("Synthetic clipboard test", text))
        }.isSuccess
        Toast.makeText(context, if (copied) "Copied" else "Clipboard copy failed", Toast.LENGTH_SHORT).show()
    }
    SearchSettingsScreen(onClickBack, "Clipboard issue diagnostics", emptyList(), footer = {
        Preference(name = "Start diagnostic test", description = "Records bounded reason codes for 20 minutes, without clipboard contents.", onClick = {
            ClipboardIssueDiagnostics.start()
            Toast.makeText(context, "Diagnostic session started", Toast.LENGTH_SHORT).show()
        })
        Preference(name = "Synthetic clipboard self-test",
            description = "Runs in memory without reading or changing your clipboard or editor.", onClick = {
                AlertDialog.Builder(context).setTitle("Synthetic clipboard self-test")
                    .setMessage("Checks Unicode, paste receipts and size limits using an isolated fake editor.")
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton("Run") { _, _ ->
                        scope.launch {
                            val results = withContext(Dispatchers.Default) {
                                runCatching { ClipboardSyntheticSelfTest.run() }.getOrNull()
                            }
                            val summary = results?.joinToString("\n") { (name, ok) ->
                                (if (ok) "Passed · " else "Failed · ") + name
                            } ?: "Self-test unavailable"
                            val activity = context.getActivity()
                            if (activity != null && !activity.isFinishing && !activity.isDestroyed)
                                AlertDialog.Builder(activity).setTitle("Self-test results").setMessage(summary)
                                    .setPositiveButton(android.R.string.ok, null).show()
                        }
                    }.show()
            })
        Preference(name = "Copy short test text", onClick = { copy(ClipboardIssueDiagnostics.fixture(false),false) })
        Preference(name = "Copy long test text", description = "Approximately 100,000 characters; Unicode and multiple lines.", onClick = { copy(ClipboardIssueDiagnostics.fixture(true),false) })
        Preference(name = "Screenshot diagnostic instructions", description = "Test screenshot discovery and compatible image paste.", onClick = {
            AlertDialog.Builder(context).setTitle("Screenshot diagnostic test")
                .setMessage("Switch to the test composer. Check automatic paste and Clipboard. Take a screenshot, reopen the keyboard, check image history and attempt image paste only if supported. Return here and copy the report.")
                .setPositiveButton(android.R.string.ok,null).show()
        })
        Preference(name = "Copy clipboard diagnostic report", description = "Reason codes and numeric metadata only.", onClick = {
            val activity = context.getActivity()
            if (activity == null || !SafeDiagnosticCopy.copy(activity, scope, ClipboardIssueDiagnostics.report()))
                Toast.makeText(context, "Clipboard copy failed", Toast.LENGTH_SHORT).show()
        })
        Preference(name = "Stop and clear diagnostic session", onClick = {
            ClipboardIssueDiagnostics.clear()
            Toast.makeText(context, "Diagnostic evidence cleared", Toast.LENGTH_SHORT).show()
        })
    })
}
