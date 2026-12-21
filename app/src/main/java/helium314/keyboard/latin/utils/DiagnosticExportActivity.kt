// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import android.content.ContentResolver
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import helium314.keyboard.latin.R
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect

/** A single write survives configuration changes. Nothing is restored after process death. */
class DiagnosticSaveViewModel : ViewModel() {
    enum class State { IDLE, SAVING, SAVED, FAILED }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mutable = MutableStateFlow(State.IDLE)
    val state = mutable.asStateFlow()

    fun save(resolver: ContentResolver, uri: Uri, handle: String?) {
        if (mutable.value != State.IDLE) return
        val snapshot = ReportSnapshots.resolve(handle) ?: run { mutable.value = State.FAILED; return }
        mutable.value = State.SAVING
        scope.launch {
            val success = try {
                withContext(Dispatchers.IO) {
                    val active = currentCoroutineContext()
                    DiagnosticDocumentWriter.write(snapshot.text,
                        open = { resolver.openOutputStream(uri, "wt") },
                        checkActive = {
                            active.ensureActive()
                            check(ReportSnapshots.resolve(handle) != null) { "Report expired" }
                        })
                }
            } catch (e: CancellationException) { throw e }
              catch (_: Exception) { false }
            mutable.value = if (success) State.SAVED else State.FAILED
        }
    }
    override fun onCleared() { scope.cancel() }
}

/** Save exactly the selected snapshot. A lost handle requires explicit regeneration. */
class DiagnosticExportActivity : ComponentActivity() {
    private val model by lazy { ViewModelProvider(this)[DiagnosticSaveViewModel::class.java] }
    private val observer = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val create = registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri == null) finish()
        else model.save(applicationContext.contentResolver, uri, intent.getStringExtra(HANDLE))
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (model.state.value == DiagnosticSaveViewModel.State.IDLE &&
                ReportSnapshots.resolve(intent.getStringExtra(HANDLE)) == null) {
            Toast.makeText(this, R.string.report_save_expired, Toast.LENGTH_LONG).show()
            finish()
            return
        }
        observer.launch {
            model.state.collect { state ->
                if (state == DiagnosticSaveViewModel.State.SAVED || state == DiagnosticSaveViewModel.State.FAILED) {
                    Toast.makeText(this@DiagnosticExportActivity, if (state == DiagnosticSaveViewModel.State.SAVED)
                        R.string.report_saved else R.string.report_save_failed, Toast.LENGTH_LONG).show()
                    finish()
                }
            }
        }
        if (savedInstanceState == null && model.state.value == DiagnosticSaveViewModel.State.IDLE)
            create.launch("brrBoard-diagnostics.txt")
    }
    override fun onDestroy() {
        if (isFinishing && model.state.value == DiagnosticSaveViewModel.State.SAVING)
            Toast.makeText(this, R.string.report_save_failed, Toast.LENGTH_LONG).show()
        observer.cancel()
        super.onDestroy()
    }
    companion object { internal const val HANDLE = "report_handle" }
}
