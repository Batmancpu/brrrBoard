// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.widget.Toast
import helium314.keyboard.latin.ClipboardTextCapacity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Generate reports only on request. Cancellation never changes the clipboard. */
internal object DiagnosticReportPresenter {
    fun show(context: Context, scope: CoroutineScope) {
        var current = context
        while (current is ContextWrapper && current !is Activity) current = current.baseContext
        val activity = current as? Activity ?: return
        if (activity.isFinishing || activity.isDestroyed) return
        val progress = AlertDialog.Builder(activity)
            .setTitle("Preparing diagnostics")
            .setMessage("Collecting local, content-free information. Copying replaces the system clipboard, including any recovery link.")
            .setNegativeButton("Cancel", null).show()
        fun offerExport() {
            AlertDialog.Builder(activity).setTitle("Export diagnostics")
                .setMessage("Choose a file destination to export the complete report.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Export report") { _, _ ->
                    activity.startActivity(Intent(activity, DiagnosticExportActivity::class.java))
                }.show()
        }
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                val report = withTimeoutOrNull(15_000) {
                    withContext(Dispatchers.IO) { TransitionDiagnostics.reportText(activity.applicationContext) }
                }
                ensureActive()
                if (activity.isFinishing || activity.isDestroyed) return@launch
                progress.setOnDismissListener(null)
                progress.dismiss()
                if (report == null) {
                    Toast.makeText(activity, "Diagnostics timed out", Toast.LENGTH_SHORT).show()
                } else if (requiresExport(report)) {
                    offerExport()
                } else if (!SafeDiagnosticCopy.copy(activity, scope, report)) {
                    offerExport()
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                if (!activity.isFinishing && !activity.isDestroyed)
                    Toast.makeText(activity, "Diagnostics unavailable", Toast.LENGTH_SHORT).show()
            } finally {
                progress.setOnDismissListener(null)
                if (progress.isShowing) progress.dismiss()
            }
        }
        progress.setOnDismissListener { job.cancel() }
        job.start()
    }

    internal fun requiresExport(report: String): Boolean =
        !ClipboardTextCapacity.accepts(DiagnosticExportFormat.groupCounters(report))
}
