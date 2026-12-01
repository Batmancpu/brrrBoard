// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import android.app.ActivityManager
import android.app.KeyguardManager
import android.content.Context
import android.os.Build
import android.os.UserManager
import android.util.AtomicFile
import android.view.inputmethod.EditorInfo
import java.io.File
import java.io.FileOutputStream
import java.util.ArrayDeque
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Explicit, short-lived technical session. Only the marked local tryout may
 * emit keyboard events; import/startup events are content-free. No text,
 * key codes, coordinates, external app identifiers or exception messages.
 * Session survives the main process restarting; no backup or network.
 */
internal object SwipeTestSession {
    const val EDITOR_MARKER = "SWIPE_DIAGNOSTIC_TEST"
    private const val DURATION_MS = 15 * 60 * 1000L
    private const val RETENTION_MS = 24 * 60 * 60 * 1000L
    private const val MAX_EVENTS = 300
    private const val MAX_BYTES = 96 * 1024
    private val lock = Any()
    private val diskLock = Any()
    private val queue = ArrayDeque<String>()
    private val writer = Executors.newSingleThreadScheduledExecutor { task ->
        Thread(task, "swipe-test-writer").apply { isDaemon = true }
    }
    private val pending = AtomicBoolean(false)
    private val mutableActive = MutableStateFlow(false)
    val active = mutableActive.asStateFlow()
    @Volatile private var context: Context? = null
    @Volatile private var deadline = 0L
    @Volatile private var testEditor = false
    private var startMs = 0L
    private var dropped = 0
    private var stopped = false

    private fun unlocked(ctx: Context): Boolean {
        return runCatching {
            (Build.VERSION.SDK_INT < Build.VERSION_CODES.N ||
                ctx.getSystemService(UserManager::class.java)?.isUserUnlocked == true) &&
                ctx.getSystemService(KeyguardManager::class.java)?.isDeviceLocked != true
        }.getOrDefault(false)
    }

    private fun target(ctx: Context) = AtomicFile(File(ctx.noBackupFilesDir, "swipe_test_session.v1"))

    @Synchronized fun initialize(ctx: Context) {
        if (context != null || !unlocked(ctx)) return
        context = ctx.applicationContext
        runCatching {
            val file = target(ctx)
            val data = file.openRead().use { input ->
                val bytes = input.readNBytesBounded(MAX_BYTES)
                String(bytes, Charsets.UTF_8)
            }
            val lines = data.lineSequence().toList()
            val started = lines.getOrNull(0)?.toLongOrNull() ?: return@runCatching
            val end = lines.getOrNull(1)?.toLongOrNull() ?: return@runCatching
            val now = System.currentTimeMillis()
            if (now - started !in 0..RETENTION_MS || end != started + DURATION_MS) {
                file.delete()
                return@runCatching
            }
            synchronized(lock) {
                startMs = started
                deadline = end
                stopped = lines.getOrNull(2) != "active" || now >= end
                dropped = lines.getOrNull(3)?.toIntOrNull()?.coerceAtLeast(0) ?: 0
                lines.drop(4).filter { it.isNotBlank() }.takeLast(MAX_EVENTS).forEach(queue::addLast)
                mutableActive.value = !stopped
            }
            if (mutableActive.value) {
                event("process_reopened")
                recordExitReasons(ctx, started)
                scheduleExpiry()
            }
        }
    }

    fun start(ctx: Context): Boolean {
        if (!unlocked(ctx)) return false
        initialize(ctx)
        synchronized(lock) {
            startMs = System.currentTimeMillis()
            deadline = startMs + DURATION_MS
            stopped = false
            dropped = 0
            queue.clear()
            mutableActive.value = true
            addLocked("test_started", "")
        }
        if (!flush()) {
            discard()
            return false
        }
        scheduleExpiry()
        return true
    }

    private fun scheduleExpiry() {
        val expected = deadline
        writer.schedule({
            if (deadline == expected && mutableActive.value) stop("time_limit")
        }, (expected - System.currentTimeMillis()).coerceAtLeast(1), TimeUnit.MILLISECONDS)
    }

    fun stop(reason: String = "user_stopped") {
        synchronized(lock) {
            if (!mutableActive.value) return
            addLocked("test_stopped", if (reason == "time_limit") "time_limit" else "user_stopped")
            stopped = true
            testEditor = false
            mutableActive.value = false
        }
        flush()
    }

    fun discard() {
        synchronized(lock) {
            stopped = true
            testEditor = false
            mutableActive.value = false
            startMs = 0L
            deadline = 0L
            queue.clear()
            dropped = 0
        }
        synchronized(diskLock) { context?.let { runCatching { target(it).delete() } } }
    }

    @JvmStatic fun setTestEditor(ctx: Context, editor: EditorInfo?) {
        // Only the app's dedicated test field, never arbitrary editors.
        testEditor = mutableActive.value && unlocked(ctx) && editor != null && editor.packageName == ctx.packageName &&
            editor.privateImeOptions.orEmpty().split(',').contains(ctx.packageName + "." + EDITOR_MARKER)
        if (testEditor) event("tryout_opened")
    }

    @JvmStatic fun leaveTestEditor() {
        if (testEditor) event("tryout_closed")
        testEditor = false
    }

    @JvmStatic fun isKeyboardRecording(): Boolean = testEditor && mutableActive.value && System.currentTimeMillis() < deadline

    @JvmStatic fun isRecording(): Boolean = mutableActive.value && System.currentTimeMillis() < deadline

    @JvmStatic fun keyboardEvent(kind: String, detail: String) {
        if (!isKeyboardRecording()) return
        event(kind, detail)
    }

    @JvmStatic fun event(kind: String, detail: String = "") {
        if (!mutableActive.value || System.currentTimeMillis() >= deadline) return
        synchronized(lock) {
            if (!mutableActive.value || System.currentTimeMillis() >= deadline) return
            addLocked(kind, detail)
        }
        if (pending.compareAndSet(false, true)) writer.schedule({
            pending.set(false)
            flush()
        }, 350, TimeUnit.MILLISECONDS)
    }

    private fun addLocked(kind: String, detail: String) {
        // All callers supply fixed technical labels, counts or sanitized
        // exception types; no error messages, URI or input fields are accepted.
        val label = kind.replace(Regex("[^A-Za-z0-9_]"), "_").take(64)
        val safe = detail.replace(Regex("[^A-Za-z0-9_ .:;=,{}()$-]"), "_").take(240)
        if (queue.size >= MAX_EVENTS) { queue.removeFirst(); dropped++ }
        queue.addLast("+" + (System.currentTimeMillis() - startMs).coerceAtLeast(0) + "ms " + label +
            if (safe.isEmpty()) "" else " " + safe)
    }

    /** Synchronous durable checkpoint, invoked from importer I/O or before restart. */
    @JvmStatic fun flush(): Boolean {
        val ctx = context ?: return false
        if (!unlocked(ctx)) return false
        synchronized(diskLock) {
            val data = synchronized(lock) {
                if (startMs == 0L) return false
                listOf(startMs.toString(), deadline.toString(), if (stopped) "stopped" else "active",
                    dropped.toString()).joinToString("\n") + "\n" + queue.joinToString("\n")
            }.toByteArray(Charsets.UTF_8)
            if (data.size > MAX_BYTES) return false
            return runCatching {
                val file = target(ctx)
                var out: FileOutputStream? = null
                try {
                    val stream = file.startWrite()
                    out = stream
                    stream.write(data)
                    file.finishWrite(stream)
                    out = null
                } finally { out?.let(file::failWrite) }
            }.isSuccess
        }
    }

    @JvmStatic fun failure(kind: String, error: Throwable) {
        if (!mutableActive.value) return
        event(kind, error.javaClass.name)
        var cause: Throwable? = error
        repeat(3) {
            val current = cause ?: return@repeat
            event("exception_type", current.javaClass.name)
            current.stackTrace.take(12).forEach { frame ->
                event("stack_frame", frame.className + "." + frame.methodName + ":" + frame.lineNumber)
            }
            cause = current.cause
        }
        flush()
    }

    private fun recordExitReasons(ctx: Context, started: Long) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        runCatching {
            ctx.getSystemService(ActivityManager::class.java)
                ?.getHistoricalProcessExitReasons(ctx.packageName, 0, 8)
                ?.filter { it.timestamp >= started && it.processName == ctx.packageName }
                ?.forEach { event("previous_process_exit", "reason=" + it.reason + " status=" + it.status) }
        }
    }

    fun hasReport(): Boolean = synchronized(lock) { startMs != 0L }

    fun report(): String = synchronized(lock) {
        if (startMs == 0L) return@synchronized "No swipe test session recorded."
        "swipe_test_session_v1 state=" + (if (mutableActive.value) "recording" else "stopped") +
            " dropped_events=" + dropped + "\n" + queue.joinToString("\n")
    }

    private fun java.io.InputStream.readNBytesBounded(limit: Int): ByteArray {
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(4096)
        while (output.size() < limit) {
            val n = read(buffer, 0, minOf(buffer.size, limit - output.size()))
            if (n <= 0) break
            output.write(buffer, 0, n)
        }
        return output.toByteArray()
    }
}
