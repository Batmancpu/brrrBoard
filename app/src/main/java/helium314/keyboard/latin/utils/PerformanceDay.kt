// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import java.util.TreeMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLongArray
import org.json.JSONArray

/** Main process only. Hourly encrypted aggregate; no app, field, input, audio or per-event history.
 * Samples at lifecycle/voice boundaries and once per visible minute. No hidden periodic wakeups.
 * Process CPU includes concurrent work; hourly attribution across sparse samples is approximate.
 */
object PerformanceDay {
    private const val PERIOD = 60_000L
    private const val FIELDS = 25
    private val vault = PerformanceVault("day", 32_768)
    private val worker = Executors.newSingleThreadExecutor { r ->
        Thread({ Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND); r.run() },
            "brrBoard-performance-day").apply { isDaemon = true }
    }
    private val main = Handler(Looper.getMainLooper())
    private val pending = AtomicBoolean(false)
    private val forceSave = AtomicBoolean(false)
    private val counters = AtomicLongArray(FIELDS)
    private val dispatchHistogram = KeyDispatchHistogram()
    private val rows = TreeMap<Long, LongArray>()
    @Volatile private var app: Context? = null
    @Volatile private var visible = false
    private var loaded = false // worker only
    private var unavailable = false
    private var lastWall = -1L
    private var lastElapsed = -1L
    private var lastCpu = -1L
    private var lastVisible = false
    private var lastSave = -PERIOD
    private val tick = object : Runnable {
        override fun run() {
            if (!visible) return
            checkpoint(false)
            main.postDelayed(this, PERIOD)
        }
    }
    @JvmStatic fun start(context: Context) {
        app = context.applicationContext
        checkpoint(false)
    }
    @JvmStatic fun visibility(shown: Boolean) {
        visible = shown
        main.removeCallbacks(tick)
        checkpoint(!shown)
        if (shown) main.postDelayed(tick, PERIOD)
    }
    @JvmStatic fun stop() = visibility(false)

    /** Existing eligible letter-key latency sampling only. No text, identity, IPC or disk on key. */
    @JvmStatic fun keyTransaction(durationNs: Long) {
        if (durationNs !in 0..10_000_000_000L) return
        dispatchHistogram.record(durationNs)
        counters.incrementAndGet(4)
        counters.addAndGet(5, durationNs / 1_000)
        if (durationNs > 8_000_000L) counters.incrementAndGet(6)
        if (durationNs > 16_000_000L) counters.incrementAndGet(7)
        if (durationNs > 32_000_000L) counters.incrementAndGet(8)
    }
    internal fun voiceLoad(ms: Long) { counters.incrementAndGet(9); counters.addAndGet(10, ms.coerceIn(0, 600_000)); checkpoint(false) }
    internal fun voiceReuse() { counters.incrementAndGet(11) }
    internal fun voiceDecode(ms: Long) { counters.incrementAndGet(12); counters.addAndGet(13, ms.coerceIn(0, 600_000)); checkpoint(false) }
    internal fun voicePurge(reason: String) {
        val index = when (reason) {
            "call" -> 15; "screen" -> 16; "memory" -> 17; "editor" -> 18
            "idle" -> 14; else -> 19
        }
        counters.incrementAndGet(index)
        checkpoint(false)
    }
    internal fun voiceIdleLease(timeout: Long) {
        counters.incrementAndGet(when (timeout) { 0L -> 21; 20_000L -> 22; 150_000L -> 24; else -> 23 })
        checkpoint(false)
    }
    internal fun voiceReleaseFailure() { counters.incrementAndGet(20); checkpoint(false) }
    private fun checkpoint(force: Boolean) {
        val context = app ?: return
        if (force) forceSave.set(true)
        if (!pending.compareAndSet(false, true)) return
        worker.execute {
            try { sample(context, forceSave.getAndSet(false)) }
            catch (_: Exception) { /* diagnostics never block typing */ }
            finally {
                pending.set(false)
                if (forceSave.get()) checkpoint(false)
            }
        }
    }
    private fun load(context: Context) {
        if (loaded) return
        try {
            vault.read(context)?.let { bytes ->
                try {
                    val json = JSONArray(bytes.toString(Charsets.UTF_8))
                    require(json.length() <= PerformanceWindow.HOURS)
                    for (i in 0 until json.length()) {
                        val row = json.getJSONArray(i)
                        require(row.length() == FIELDS + 1)
                        val key = row.getLong(0)
                        require(key >= 0)
                        rows[key] = LongArray(FIELDS) { field -> row.getLong(field + 1).also { require(it in 0..1_000_000_000_000L) } }
                    }
                } finally { bytes.fill(0) }
            }
        } catch (_: Exception) { unavailable = true; rows.clear() }
        loaded = true
    }
    private fun sample(context: Context, force: Boolean) {
        val wall = System.currentTimeMillis()
        val elapsed = SystemClock.elapsedRealtime()
        val cpu = Process.getElapsedCpuTime()
        val current = PerformanceWindow.bucket(wall)
        if (!vault.available(context)) {
            lastWall = -1; lastElapsed = -1; lastCpu = -1
            for (i in 4 until FIELDS) counters.set(i, 0)
            return
        }
        load(context)
        if (unavailable) return
        rows.keys.removeAll { !PerformanceWindow.inWindow(it, current) }
        if (lastWall >= 0 && PerformanceWindow.validInterval(wall - lastWall, elapsed - lastElapsed,
                cpu - lastCpu, Runtime.getRuntime().availableProcessors())) {
            var from = maxOf(lastWall, (current - PerformanceWindow.HOURS + 1) * PerformanceWindow.HOUR_MS)
            while (from < wall) {
                val bucket = PerformanceWindow.bucket(from)
                val until = minOf(wall, (bucket + 1) * PerformanceWindow.HOUR_MS)
                val length = until - from
                val row = rows.getOrPut(bucket) { LongArray(FIELDS) }
                val used = PerformanceWindow.apportioned(cpu - lastCpu, from - lastWall, length, wall - lastWall)
                row[0] += length; row[1] += used
                if (lastVisible) { row[2] += length; row[3] += used }
                from = until
            }
        }
        lastWall = wall; lastElapsed = elapsed; lastCpu = cpu; lastVisible = visible
        val row = rows.getOrPut(current) { LongArray(FIELDS) }
        for (i in 4 until FIELDS) row[i] += counters.getAndSet(i, 0)
        if (force || elapsed - lastSave >= PERIOD) {
            val json = JSONArray()
            for ((key, values) in rows) {
                val item = JSONArray().put(key)
                values.forEach { item.put(it) }
                json.put(item)
            }
            val bytes = json.toString().toByteArray(Charsets.UTF_8)
            try { vault.write(context, bytes); lastSave = elapsed }
            catch (_: Exception) { /* retain last authenticated checkpoint */ }
            finally { bytes.fill(0) }
        }
    }
    /** Called off main by the explicit copy action. No package keys or timestamps exported. */
    fun report(context: Context): String {
        // Legacy synchronous copy callers must not wait for encrypted IO on the UI looper.
        if (Looper.myLooper() == Looper.getMainLooper())
            return "Open Report an issue in Settings for the asynchronous history."
        return try {
        worker.submit<String> {
            val c = context.applicationContext
            if (!vault.available(c)) return@submit "Performance history unavailable while locked."
            sample(c, true)
            if (unavailable) return@submit "Performance history could not be authenticated."
            val current = PerformanceWindow.bucket(System.currentTimeMillis())
            val total = LongArray(FIELDS)
            for (row in rows.values) for (i in total.indices) total[i] += row[i]
            fun percent(cpu: Long, wall: Long): String =
                if (wall <= 0) "unavailable" else String.format(java.util.Locale.ROOT, "%.2f", cpu * 100.0 / wall)
            buildString {
                appendLine("brrBoard performance day v1 — rolling 24 hourly buckets")
                appendLine("Main process only; CPU-ms summed across threads. 100% = one fully used core, not device-wide CPU or big/little placement.")
                appendLine("Coverage is sampled process lifetime; missing intervals are unknown. Hour attribution estimated across sample gaps.")
                appendLine("observed_ms="+total[0]+" cpu_ms="+total[1]+" mean_one_core_pct="+percent(total[1],total[0]))
                appendLine("visible_ms="+total[2]+" visible_cpu_ms="+total[3]+" hidden_observed_ms="+(total[0]-total[2])+" hidden_cpu_ms="+(total[1]-total[3]))
                appendLine("eligible_key_samples="+total[4]+" mean_key_dispatch_us="+(if (total[4] > 0) total[5]/total[4] else -1)+" over8ms="+total[6]+" over16ms="+total[7]+" over32ms="+total[8])
                append(dispatchHistogram.report())
                appendLine("asr_loads="+total[9]+" load_wall_ms="+total[10]+" reuse_hits="+total[11]+" decodes="+total[12]+" decode_wall_ms="+total[13])
                appendLine("asr_releases idle="+total[14]+" call="+total[15]+" screen="+total[16]+" pressure="+total[17]+" app_switch="+total[18]+" other="+total[19]+" failed="+total[20])
                appendLine("asr_idle_lease_decisions immediate="+total[21]+" short20s="+total[22]+" default90s="+total[23]+" repeated150s="+total[24])
                appendLine("Voice policy: idle 20/90/150s; call/screen/pressure/app switch request release after active session. ASR inference threads unchanged (2).")
                appendLine("Hour age | observed ms | CPU ms | visible CPU ms | loads | reuses | decodes")
                for ((key, row) in rows.descendingMap())
                    appendLine((current-key).toString()+" | "+row[0]+" | "+row[1]+" | "+row[3]+" | "+row[9]+" | "+row[11]+" | "+row[12])
            }
        }.get(10, TimeUnit.SECONDS)
        } catch (_: Exception) { "Performance history unavailable." }
    }
}
