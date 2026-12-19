// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice

import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import java.io.File

/** Synthetic silence exercises native model loading without microphone access. */
internal object VoiceModelSmoke {
    fun test(dir: File, pack: VoiceModelPack): Boolean {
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
