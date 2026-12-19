// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.atomic.AtomicBoolean
import helium314.keyboard.latin.utils.PerformanceDay

/**
 * Dedicated background-thread English speech decoder, directly inside brrBoard.
 * The native recognizer is lazily loaded and reused briefly across short requests; neither
 * audio nor transcript is written to disk or passed to the brrSpeak package.
 */
internal class OfflineVoiceEngine(
    private val context: Context,
    private val modelPack: VoiceModelPack = FluidProVoiceModelManifest.pack,
) {
    private val worker = Executors.newSingleThreadExecutor { runnable ->
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            runnable.run()
        }, "brrBoard-private-stt").apply { isDaemon = true }
    }
    private val handler = Handler(Looper.getMainLooper())
    private var recognizer: OfflineRecognizer? = null // worker thread only
    private var lastUsedAt = 0L // worker thread only
    private var legacyRetired = false // worker thread only
    // All native ownership and lease transitions are serialized on the decoder worker.
    private var activeSessions = 0
    private var purgeReason: String? = null
    private val idleUnload = Runnable { worker.execute { scheduleIdleUnload() } }

    /** Acquire before any capture/warm/decode work is submitted; close exactly once on disposal. */
    fun acquireSession(): AutoCloseable {
        val closed = AtomicBoolean(false)
        worker.execute {
            activeSessions++
            handler.removeCallbacks(idleUnload)
        }
        return AutoCloseable {
            if (closed.compareAndSet(false, true)) worker.execute {
                activeSessions = (activeSessions - 1).coerceAtLeast(0)
                lastUsedAt = SystemClock.elapsedRealtime()
                scheduleIdleUnload(recordLease = true)
            }
        }
    }

    fun warm(): Future<*> = worker.submit {
        // A cancelled pipeline may race its already-queued warm request. No orphan warm.
        if (activeSessions == 0) return@submit
        if (VoiceModelInstaller.isInstalled(context, modelPack)) {
            runCatching { requireRecognizer() }.onSuccess {
                // An already-loaded model must renew its idle lease as well.
                lastUsedAt = SystemClock.elapsedRealtime()
            }
            scheduleIdleUnload()
        }
    }

    /**
     * Owns [pcm16] immediately. The returned handle can cancel queued work and wipe
     * its bytes, or stop a running transcription at the next segment boundary.
     */
    fun transcribe(
        pcm16: ByteArray,
        formatTranscript: Boolean = true,
        callback: (Result<String>) -> Unit,
    ): VoiceDecodeRequest {
        val request = VoiceDecodeRequest(pcm16)
        worker.execute {
            if (!request.begin()) return@execute
            val decodeStarted = SystemClock.elapsedRealtime()
            val result = try {
                runCatching {
                    require(pcm16.size % 2 == 0 && pcm16.isNotEmpty()) { "No speech was recorded" }
                    check(!request.isCancelled) { "Dictation was cancelled" }
                    require(VoiceModelInstaller.isInstalled(context, modelPack)) {
                        "Install this offline voice model first"
                    }
                    val rec = requireRecognizer()
                    VoiceSessionCrashTrail.note(context, "ASR_DECODING")
                    fun decodeWindows(maxSeconds: Int): String {
                        val pieces = ArrayList<String>()
                        for (window in VoiceSegmenter.windows(pcm16, maxSeconds = maxSeconds)) {
                        check(!request.isCancelled) { "Dictation was cancelled" }
                        val samples = FloatArray(window.endExclusive - window.startSample)
                        try {
                            for (sampleIndex in samples.indices) {
                                val byteIndex = (window.startSample + sampleIndex) * 2
                                val lo = pcm16[byteIndex].toInt() and 0xff
                                val hi = pcm16[byteIndex + 1].toInt()
                                samples[sampleIndex] = ((hi shl 8) or lo).toShort().toFloat() / 32_768f
                            }
                            val stream = rec.createStream()
                            try {
                                stream.acceptWaveform(samples, PrivatePcmBuffer.SAMPLE_RATE)
                                rec.decode(stream)
                                pieces += rec.getResult(stream).text.trim()
                            } finally {
                                stream.release()
                            }
                        } finally {
                            samples.fill(0f)
                        }
                        }
                        val joiner = IncrementalVoiceTranscriptJoiner()
                        var merged = ""
                        try {
                            for (piece in pieces) merged = joiner.append(piece)
                            return merged
                        } finally {
                            joiner.clear()
                        }
                    }
                    val combined = try {
                        decodeWindows(15)
                    } catch (failure: Exception) {
                        // A normal native/Java decode error in a longer batch
                        // gets one bounded, sequential shorter-window attempt.
                        // No second recognizer or retry after user cancellation.
                        if (request.isCancelled || pcm16.size <= PrivateVoiceChunker.LEGACY_MAX_BYTES)
                            throw failure
                        decodeWindows(PrivateVoiceChunker.LEGACY_MAX_SECONDS)
                    }
                    lastUsedAt = SystemClock.elapsedRealtime()
                    VoiceSessionCrashTrail.note(context, "ASR_DECODED")
                    check(!request.isCancelled) { "Dictation was cancelled" }
                    if (formatTranscript) VoiceTranscriptFormatter.format(combined) else combined
                }
            } finally {
                request.finish()
                PerformanceDay.voiceDecode(SystemClock.elapsedRealtime() - decodeStarted)
            }
            if (!request.isCancelled) {
                handler.post { if (!request.isCancelled) callback(result) }
                // Do not retire the previous ASR until the final editor receipt is verified.
            }
            scheduleIdleUnload()
        }
        return request
    }

    /** Called only by the settled, complete delivery path; do not delete on a partial/cancelled decode. */
    fun onVerifiedDelivery() {
        if (modelPack.id != FluidProVoiceModelManifest.ID) return
        worker.execute {
            if (!legacyRetired) {
                legacyRetired = VoiceModelInstaller.confirmFluidDeliveryAndRetire(context)
                if (legacyRetired) VoiceModelChoice.select(context, modelPack)
            }
        }
    }

    /** Defer unloading while a native decode is active; release runs on the same worker. */
    fun release(reason: String = "other") {
        worker.execute {
            purgeReason = reason
            scheduleIdleUnload()
        }
    }

    // Called on the decoder worker, never while native decoding is executing.
    private fun scheduleIdleUnload(recordLease: Boolean = false) {
        handler.removeCallbacks(idleUnload)
        if (activeSessions != 0) return
        val current = recognizer
        if (current == null) {
            purgeReason = null
            return
        }
        val timeout = AdaptiveVoiceRetention.idleTimeout(context)
        val idle = (SystemClock.elapsedRealtime() - lastUsedAt).coerceAtLeast(0)
        val reason = purgeReason
        if (recordLease) PerformanceDay.voiceIdleLease(if (reason != null) 0L else timeout)
        if (VoiceRetentionPolicy.shouldRelease(activeSessions, reason != null, idle, timeout)) {
            recognizer = null
            purgeReason = null
            if (runCatching { current.release() }.isSuccess) {
                PerformanceDay.voicePurge(reason ?: if (timeout == 0L) "call" else "idle")
                if (reason == null && timeout >= VoiceRetentionPolicy.DEFAULT_MS)
                    AdaptiveVoiceRetention.noteIdleExpiry(context)
            } else PerformanceDay.voiceReleaseFailure()
        } else {
            handler.postDelayed(idleUnload, (timeout - idle).coerceAtLeast(1L))
        }
    }

    private fun requireRecognizer(): OfflineRecognizer {
        recognizer?.let { PerformanceDay.voiceReuse(); return it }
        val model = VoiceModelInstaller.modelDir(context, modelPack)
        check(VoiceModelInstaller.isInstalled(context, modelPack)) { "Private voice model unavailable" }
        val config = OfflineRecognizerConfig(
            featConfig = FeatureConfig(sampleRate = PrivatePcmBuffer.SAMPLE_RATE, featureDim = 80),
            modelConfig = OfflineModelConfig(
                transducer = OfflineTransducerModelConfig(
                    encoder = File(model, modelPack.encoderName).absolutePath,
                    decoder = File(model, modelPack.decoderName).absolutePath,
                    joiner = File(model, modelPack.joinerName).absolutePath,
                ),
                tokens = File(model, modelPack.tokensName).absolutePath,
                numThreads = 2,
                modelType = "nemo_transducer",
            ),
        )
        VoiceSessionCrashTrail.note(context, "ASR_LOADING")
        val loadStarted = SystemClock.elapsedRealtime()
        val created = try { OfflineRecognizer(config = config) } catch (failure: Throwable) {
            VoiceModelChoice.noteInitializationFailure(modelPack)
            throw failure
        }
        return created.also {
            if (modelPack.id == FluidProVoiceModelManifest.ID) BoardModelRecovery.voiceRuntimeSuccess()
            recognizer = it
            lastUsedAt = SystemClock.elapsedRealtime()
            PerformanceDay.voiceLoad(lastUsedAt - loadStarted)
            VoiceSessionCrashTrail.note(context, "ASR_READY")
        }
    }

    companion object {
        private val instances = HashMap<String, OfflineVoiceEngine>()

        @Synchronized
        fun reconsiderIdle() {
            instances.values.forEach { engine -> engine.worker.execute { engine.scheduleIdleUnload() } }
        }

        @Synchronized
        fun purgeIdle(reason: String) {
            instances.values.forEach { it.release(reason) }
        }

        /** Keyboard dictation prefers Fluid Pro and unloads stale model workers. */
        fun shared(context: Context): OfflineVoiceEngine = forKeyboard(
            context, VoiceModelChoice.active(context) ?: FluidProVoiceModelManifest.pack)

        @Synchronized
        fun forKeyboard(context: Context, modelPack: VoiceModelPack): OfflineVoiceEngine {
            val selected = shared(context, modelPack)
            instances.forEach { (id, engine) -> if (id != modelPack.id) engine.release() }
            return selected
        }

        @Synchronized
        fun shared(context: Context, modelPack: VoiceModelPack): OfflineVoiceEngine =
            instances.getOrPut(modelPack.id) {
                OfflineVoiceEngine(context.applicationContext, modelPack)
            }

    }
}
