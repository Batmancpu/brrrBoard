// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice

import android.app.ActivityManager
import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import helium314.keyboard.latin.utils.PerformanceVault
import java.util.concurrent.Executors
import org.json.JSONObject

/** Learns only aggregate reuse evidence from successful explicit ordinary mic starts.
 * App identities and scores are authenticated CE/no-backup; no event history or app identifiers in reports.
 * An audio-mode callback is a conservative resource hint, not call or microphone surveillance.
 */
object AdaptiveVoiceRetention {
    private val worker = Executors.newSingleThreadExecutor { r -> Thread({ android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND); r.run() }, "brrBoard-voice-retention").apply { isDaemon = true } }
    private val vault = PerformanceVault("voice-reuse", 8192)
    private val evidence = LinkedHashMap<String, Int>()
    private val lastUse = LinkedHashMap<String, Long>()
    private var loaded = false
    private var unreadable = false
    @Volatile private var owner: String? = null // main thread only, ordinary explicit mic owner
    @Volatile private var generation = 0L
    @Volatile private var score = 0
    @Volatile private var restricted = false
    private var listener: Any? = null
    private var audio: AudioManager? = null
    private const val CAP = 32

    @JvmStatic fun start(context: Context) {
        if (Build.VERSION.SDK_INT >= 31 && listener == null) {
            runCatching {
                val manager = context.getSystemService(AudioManager::class.java) ?: return
                val callback = AudioManager.OnModeChangedListener { mode ->
                    if (mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION)
                        OfflineVoiceEngine.purgeIdle("call")
                }
                manager.addOnModeChangedListener(context.mainExecutor, callback)
                audio = manager
                listener = callback
            }
        }
    }

    @JvmStatic fun stop() {
        if (Build.VERSION.SDK_INT >= 31) {
            val callback = listener as? AudioManager.OnModeChangedListener
            if (callback != null) runCatching { audio?.removeOnModeChangedListener(callback) }
        }
        listener = null; audio = null
        owner = null; generation++; score = 0; restricted = false
        worker.execute { lastUse.clear() }
        OfflineVoiceEngine.purgeIdle("service")
    }

    @JvmStatic fun editorChanged(packageName: String?) {
        if (owner != null && owner != packageName) {
            owner = null; generation++; score = 0; restricted = false
            OfflineVoiceEngine.purgeIdle("editor")
        }
    }

    @JvmStatic fun screenOff() {
        owner = null; generation++; score = 0; restricted = false
        worker.execute { lastUse.clear() }
        OfflineVoiceEngine.purgeIdle("screen")
    }

    @JvmStatic fun memoryPressure() = OfflineVoiceEngine.purgeIdle("memory")

    @JvmStatic fun privacyBoundary() {
        if (owner == null && restricted) return
        owner = null; generation++; score = 0; restricted = true
        worker.execute { lastUse.clear() }
        OfflineVoiceEngine.purgeIdle("privacy")
    }

    // Call only after recorder success. Null explicitly forbids learning.
    fun noteUse(context: Context, packageName: String?) {
        val token = ++generation
        owner = packageName
        restricted = packageName == null
        score = 0
        if (packageName == null || packageName.length > 200) {
            worker.execute { lastUse.clear() }
            return
        }
        val app = context.applicationContext
        val now = SystemClock.elapsedRealtime()
        worker.execute {
            if (token != generation || !vault.available(app)) return@execute
            if (!loaded) {
                try {
                    vault.read(app)?.let { bytes ->
                        try {
                            val json = JSONObject(bytes.toString(Charsets.UTF_8))
                            require(json.length() <= CAP)
                            for (pkg in json.keys()) {
                                val value = json.getInt(pkg)
                                require(pkg.length in 1..200 && value in -8..8)
                                evidence[pkg] = value
                            }
                        } finally { bytes.fill(0) }
                    }
                } catch (_: Exception) { evidence.clear(); unreadable = true }
                loaded = true
            }
            if (unreadable) return@execute
            if (token != generation) return@execute
            val previous = lastUse.remove(packageName)
            val old = evidence.remove(packageName) ?: 0
            val updated = if (previous == null) old else VoiceRetentionPolicy.update(old, now - previous)
            evidence[packageName] = updated
            while (evidence.size > CAP) evidence.remove(evidence.keys.first())
            if (token == generation) {
                score = updated
                OfflineVoiceEngine.reconsiderIdle()
            }
            // No persistence for a single observation or unchanged aggregate.
            if (updated != old) save(app)
        }
    }

    // A gap is measured from completion of the prior ordinary mic session, not its start.
    fun noteEnd(context: Context, packageName: String) {
        if (owner != packageName) return
        val token = generation
        val now = SystemClock.elapsedRealtime()
        val app = context.applicationContext
        worker.execute {
            if (token != generation || !vault.available(app) || unreadable) return@execute
            lastUse.remove(packageName)
            lastUse[packageName] = now
            while (lastUse.size > CAP) lastUse.remove(lastUse.keys.first())
        }
    }

    // A genuine ordinary idle expiry supplies rare-use evidence even if the user
    // never opens the microphone again in that app during this process lifetime.
    internal fun noteIdleExpiry(context: Context) {
        val pkg = owner ?: return
        val token = generation
        val app = context.applicationContext
        worker.execute {
            if (token != generation || !vault.available(app) || unreadable || !loaded) return@execute
            val old = evidence[pkg] ?: return@execute
            val updated = (old - 2).coerceAtLeast(-8)
            if (old != updated) {
                evidence[pkg] = updated
                if (token == generation) score = updated
                save(app)
            }
        }
    }

    private fun save(app: Context) {
        val bytes = JSONObject(evidence).toString().toByteArray(Charsets.UTF_8)
        try { vault.write(app, bytes) } catch (_: Exception) { /* retain last authenticated data */ }
        finally { bytes.fill(0) }
    }

    /** Worker only: use pressure and mode hints when choosing an idle lease. */
    internal fun idleTimeout(context: Context): Long {
        val pressure = runCatching {
            val pm = context.getSystemService(PowerManager::class.java)
            val am = context.getSystemService(ActivityManager::class.java)
            val mem = ActivityManager.MemoryInfo()
            am?.getMemoryInfo(mem)
            pm?.isPowerSaveMode == true || mem.lowMemory ||
                (Build.VERSION.SDK_INT >= 29 && (pm?.currentThermalStatus ?: 0) >= PowerManager.THERMAL_STATUS_SEVERE)
        }.getOrDefault(true)
        return VoiceRetentionPolicy.timeout(score, restricted, pressure, VoiceCaptureNoiseReduction.callIsActive(context))
    }
}
