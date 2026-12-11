// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.content.Context
import android.media.AudioFormat
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioRecordingConfiguration
import android.media.MediaRecorder
import android.media.audiofx.NoiseSuppressor
import android.os.Handler
import android.os.Build
import android.os.Looper
import android.os.ParcelFileDescriptor
import helium314.keyboard.latin.voice.VoiceCaptureNoiseReduction
import helium314.keyboard.latin.voice.VoiceDenoiseMetrics
import helium314.keyboard.latin.voice.VoiceSessionCrashTrail
import java.io.IOException
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Foreground IME-owned microphone source for brrSpeak's EXTRA_AUDIO_SOURCE receiver.
 *
 * The keyboard owns both the permission and AudioRecord. brrSpeak only reads PCM from the
 * other end of the pipe; it must never open another microphone in this mode. A separate
 * worker owns the pipe writer, so service backpressure cannot block keyboard touch input.
 */
internal class KeyboardPcmAudioSource(
    private val context: Context,
    private val onRecordingStarted: () -> Unit,
    private val onCaptureFailure: () -> Unit,
    private val onPcmFrame: ((ByteArray, Int) -> Unit)? = null,
    private val onCaptureFinished: (() -> Unit)? = null,
    private val toBrrSpeak: Boolean = true,
    private val maxCaptureMs: Long = MAX_CAPTURE_MS,
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val wanted = AtomicBoolean(false)
    private val launched = AtomicBoolean(false)
    private val closed = AtomicBoolean(false)
    private val pipe = if (toBrrSpeak) ParcelFileDescriptor.createPipe() else null
    val readEnd: ParcelFileDescriptor
        get() = requireNotNull(pipe) { "Offline-only recording must never open a remote pipe" }[0]
    private val writeEnd: ParcelFileDescriptor? = pipe?.get(1)
    private val outgoingFrames = if (toBrrSpeak) ArrayBlockingQueue<ByteArray>(96) else null
    private val endOfStream = ByteArray(0)
    private val writerStarted = AtomicBoolean(false)
    private val endQueued = AtomicBoolean(false)
    /** Exact monotonic deadline used by the capture loop, not button-press time. */
    @Volatile var captureDeadlineElapsedMs = 0L
        private set
    @Volatile private var recorder: AudioRecord? = null
    @Volatile private var pipeWriter: Thread? = null

    /** Call only after brrSpeak signals readiness, to avoid filling the pipe while it boots. */
    fun start() {
        if (closed.get() || !launched.compareAndSet(false, true)) return
        wanted.set(true)
        Thread({
            var microphone: AudioRecord? = null
            var suppression: NoiseSuppressor? = null
            var audioFocus: VoiceCaptureAudioFocus? = null
            var fridayLease: FridayMicLease? = null
            var recordingCallback: AudioManager.AudioRecordingCallback? = null
            val interrupted = AtomicBoolean(false)
            var captureFailed = false
            val captureLimit = maxCaptureMs.coerceIn(1L, MAX_CAPTURE_MS)
            try {
                if (!wanted.get() || closed.get()) return@Thread
                // Capture must outrank background model initialization and inference.
                if (!toBrrSpeak) runCatching {
                    android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO)
                }
                if (!toBrrSpeak && VoiceCaptureNoiseReduction.callIsActive(context)) {
                    throw IOException("Microphone unavailable during a call")
                }
                if (!toBrrSpeak) VoiceSessionCrashTrail.note(context, "MIC_INITIALIZING")
                // Optional cross-app handover occurs before AudioRecord is opened, off the IME thread.
                fridayLease = FridayMicLease.acquire(context)
                if (!wanted.get() || closed.get()) return@Thread
                val minBytes = AudioRecord.getMinBufferSize(
                    SAMPLE_RATE_HZ, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                )
                if (minBytes <= 0) throw IOException("Unsupported microphone PCM format")
                val bufferSize = maxOf(minBytes * 2, 4_096)
                microphone = AudioRecord.Builder()
                    .setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
                    .setAudioFormat(AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE_HZ)
                        .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                        .build())
                    .setBufferSizeInBytes(bufferSize)
                    .build()
                if (microphone.state != AudioRecord.STATE_INITIALIZED) {
                    throw IOException("Microphone did not initialize")
                }
                recorder = microphone
                if (!toBrrSpeak) {
                    // Normal blue-mic dictation always prefers the phone's own
                    // microphone array. Bluetooth communication routing is
                    // deliberately confined to the explicit BR Brain lab.
                    val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                    val phone = audio.getDevices(AudioManager.GET_DEVICES_INPUTS)
                        .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC }
                    val requested = phone != null && microphone.setPreferredDevice(phone)
                    VoiceDenoiseMetrics.inputRoute(if (requested)
                        "Phone microphone preferred (Android route not yet verified)"
                        else "Phone preference unavailable; Android controls route")
                    suppression = VoiceCaptureNoiseReduction.attach(context, microphone)
                    val noiseStage = if (!VoiceCaptureNoiseReduction.enabled(context)) "NOISE_OFF"
                        else if (suppression != null) "NOISE_ACTIVE" else "NOISE_UNAVAILABLE"
                    VoiceSessionCrashTrail.note(context, noiseStage)
                }
                if (!wanted.get() || closed.get()) return@Thread
                if (!toBrrSpeak && VoiceCaptureNoiseReduction.callIsActive(context)) {
                    throw IOException("Call took microphone ownership")
                }
                audioFocus = VoiceCaptureAudioFocus.acquire(context)
                if (!wanted.get() || closed.get()) return@Thread
                fridayLease?.renew()
                // Android can keep AudioRecord running while supplying only silence.
                // Observe this recorder's actual configuration, not other apps' identities.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val sessionId = microphone.audioSessionId
                    val callback = object : AudioManager.AudioRecordingCallback() {
                        override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>) {
                            if (!wanted.get() || closed.get()) return
                            val own = configs.firstOrNull { it.clientAudioSessionId == sessionId }
                            if (own?.isClientSilenced == true ||
                                (!toBrrSpeak && own?.audioDevice?.type?.let { it != AudioDeviceInfo.TYPE_BUILTIN_MIC } == true)) {
                                // Unblock a potentially stalled read; stop() never blocks the callback.
                                if (interrupted.compareAndSet(false, true)) stop()
                            }
                        }
                    }
                    // The capture-loop query remains active if callback registration fails.
                    runCatching {
                        microphone.registerAudioRecordingCallback(java.util.concurrent.Executor { it.run() }, callback)
                        recordingCallback = callback
                    }
                }
                microphone.startRecording()
                if (microphone.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                    throw IOException("Microphone could not start")
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val actual = runCatching { microphone.activeRecordingConfiguration }.getOrNull()
                    if (actual?.isClientSilenced == true || interrupted.get())
                        throw IOException("Android silenced microphone")
                    val type = actual?.audioDevice?.type
                    if (!toBrrSpeak && type != null && type != AudioDeviceInfo.TYPE_BUILTIN_MIC)
                        throw IOException("Android routed offline dictation away from phone mic")
                    if (!toBrrSpeak && type == AudioDeviceInfo.TYPE_BUILTIN_MIC)
                        VoiceDenoiseMetrics.inputRoute("Phone microphone (Android confirmed)")
                }
                if (!toBrrSpeak) VoiceDenoiseMetrics.blueCaptureStarted()
                startPipeWriter()
                val startedAt = android.os.SystemClock.elapsedRealtime()
                captureDeadlineElapsedMs = startedAt + captureLimit
                mainHandler.post {
                    if (wanted.get() && !closed.get()) onRecordingStarted()
                }
                // Keep the hardware buffer roomy, but deliver offline PCM in 40 ms frames.
                val samples = ByteArray(if (toBrrSpeak) bufferSize else SAMPLE_RATE_HZ * 2 * 40 / 1000)
                try {
                    var nextCallCheck = startedAt + 2_000L
                    var nextFridayRenewal = startedAt + FridayMicLease.HEARTBEAT_MS
                    var nextConfigCheck = startedAt
                    var offlineBytesRemaining = (SAMPLE_RATE_HZ.toLong() * 2 * captureLimit / 1000L)
                    while (wanted.get() && !closed.get() &&
                        android.os.SystemClock.elapsedRealtime() < captureDeadlineElapsedMs &&
                        (toBrrSpeak || offlineBytesRemaining > 0L)) {
                        val now = android.os.SystemClock.elapsedRealtime()
                        if (interrupted.get()) throw IOException("Microphone access interrupted")
                        if (now >= nextConfigCheck) {
                            nextConfigCheck = now + 200L
                            if (context.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) !=
                                android.content.pm.PackageManager.PERMISSION_GRANTED) {
                                interrupted.set(true)
                                throw IOException("Microphone permission revoked")
                            }
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                val actual = runCatching { microphone.activeRecordingConfiguration }.getOrNull()
                                if (actual?.isClientSilenced == true ||
                                    (!toBrrSpeak && actual?.audioDevice?.type?.let { it != AudioDeviceInfo.TYPE_BUILTIN_MIC } == true)) {
                                    interrupted.set(true)
                                    throw IOException("Microphone access interrupted")
                                }
                            }
                        }
                        if (now >= nextFridayRenewal) {
                            fridayLease?.renew()
                            nextFridayRenewal = now + FridayMicLease.HEARTBEAT_MS
                        }
                        if (!toBrrSpeak && now >= nextCallCheck) {
                            nextCallCheck = now + 2_000L
                            if (VoiceCaptureNoiseReduction.callIsActive(context))
                                throw IOException("Call claimed the microphone during dictation")
                        }
                        val count = microphone.read(samples, 0, samples.size, AudioRecord.READ_BLOCKING)
                        // Never checkpoint a frame returned after confirmed access loss.
                        if (interrupted.get()) throw IOException("Microphone access interrupted")
                        if (count < 0) {
                            if (!wanted.get() || closed.get()) break
                            throw IOException("AudioRecord read failed: $count")
                        }
                        // Keep the final completed audio buffer when the user taps Stop during read.
                        if (count > 0 && !closed.get()) {
                            // Fan out once. The remote pipe has its own bounded writer; slow
                            // brrSpeak reads cannot stall AudioRecord or the local PCM backup.
                            // The final blocking read can straddle the wall deadline.
                            // Never exceed the exact shared PCM/checkpoint byte ceiling.
                            val accepted = if (toBrrSpeak) count else minOf(count.toLong(), offlineBytesRemaining).toInt() and -2
                            if (accepted > 0) onPcmFrame?.invoke(samples, accepted)
                            if (!toBrrSpeak) offlineBytesRemaining -= accepted.toLong()
                            if (outgoingFrames != null &&
                                !outgoingFrames.offer(samples.copyOf(count))) {
                                throw IOException("brrSpeak pipe writer stopped draining PCM")
                            }
                        }
                    }
                } finally {
                    samples.fill(0)
                    finishPipeWriter()
                }
            } catch (_: Exception) {
                captureFailed = wanted.getAndSet(false) || interrupted.get()
            } finally {
                wanted.set(false)
                finishPipeWriter()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
                    recordingCallback?.let { callback ->
                        runCatching { microphone?.unregisterAudioRecordingCallback(callback) }
                    }
                runCatching {
                    if (microphone?.recordingState == AudioRecord.RECORDSTATE_RECORDING)
                        microphone.stop()
                }
                runCatching { suppression?.release() }
                runCatching { microphone?.release() }
                // Resume Friday only after actual microphone cleanup, not Stop/UI/decode initiation.
                fridayLease?.close()
                audioFocus?.close()
                if (!toBrrSpeak) VoiceDenoiseMetrics.blueCaptureStopped()
                if (recorder === microphone) recorder = null
                if (!closed.get()) mainHandler.post {
                    if (!closed.get()) {
                        // Physical release and cooperative lease cleanup precede UI failure handling.
                        if (captureFailed || interrupted.get()) onCaptureFailure()
                        if (!closed.get()) onCaptureFinished?.invoke()
                    }
                }
            }
        }, "brrBoard-pcm-microphone").apply { isDaemon = true }.start()
    }

    private fun startPipeWriter() {
        val queue = outgoingFrames ?: return
        val descriptor = writeEnd ?: return
        if (!writerStarted.compareAndSet(false, true)) return
        val writer = Thread({
            try {
                ParcelFileDescriptor.AutoCloseOutputStream(descriptor).use { output ->
                    while (!closed.get()) {
                        val frame = queue.take()
                        if (frame === endOfStream) break
                        try { if (!closed.get()) output.write(frame) } finally { frame.fill(0) }
                    }
                }
            } catch (_: Exception) {
                if (wanted.getAndSet(false) && !closed.get()) {
                    mainHandler.post { if (!closed.get()) onCaptureFailure() }
                }
            } finally {
                while (true) {
                    val pending = queue.poll() ?: break
                    pending.fill(0)
                }
                runCatching { descriptor.close() }
            }
        }, "brrBoard-pcm-pipe-writer").apply { isDaemon = true }
        pipeWriter = writer
        writer.start()
        if (closed.get()) writer.interrupt()
    }

    private fun finishPipeWriter() {
        val queue = outgoingFrames ?: return
        if (!endQueued.compareAndSet(false, true)) return
        if (!writerStarted.get()) {
            runCatching { writeEnd?.close() }
            return
        }
        // On normal EOF the writer must flush every completed buffer before closing. If the
        // receiver stalls so badly that the queue is full, fail this server path explicitly.
        if (!queue.offer(endOfStream)) runCatching { writeEnd?.close() }
    }

    /** Natural end of speech: stop capture and let writer's close signal EOF. No stopListening(). */
    fun stop() {
        wanted.set(false)
        val mic = recorder ?: return
        // ColorOS may synchronously wait for a blocking AudioRecord.read() to unwind.
        // The mic footer must stay responsive while capture finishes on its own thread.
        Thread({
            runCatching {
                if (mic.recordingState == AudioRecord.RECORDSTATE_RECORDING) mic.stop()
            }
        }, "brrBoard-stop-private-mic").apply { isDaemon = true }.start()
    }

    /** Cancellation, IME dismissal or stale session: close both endpoints immediately. */
    fun close() {
        if (!closed.compareAndSet(false, true)) return
        stop()
        // Closing file descriptors does not unblock a worker waiting on queue.take().
        pipeWriter?.interrupt()
        runCatching { writeEnd?.close() }
        runCatching { pipe?.get(0)?.close() }
        outgoingFrames?.let { queue ->
            while (true) {
                val pending = queue.poll() ?: break
                pending.fill(0)
            }
        }
    }

    companion object {
        const val SAMPLE_RATE_HZ = 16_000
        const val CHANNEL_COUNT = 1
        const val MAX_CAPTURE_MS = 170_000L // brrSpeak has a 180-second absolute session cap.
    }
}
