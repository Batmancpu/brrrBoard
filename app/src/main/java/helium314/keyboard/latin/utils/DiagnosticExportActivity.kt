// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.*
import helium314.keyboard.latin.R

/** Save exactly the snapshot selected in Settings. A lost handle requires explicit regeneration. */
class DiagnosticExportActivity : ComponentActivity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val create = registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri == null) finish()
        else {
            val snapshot = ReportSnapshots.resolve(intent.getStringExtra(HANDLE))
            if (snapshot == null) {
                Toast.makeText(this, R.string.report_save_expired, Toast.LENGTH_LONG).show()
                finish()
            } else scope.launch {
                val saved = try {
                    withContext(Dispatchers.IO) {
                        val active = currentCoroutineContext()
                        DiagnosticDocumentWriter.write(snapshot.text,
                            open = { contentResolver.openOutputStream(uri, "wt") },
                            checkActive = { active.ensureActive() })
                    }
                } catch (e: CancellationException) { throw e }
                  catch (_: Exception) { false }
                Toast.makeText(this@DiagnosticExportActivity, if (saved) R.string.report_saved
                    else R.string.report_save_failed, Toast.LENGTH_LONG).show()
                finish()
            }
        }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (ReportSnapshots.resolve(intent.getStringExtra(HANDLE)) == null) {
            Toast.makeText(this, R.string.report_save_expired, Toast.LENGTH_LONG).show()
            finish()
        } else if (savedInstanceState == null) create.launch("brrBoard-diagnostics.txt")
    }
    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
    companion object { internal const val HANDLE = "report_handle" }
}
