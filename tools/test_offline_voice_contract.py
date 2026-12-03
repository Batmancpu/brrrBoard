"""Privacy and crash-regression guard for production offline voice processing."""

from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parent.parent
SOURCE = ROOT / "app/src/main/java/helium314/keyboard"


class OfflineVoiceContractTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.production = (SOURCE / "latin/KeyboardPcmAudioSource.kt").read_text()
        cls.effects = (SOURCE / "latin/voice/VoiceCaptureNoiseReduction.kt").read_text()
        cls.bridge = (SOURCE / "latin/voice/BrrCleanVoiceBridge.kt").read_text()
        cls.child = (SOURCE / "latin/voice/BrrCleanVoiceService.kt").read_text()
        cls.native = (ROOT / "app/src/main/jni/brrclean/brrclean_jni.cpp").read_text()
        cls.dictation = (SOURCE / "latin/OfflineBoardDictation.kt").read_text()
        cls.pipeline = (SOURCE / "latin/voice/PrivateVoiceStreamingPipeline.kt").read_text()
        cls.manifest = (ROOT / "app/src/main/AndroidManifest.xml").read_text()
        cls.settings = (SOURCE / "settings/screens/FocusedSettingsScreens.kt").read_text()

    def test_normal_voice_uses_builtin_mic_and_optional_platform_effect(self):
        self.assertNotIn(".routedDevice", self.production)
        self.assertNotIn("getRoutedDevice(", self.production)
        self.assertNotIn("PrivateGtcrnDenoiser", self.production)
        self.assertIn("VoiceCaptureNoiseReduction.attach(context, microphone)", self.production)
        self.assertIn("VoiceNoiseChoice.isCleaningEnabled", self.settings)
        self.assertIn("VoiceNoiseChoice.setCleaningEnabled", self.settings)
        self.assertIn("NoiseSuppressor.isAvailable()", self.effects)
        self.assertIn("NoiseSuppressor.create(recorder.audioSessionId)", self.effects)

    def test_brrclean_isolated_fails_back_to_original_pcm(self):
        self.assertIn('android:process=":brr_clean_denoise"', self.manifest)
        self.assertIn('android:exported="false"', self.manifest)
        self.assertIn("PrivateVoiceStreamingPipeline", self.dictation)
        self.assertIn("onPcmFrame = { bytes, count ->", self.dictation)
        self.assertIn("pipeline.append(bytes, count)", self.dictation)
        self.assertIn("capture.start()", self.dictation)
        self.assertNotIn("selectedEngine.warm()", self.dictation)
        self.assertIn("endpoint.prepareActivity()", self.pipeline)
        self.assertIn("engine.warm()", self.pipeline)
        self.assertIn("endpoint.prepareThought()", self.pipeline)
        self.assertLess(self.pipeline.index("endpoint.prepareActivity()"), self.pipeline.index("engine.warm()"))
        self.assertIn("THREAD_PRIORITY_AUDIO", self.production)
        self.assertIn("firstPcm.compareAndSet(false, true)", self.dictation)
        self.assertIn("streaming?.cancel()", self.dictation)
        self.assertIn("streaming?.finishCapture()", self.dictation)
        self.assertIn("VoiceNoiseChoice.eligible", self.pipeline)
        self.assertIn("BrrCleanVoiceBridge(context)", self.pipeline)
        self.assertIn("decode(accepted.pcm, raw, accepted.rawSpeechEvidence)", self.pipeline)
        self.assertIn("decode(original)", self.pipeline)
        self.assertIn("activeRecovery?.fill(0)", self.pipeline)
        self.assertIn("BrrCleanSpeechProtection.apply", self.child)
        self.assertIn("activeDecode?.cancel()", self.pipeline)
        self.assertIn("VoiceTranscriptJoiner.merge(recognized)", self.pipeline)
        self.assertIn("PARENT_TIMEOUT_MS", self.bridge)
        self.assertIn("BrrCleanWire.CANCEL", self.bridge)
        self.assertIn("BrrCleanWire.CANCEL", self.child)
        self.assertIn("pending?.fill(0)", self.bridge)
        self.assertIn("Process.killProcess(Process.myPid())", self.child)
        self.assertIn("THREAD_PRIORITY_BACKGROUND", self.child)
        self.assertIn('System.loadLibrary("brrclean")',
                      (SOURCE / "latin/voice/BrrCleanNative.kt").read_text())
        self.assertIn("gtcrn_run(model.get(), mix, clean)", self.native)
        self.assertIn("stft.computeSTFT(frame, real, imag)", self.native)
        self.assertNotIn("BrrCleanNative", self.production)
        for source in (self.bridge, self.child):
            for forbidden in ("HttpURLConnection", "Socket(", "FileOutputStream", "AudioRecord("):
                self.assertNotIn(forbidden, source)

    def test_stateful_brain_stream_isolated_and_fail_safe(self):
        stream = (SOURCE / "latin/voice/BrrBrainStreamService.kt").read_text()
        bridge = (SOURCE / "latin/voice/BrrBrainStreamBridge.kt").read_text()
        assembler = (SOURCE / "latin/voice/BrrBrainBlockAssembler.kt").read_text()
        self.assertIn('android:process=":brr_brain_stream"', self.manifest)
        self.assertIn('android:exported="false"', self.manifest)
        self.assertIn("BrrBrainBlockAssembler(", self.pipeline)
        self.assertIn("aligned?.activity(from, to)", self.pipeline)
        self.assertIn("stream?.finish()", self.pipeline)
        self.assertIn("decode(item.enhanced.pcm, pcm, item.enhanced.rawSpeechEvidence)", self.pipeline)
        self.assertIn("BrrCleanStreamNative.step", stream)
        self.assertIn("rawVad = detector()", stream)
        self.assertIn("cleanVad = detector()", stream)
        self.assertIn("Process.killProcess(Process.myPid())", stream)
        self.assertIn("cancelled()", bridge)
        self.assertIn("responses.poll(25", bridge)
        self.assertIn("emit(raw.copyOf(actual),null)", assembler)
        self.assertIn("compactDigitalSilence", assembler)
        for source in (stream, bridge, assembler):
            for forbidden in ("HttpURLConnection", "Socket(", "FileOutputStream", "AudioRecord("):
                self.assertNotIn(forbidden, source)

    def test_thought_first_bounded_safety_and_partial_result_contract(self):
        chunker = (SOURCE / "latin/voice/PrivateVoiceChunker.kt").read_text()
        engine = (SOURCE / "latin/voice/OfflineVoiceEngine.kt").read_text()
        policy = (SOURCE / "latin/voice/VoiceBatchBudget.kt").read_text()
        self.assertIn("const val MAX_SECONDS = 12", chunker)
        self.assertIn("const val LEGACY_MAX_SECONDS = 6", chunker)
        self.assertIn("capSeconds = ::nextBatchCap", self.pipeline)
        self.assertIn("endpoint.thoughtReady()", self.pipeline)
        self.assertIn("memory.lowMemory", self.pipeline)
        self.assertIn("queuedBatches >= 2", policy)
        self.assertIn("decodeWindows(PrivateVoiceChunker.LEGACY_MAX_SECONDS)", engine)
        self.assertIn("requested = autoSendOnComplete && !partialResult", self.dictation)
        self.assertIn("val send = settled && shouldSend", self.dictation)
        self.assertIn("board_voice_partial_transcript", self.dictation)
        self.assertIn("onIncomplete()", self.pipeline)

    def test_voice_recovery_production_integration(self):
        recovery = (SOURCE / "latin/VoiceAudioRecoveryController.kt").read_text()
        factory = (SOURCE / "latin/voice/AndroidVoiceRecoveryStoreFactory.kt").read_text()
        ime = (SOURCE / "latin/LatinIME.java").read_text()
        strip = (SOURCE / "latin/suggestions/SuggestionStripView.kt").read_text()
        self.assertLess(self.dictation.index("!checkpoint.append(bytes, count)"),
                        self.dictation.index("pipeline.append(bytes, count)"))
        self.assertIn("source?.close()", self.dictation)
        self.assertIn("recovery.endCapture(explicitDiscard, recoverable, privacy, successful", self.dictation)
        self.assertNotIn("recovery.endCapture(explicitDiscard || successful", self.dictation)
        self.assertIn("recovery.stageTranscript(id, phrase, partialResult)", self.dictation)
        self.assertIn("verifySettledVoiceText", self.dictation)
        logic = (SOURCE / "latin/inputlogic/InputLogic.java").read_text()
        self.assertNotIn('if (replaceVoiceDraft) mConnection.setComposingText("", 1)', logic)
        self.assertIn("if (explicitDiscard && !privacy", self.dictation)
        self.assertIn("PrivateVoiceStreamingPipeline", recovery)
        self.assertIn("VoiceModelChoice.active", recovery)
        self.assertNotIn("KeyboardPcmAudioSource", recovery)
        self.assertNotIn("performEditorAction", recovery)
        self.assertIn("generation != job", recovery)
        self.assertIn("confirmAudioRecoveryInsert", recovery)
        self.assertIn("if (verified)", recovery)
        self.assertIn("noBackupFilesDir", factory)
        self.assertIn("AndroidKeyStore", factory)
        self.assertIn("isDeviceProtectedStorage", factory)
        self.assertIn("isDeviceLocked", factory)
        self.assertIn("mOfflineDictation.invalidatePrivateRecovery()", ime)
        self.assertIn("mOfflineDictation.onEditorLost()", ime)
        # The owner now requires distinct replay and interrupted-audio glyphs,
        # finite presentation deadlines, and centered words for every editor accessory.
        self.assertIn("ic_board_context_recover_audio", strip)
        self.assertIn("ic_board_context_repaste", ime)
        self.assertIn("ic_board_context_undo_dictation", ime)
        self.assertIn("symmetric = editVisible)", strip)
        self.assertIn("editorAccessoryDeadline = deadline", strip)
        self.assertIn("postDelayed(expiry, (deadline-android.os.SystemClock.elapsedRealtime())", strip)
        self.assertNotIn("if (recoveryKey != null) Long.MAX_VALUE", strip)
        self.assertIn("offerDeadlines", recovery)
        self.assertIn("now + 60_000L", recovery)
        self.assertIn("VoiceRecoveryCheckpointCodec.RETENTION_MS", recovery)
        self.assertIn("recoverSavedVoiceAudioFromClipboard", ime)

    def test_removed_model_ab_test_has_no_live_app_entrypoint(self):
        self.assertFalse((SOURCE / "latin/voice/VoiceNoiseLab.kt").exists())
        self.assertFalse((SOURCE / "settings/screens/VoiceNoiseLabScreen.kt").exists())
        self.assertFalse((SOURCE / "latin/voice/UltraVoiceTestService.kt").exists())
        self.assertNotIn("VoiceNoiseLabScreen", self.manifest)
        self.assertNotIn("VoiceNoiseLab", self.settings)
        self.assertNotIn("Compare voice models", self.settings)


if __name__ == "__main__":
    unittest.main()
