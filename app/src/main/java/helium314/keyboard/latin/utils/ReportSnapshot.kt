// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/** One user-requested, process-local report. Handles carry no report data. */
internal data class ReportSnapshot(val text: String, val created: Long, val complete: Boolean) {
    companion object {
        fun prepare(context: Context, blurSnapshot: String): ReportSnapshot {
            val started = SystemClock.elapsedRealtime()
            val raw = TransitionDiagnostics.reportText(context, blurSnapshot).replace("\r\n", "\n").replace('\r', '\n')
            // Older capability sections include a device model. Keep only coarse
            // platform capabilities in the public snapshot.
            val coarse = raw.lineSequence().joinToString("\n") { line ->
                if (line.startsWith("android_api=")) line.substringBefore(" manufacturer=")
                    .substringBefore(" model=") else if (line.startsWith("input_frame_visible="))
                    line.replace(Regex("input_frame_bounds_in_window=-?[0-9]+,-?[0-9]+,([0-9]+),([0-9]+)")) {
                        "input_frame_size=${it.groupValues[1]}x${it.groupValues[2]}"
                    } else line
            }
            val formatted = DiagnosticExportFormat.groupCounters(coarse.replaceFirst(
                "brrBoard diagnostic report v4",
                "brrBoard diagnostic report v5\n" + PredictionTrace.summary()))
            val complete = !Regex("(?m)^[a-z_]+=(timed_out|unavailable|invalid)$").containsMatchIn(formatted)
            val body = formatted.trimEnd() + "\nreport_schema=5\nreport_complete=$complete\n"
            // Count the body before the final marker, avoiding a self-referential length.
            val text = body + "report_body_utf8_bytes=${body.toByteArray(Charsets.UTF_8).size}\nEND BRRBOARD REPORT\n"
            return ReportSnapshot(text, started, complete)
        }
    }
}

internal object ReportSnapshots {
    sealed interface State {
        data object Empty : State
        data object Preparing : State
        data object Failed : State
        data class Ready(val handle: String, val snapshot: ReportSnapshot) : State
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mutable = MutableStateFlow<State>(State.Empty)
    val state = mutable.asStateFlow()
    private var job: Job? = null
    private var epoch = 0L
    private const val TTL = 15 * 60 * 1000L
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val expire = Runnable { clear() }
    @Synchronized fun resolve(handle: String?): ReportSnapshot? {
        val ready = mutable.value as? State.Ready ?: return null
        return ready.snapshot.takeIf {
            ready.handle == handle && SystemClock.elapsedRealtime() - it.created in 0 until TTL
        }
    }
    fun prepare(context: Context, refresh: Boolean = false) {
        if (!refresh && mutable.value != State.Empty) return
        if (helium314.keyboard.compat.isDeviceLocked(context)) { clear(); return }
        clear()
        val generation = epoch
        mutable.value = State.Preparing
        val app = context.applicationContext
        job = scope.launch {
            val report = try {
                // Capture view-owned state on the main thread before IO collection.
                val blur = runCatching { helium314.keyboard.latin.FrostedGlassHelper.blurDiagnostics(app) }
                    .getOrElse { "blur_diagnostics=unavailable" }
                withTimeoutOrNull(15_000) { withContext(Dispatchers.IO) { ReportSnapshot.prepare(app, blur) } }
            } catch (e: CancellationException) { throw e }
              catch (_: Exception) { null }
            if (generation == epoch) {
                mutable.value = if (report == null) State.Failed
                    else State.Ready(UUID.randomUUID().toString(), report)
                if (report != null) handler.postDelayed(expire, TTL)
                job = null
            }
        }
    }
    fun clear() {
        handler.removeCallbacks(expire)
        epoch++
        job?.cancel()
        job = null
        mutable.value = State.Empty
    }
}
