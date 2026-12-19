// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import helium314.keyboard.latin.ClipboardIssueDiagnostics
import helium314.keyboard.latin.utils.TransitionDiagnostics
import helium314.keyboard.settings.SearchSettingsScreen
import helium314.keyboard.settings.preferences.Preference

@Composable
fun ClipboardIssueDiagnosticsScreen(onClickBack: () -> Unit) {
    val context = LocalContext.current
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
        Preference(name = "Copy short test text", onClick = { copy(ClipboardIssueDiagnostics.fixture(false),false) })
        Preference(name = "Copy long test text", description = "Approximately 100,000 characters; Unicode and multiple lines.", onClick = { copy(ClipboardIssueDiagnostics.fixture(true),false) })
        Preference(name = "Screenshot diagnostic instructions", description = "Test screenshot discovery and compatible image paste.", onClick = {
            AlertDialog.Builder(context).setTitle("Screenshot diagnostic test")
                .setMessage("Switch to the test composer. Check automatic paste and Clipboard. Take a screenshot, reopen the keyboard, check image history and attempt image paste only if supported. Return here and copy the report.")
                .setPositiveButton(android.R.string.ok,null).show()
        })
        Preference(name = "Copy clipboard diagnostic report", description = "Reason codes and numeric metadata only; marked sensitive.", onClick = { copy(ClipboardIssueDiagnostics.report(),true) })
        Preference(name = "Stop and clear diagnostic session", onClick = {
            ClipboardIssueDiagnostics.clear()
            Toast.makeText(context, "Diagnostic evidence cleared", Toast.LENGTH_SHORT).show()
        })
    })
}
