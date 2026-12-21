// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import helium314.keyboard.latin.database.ClipboardDao
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Settings owns the generated text. Clipboard labels are never treated as authority. */
internal object SafeDiagnosticCopy {
    fun copy(context: Context, scope: CoroutineScope, report: String): Boolean {
        val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return false
        val publicReport = DiagnosticExportFormat.groupCounters(report)
        if (!helium314.keyboard.latin.ClipboardTextCapacity.accepts(publicReport)) return false
        DiagnosticClipboardGuard.mark(publicReport)
        val copied = runCatching {
            clipboard.setPrimaryClip(ClipData.newPlainText("brrBoard support summary", publicReport))
        }.isSuccess
        if (!copied) { DiagnosticClipboardGuard.clear(); return false }
        // Saving is an explicit action when no eligible live editor is available.
        AlertDialog.Builder(context)
            .setTitle("Report copied")
            .setMessage("The report is on the system clipboard. You can also save it in brrBoard Clipboard history if history is enabled.")
            .setNegativeButton("Done", null)
            .setPositiveButton("Save to history") { _, _ ->
                val admission = ClipboardDao.reportAdmissionToken()
                val timestamp = System.currentTimeMillis()
                scope.launch {
                    val result = withContext(Dispatchers.IO) {
                        runCatching {
                            ClipboardDao.getInstance(context.applicationContext)
                                ?.saveDiagnosticReport(publicReport, timestamp, admission)
                                ?: ClipboardDao.ReportSave.FAILED
                        }.getOrDefault(ClipboardDao.ReportSave.FAILED)
                    }
                    val message = when (result) {
                        ClipboardDao.ReportSave.INSERTED, ClipboardDao.ReportSave.PROMOTED,
                        ClipboardDao.ReportSave.UNCHANGED -> "Report saved to history"
                        ClipboardDao.ReportSave.BLOCKED -> "History save is unavailable for this report or privacy setting"
                        ClipboardDao.ReportSave.FAILED -> "Report could not be saved to history"
                    }
                    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                }
            }.show()
        return true
    }
}
