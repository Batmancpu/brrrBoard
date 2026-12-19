// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Process
import android.os.ResultReceiver
import android.os.SystemClock
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import helium314.keyboard.latin.brain.FutoModelStore
import helium314.keyboard.latin.brain.FutoModelSmoke
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/** Explicit, isolated, bounded model checks. Fixed result codes only cross the process boundary. */
internal object BoardModelSelfTest {
    private val main = Handler(Looper.getMainLooper())
    private val running = AtomicBoolean(false)

    fun start(context: Context, callback: (String) -> Unit): () -> Unit {
        if (!running.compareAndSet(false, true)) {
            callback("A model test is already running.")
            return {}
        }
        val finished = AtomicBoolean(false)
        lateinit var timeout: Runnable
        fun finish(message: String, deliver: Boolean) {
            if (!finished.compareAndSet(false, true)) return
            main.removeCallbacks(timeout)
            running.set(false)
            if (deliver) callback(message)
        }
        timeout = Runnable { finish("No result before the deadline. The isolated test may have stopped.", true) }
        val receiver = object : ResultReceiver(main) {
            override fun onReceiveResult(resultCode: Int, data: android.os.Bundle?) {
                val message = when (resultCode) {
                    1 -> "Voice and swipe model checks passed."
                    2 -> "Swipe passed. Voice runtime is unavailable on this architecture."
                    3 -> "Swipe model load or synthetic decoding failed."
                    4 -> "Voice model files could not be verified."
                    5 -> "Voice runtime load or synthetic decoding failed."
                    else -> "Model test unavailable."
                }
                finish(message, true)
            }
        }
        main.postDelayed(timeout, 75_000L)
        val launched = runCatching {
            context.startService(Intent(context, BoardModelSelfTestService::class.java).putExtra("result", receiver)) != null
        }.getOrDefault(false)
        if (!launched) finish("Could not start the isolated model test.", true)
        return {
            if (!finished.get()) {
                finish("", false)
                runCatching { context.stopService(Intent(context, BoardModelSelfTestService::class.java)) }
            }
        }
    }
}

/** A native crash or timeout can only terminate this private service process. */
class BoardModelSelfTestService : Service() {
    private val started = AtomicBoolean(false)
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var completed = false
    override fun onDestroy() {
        super.onDestroy()
        if (started.get() && !completed) Process.killProcess(Process.myPid())
    }
    override fun onBind(intent: Intent?): IBinder? = null

    @Suppress("DEPRECATION")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!started.compareAndSet(false, true)) return START_NOT_STICKY
        val receiver = intent?.getParcelableExtra<ResultReceiver>("result")
        val timeout = Runnable { Process.killProcess(Process.myPid()) }
        main.postDelayed(timeout, 65_000L)
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            val result = try {
                if (!runCatching { swipe() }.getOrDefault(false)) 3
                else if (Build.SUPPORTED_ABIS.firstOrNull() != "arm64-v8a") 2
                else if (!VoiceModelInstaller.verifyInstalled(this, FluidProVoiceModelManifest.pack)) 4
                else if (voice()) 1 else 5
            } catch (_: Throwable) { 5 }
            completed = true
            main.removeCallbacks(timeout)
            receiver?.send(result, null)
            stopSelf(startId)
            // Give the result binder time to deliver before reclaiming native mappings.
            main.postDelayed({ Process.killProcess(Process.myPid()) }, 1000L)
        }, "brrBoard-model-self-test").apply { isDaemon = true; start() }
        return START_NOT_STICKY
    }

    private fun swipe(): Boolean =
        FutoModelSmoke.test(FutoModelStore.prepare(this))

    private fun voice(): Boolean {
        val pack = FluidProVoiceModelManifest.pack
        val dir = VoiceModelInstaller.modelDir(this, pack)
        val recognizer = OfflineRecognizer(config = OfflineRecognizerConfig(
            featConfig = FeatureConfig(sampleRate = 16_000, featureDim = 80),
            modelConfig = OfflineModelConfig(transducer = OfflineTransducerModelConfig(
                encoder = File(dir, pack.encoderName).absolutePath,
                decoder = File(dir, pack.decoderName).absolutePath,
                joiner = File(dir, pack.joinerName).absolutePath),
                tokens = File(dir, pack.tokensName).absolutePath, numThreads = 2, modelType = "nemo_transducer")))
        try {
            val stream = recognizer.createStream()
            val samples = FloatArray(16_000)
            try {
                stream.acceptWaveform(samples, 16_000)
                recognizer.decode(stream)
                val text = recognizer.getResult(stream).text
                return text.length <= 512 && text.none { it.isISOControl() && !it.isWhitespace() }
            } finally { samples.fill(0f); stream.release() }
        } finally { recognizer.release() }
    }
}
