// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.os.SystemClock
import android.os.Build
import java.util.ArrayDeque

/** Opt-in, process-local, fixed-duration diagnostic evidence. No content-bearing parameters. */
object ClipboardIssueDiagnostics {
    enum class Reason {
        SESSION_STARTED, COPY_CALLBACK_RECEIVED, PRIMARY_CLIP_UNAVAILABLE, EDITOR_RECONCILIATION,
        TEXT_SIZE_ACCEPTED, TEXT_SIZE_UNSUPPORTED, CLIP_MARKED_SENSITIVE, PRIVACY_FILTER_REJECTED,
        UNSUPPORTED_CLIP_FORMAT, HISTORY_INSERT_SUCCESS, HISTORY_INSERT_FAILED, DATABASE_UNAVAILABLE,
        PAYLOAD_READ_FAILED, TEXT_VAULT_UNAVAILABLE, SUGGESTION_ELIGIBLE, SUGGESTION_EXPIRED,
        SUGGESTION_DISMISSED, EDITOR_UNSUPPORTED, EDITOR_BOUNDARY_UNVERIFIED, SNIPPET_CADENCE_BLOCKED,
        SNIPPET_SAVE_TAPPED, SNIPPET_ACTION_BLOCKED, SNIPPET_SAVE_REJECTED,
        SNIPPET_SAVE_SOURCE_INVALID, SNIPPET_SAVE_PIN_FAILED, SNIPPET_SAVE_STORE_FAILED,
        SNIPPET_SAVE_VERIFIED, SNIPPET_STORE_READ_FAILED, SNIPPET_STORE_WRITE_FAILED,
        SNIPPET_STORE_READBACK_FAILED, SNIPPET_NO_MATCHING_RULE, SNIPPET_PAYLOAD_INVALID,
        SNIPPET_EDITOR_PRIVATE, SNIPPET_EDITOR_TYPE_BLOCKED, SNIPPET_PRESENTED,
        SNIPPET_VALIDATION_PENDING, SNIPPET_PASTE_STALE,
        NATIVE_PROVIDER_OWNS_STRIP, SCREENSHOT_OBSERVER_REGISTERED, SCREENSHOT_OBSERVER_FAILED,
        SCREENSHOT_DISCOVERED, SCREENSHOT_ACCESS_PARTIAL, SCREENSHOT_PERMISSION_DENIED,
        SCREENSHOT_FOLDER_UNAVAILABLE, SCREENSHOT_PENDING, SCREENSHOT_OUTSIDE_WINDOW,
        SCREENSHOT_DUPLICATE, IMAGE_TEMPORARILY_UNREADABLE, IMAGE_RETRY_SCHEDULED,
        IMAGE_SIZE_UNSUPPORTED, IMAGE_STORAGE_SUCCESS, IMAGE_STORAGE_FAILED, IMAGE_PAYLOAD_MISSING,
        IMAGE_THUMBNAIL_FAILED, IMAGE_DESTINATION_UNSUPPORTED, IMAGE_URI_GRANT_FAILED,
        PASTE_COMMIT_ACCEPTED, PASTE_RECEIPT_VERIFIED, PASTE_CONFIRMED, PASTE_PARTIAL, PASTE_DELIVERY_AMBIGUOUS, PASTE_FAILED
    }
    private data class Event(val time: Long, val reason: Reason, val first: Int, val second: Int)
    private const val MAX_EVENTS = 256
    private const val LIFETIME = 20 * 60 * 1000L
    private val events = ArrayDeque<Event>()
    private var started = 0L
    private var active = false
    private val expiryHandler by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }
    private val expiry = Runnable { clear() }
    @JvmStatic @Synchronized fun start() {
        events.clear()
        started = SystemClock.elapsedRealtime()
        active = true
        expiryHandler.removeCallbacks(expiry)
        expiryHandler.postDelayed(expiry,LIFETIME)
        record(Reason.SESSION_STARTED)
    }
    @JvmStatic @Synchronized fun clear() {
        if (active) expiryHandler.removeCallbacks(expiry)
        events.clear()
        active = false
        started = 0L
    }
    private fun valid(now: Long): Boolean {
        if (active && now - started in 0L until LIFETIME) return true
        clear()
        return false
    }
    @JvmStatic @Synchronized fun isActive(): Boolean = valid(SystemClock.elapsedRealtime())
    @JvmStatic @JvmOverloads @Synchronized fun record(reason: Reason, first: Int = -1, second: Int = -1) {
        if (!active) return
        val now = SystemClock.elapsedRealtime()
        if (!valid(now)) return
        if (events.size >= MAX_EVENTS) events.removeFirst()
        events.addLast(Event(now-started, reason, first.coerceAtLeast(-1), second.coerceAtLeast(-1)))
    }
    @JvmStatic @Synchronized fun report(): String {
        if (!valid(SystemClock.elapsedRealtime())) return "Clipboard diagnostic session inactive or expired."
        return buildString {
            appendLine("brrBoard clipboard diagnostics")
            appendLine("version=" + BuildConfig.VERSION_NAME + " api=" + Build.VERSION.SDK_INT)
            appendLine("content-free; elapsed_ms reason numeric_metadata")
            events.forEach { appendLine(it.time.toString() + " " + it.reason.name + " " + it.first + " " + it.second) }
        }
    }
    fun fixture(long: Boolean): String {
        val line = "Synthetic clipboard test: Markdown **bold**, code, नमस्ते, 🙂, e\u0301, tabs\t and lines.\r\n"
        return if (long) line.repeat((100000 + line.length - 1) / line.length) else line
    }
}