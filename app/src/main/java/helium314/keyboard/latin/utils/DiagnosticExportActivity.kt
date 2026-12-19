// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import android.app.AlertDialog
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Explicit system document export. No network permission or background upload. */
class DiagnosticExportActivity : ComponentActivity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val create = registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri == null) {
            finish()
        } else {
            val progress = AlertDialog.Builder(this).setTitle("Exporting diagnostics")
                .setNegativeButton("Cancel", null).show()
            val job = scope.launch {
                try {
                    val saved = withTimeoutOrNull(15_000) {
                        withContext(Dispatchers.IO) {
                            val report = DiagnosticExportFormat.groupCounters(
                                TransitionDiagnostics.reportText(applicationContext))
                            coroutineContext.ensureActive()
                            val output = contentResolver.openOutputStream(uri, "wt")
                                ?: return@withContext false
                            output.bufferedWriter(Charsets.UTF_8).use { writer ->
                                var offset = 0
                                while (offset < report.length) {
                                    coroutineContext.ensureActive()
                                    val end = minOf(offset + 8192, report.length)
                                    writer.write(report, offset, end - offset)
                                    offset = end
                                }
                            }
                            true
                        }
                    } == true
                    Toast.makeText(this@DiagnosticExportActivity,
                        if (saved) "Diagnostics exported" else "Diagnostics export timed out",
                        Toast.LENGTH_SHORT).show()
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    Toast.makeText(this@DiagnosticExportActivity, "Diagnostics export failed", Toast.LENGTH_SHORT).show()
                } finally {
                    progress.setOnDismissListener(null)
                    if (progress.isShowing) progress.dismiss()
                    finish()
                }
            }
            progress.setOnDismissListener { job.cancel() }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) create.launch("brrBoard-diagnostics.txt")
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
