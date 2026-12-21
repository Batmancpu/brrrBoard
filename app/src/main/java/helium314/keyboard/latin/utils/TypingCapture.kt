// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import android.os.Handler
import android.os.Looper
import android.os.SystemClock

/** Explicit, bounded, content-free observation of the next eligible editor. */
object TypingCapture {
    private const val DURATION = 120_000L
    private val handler = Handler(Looper.getMainLooper())
    private var deadline = 0L
    private var sampled = false
    private var frozen = false
    private val counts = IntArray(PredictionDiagnostics.Delivery.values().size)
    private val timeout = Runnable { freeze() }
    @JvmStatic @Synchronized fun arm() {
        clear()
        deadline = SystemClock.elapsedRealtime() + DURATION
        handler.postDelayed(timeout, DURATION)
    }
    @JvmStatic @Synchronized fun editor(eligible: Boolean, ownSettings: Boolean, privateEditor: Boolean) {
        if (privateEditor) { clear(); return }
        if (active() && eligible && !ownSettings) sampled = true
    }
    @JvmStatic @Synchronized fun event(event: PredictionDiagnostics.Delivery) {
        if (active() && sampled && counts[event.ordinal] < 10000) counts[event.ordinal]++
    }
    @JvmStatic @Synchronized fun active(): Boolean =
        deadline > SystemClock.elapsedRealtime() && !frozen
    @JvmStatic @Synchronized fun freeze() {
        if (deadline != 0L) frozen = true
        handler.removeCallbacks(timeout)
    }
    @JvmStatic @Synchronized fun clear() {
        handler.removeCallbacks(timeout)
        deadline = 0; sampled = false; frozen = false
        counts.fill(0)
    }
    @JvmStatic @Synchronized fun report(): String = buildString {
        append("typing_capture=")
        append(if (deadline == 0L) "not_armed" else if (active()) "active"
            else if (sampled) "sample_frozen" else "no_eligible_sample")
        append('\n')
        if (sampled) PredictionDiagnostics.Delivery.values().forEach {
            if (counts[it.ordinal] > 0) append("capture_${it.name}=${counts[it.ordinal]}\n")
        }
    }
}
