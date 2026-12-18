#!/usr/bin/env python3
"""Build-time regression checks: one mic, one private route, one complete APK."""
from pathlib import Path
import re
import unittest

ROOT = Path(__file__).resolve().parents[1]


class BundledOfflineMicContractTest(unittest.TestCase):
    def read(self, path: str) -> str:
        return (ROOT / path).read_text(encoding="utf-8")

    def test_transcription_lighting_follows_capture_finish_and_clears(self):
        root = "app/src/main/java/helium314/keyboard/latin/"
        offline = self.read(root + "OfflineBoardDictation.kt")
        inline = self.read(root + "InlineDictation.kt")
        footer = self.read(root + "BoardFooterView.kt")
        light = self.read(root + "BoardGlassLighting.kt")
        underlight = self.read(root + "FooterMicSurfaceEffectsView.kt")
        stop = offline.split("fun stop() {", 1)[1].split("private fun finishCapture()", 1)[0]
        finish = offline.split("private fun finishCapture()", 1)[1].split("private fun onTranscriptionCompleted", 1)[0]
        self.assertNotIn("showDictationProcessing", stop)
        self.assertLess(finish.index("showDictationProcessing"), finish.index("streaming?.finishCapture()"))
        send = inline.split("private fun sendStop()", 1)[1].split("private fun ", 1)[0]
        self.assertNotIn("showDictationProcessing", send)
        self.assertIn("showDictationActive(false)", offline)
        self.assertIn("showDictationProcessing(false)", offline)
        self.assertIn("showDictationActive(false)", inline)
        self.assertIn("showDictationProcessing(false)", inline)
        self.assertIn("FooterIndicatorPolicy.frameLevel", footer)
        self.assertIn("FooterIndicatorPolicy.processingTint(dark)", light)
        self.assertIn("if(next==Phase.IDLE) intensity=0f", underlight)
        self.assertIn("if(phase==Phase.IDLE)0f", underlight)
        self.assertIn("FooterPrivacyPalette.DANGER_RED", self.read(root + "FooterMicPulseDrawable.kt"))
        self.assertIn("Phosphor", self.read("app/src/main/assets/licenses/footer-icons.txt"))

    def test_every_mic_entrypoint_uses_offline_controller(self):
        footer = self.read("app/src/main/java/helium314/keyboard/latin/BoardFooterView.kt")
        self.assertIn("microphone.setOnClickListener {", footer)
        self.assertIn("ime.toggleBoardOfflineDictation()", footer)
        self.assertIn("ime.startBoardOfflineDictation(true)", footer)
        self.assertIn("isHoldToTalkEnabled(context)", footer)
        self.assertIn("ime.stopBoardOfflineDictation()", footer)
        self.assertNotIn("ime.toggleBoardDictation()", footer)

        ime = self.read("app/src/main/java/helium314/keyboard/latin/LatinIME.java")
        match = re.search(r"void toggleBoardDictation\(\) \{([^}]*)\}", ime, re.S)
        self.assertIsNotNone(match)
        self.assertIn("toggleBoardOfflineDictation();", match.group(1))
        self.assertNotIn("mInlineDictation.toggle", match.group(1))
        self.assertIn("if (KeyCode.VOICE_INPUT == event.getKeyCode())", ime)

    def test_cancel_animation_is_explicit_and_processing_has_no_visible_status(self):
        offline = self.read("app/src/main/java/helium314/keyboard/latin/OfflineBoardDictation.kt")
        footer = self.read("app/src/main/java/helium314/keyboard/latin/BoardFooterView.kt")
        ime = self.read("app/src/main/java/helium314/keyboard/latin/LatinIME.java")
        self.assertIn("Phase.DECODING, Phase.FINALIZING, Phase.VERIFYING -> Unit", offline)
        self.assertNotIn("Phase.DECODING -> cancelFromUser()", offline)
        self.assertIn("fun cancelFromUser() = finish(OfflineDictationExit.USER_CANCEL)", offline)
        self.assertIn("fun cancel() = finish(OfflineDictationExit.OTHER)", offline)
        self.assertIn("statusFooter?.clearDictationError()", offline)
        self.assertNotIn("showDictationStatus(R.string.board_voice_offline_processing)", offline)
        self.assertIn("FooterIndicatorPolicy.processingTint", footer)
        self.assertIn("fun showDictationDiscarded(wasProcessing:", footer)
        self.assertIn("FooterMicUnderlightView.Phase.RECORDING", footer)
        self.assertIn("FooterMicUnderlightView.Phase.PROCESSING", footer)
        self.assertIn("FooterMicMorphPolicy.DURATION_MS", footer)
        self.assertNotIn("microphone.background = micRing", footer)
        self.assertIn("micUnderlight.setPulse(phase)", footer)
        layout = self.read("app/src/main/res/layout/main_keyboard_frame.xml")
        self.assertIn("FooterMicDiscardMorphView", layout)
        self.assertIn("FooterMicUnderlightView", layout)
        self.assertIn('android:clipChildren="false"', layout)
        self.assertIn('android:enabled="false"', layout)
        self.assertIn("mOfflineDictation.cancelFromUser();", ime)
        # A normal tap during the dismissal morph interrupts it on DOWN and
        # starts a fresh dictation on the same UP. In incognito, a held mic
        # must instead enter the protected denial path, never auto-record.
        self.assertIn("micDiscardRestartTouchArmed = !isMicProtected()", footer)
        self.assertIn("if (micDiscardRestartTouchArmed)", footer)
        self.assertIn("if (protectedMicTouch ||", footer)
        self.assertLess(footer.index("if (protectedMicTouch ||"),
                        footer.index("if (FooterMicTapPolicy.isImmediate"))
        self.assertIn("clearMicDiscardFeedback()", footer)
        self.assertIn("view.performClick()", footer)

    def test_normal_apks_exclude_voice_models_and_release_requires_explicit_opt_in(self):
        prep = "bash tools/prepare-offline-voice-pack.sh"
        verify = "bash tools/verify-voice-model-packaging.sh"
        release = self.read(".github/workflows/obtainium-release.yml")
        verification = release.split("\n  verify:\n", 1)[1].split("\n  build:\n", 1)[0]
        build = release.split("\n  build:\n", 1)[1].split("\n  publish:\n", 1)[0]
        publish = release.split("\n  publish:\n", 1)[1]
        for job in (build, publish):
            self.assertIn(f'{verify} "$apk" "$BUNDLE_MODE"', job)
            self.assertNotIn("offline_model_bootstrap", job)
        for forbidden in (prep, "ultra_ab_test_artifact:", "bash tools/prepare-ultra-voice-pack.sh", "split -b 300M", "gh release create"):
            self.assertNotIn(forbidden, verification)
        self.assertNotIn('bundle_voice_model:', release)
        self.assertIn('bundle_fluid_pro_model:', release)
        self.assertIn('default: false', release)
        self.assertNotIn("inputs.bundle_voice_model", release)
        self.assertIn("inputs.bundle_fluid_pro_model", release)
        self.assertNotIn(prep, release)
        self.assertIn('model_mode=fluid_pro', release)
        self.assertNotIn('model_mode=both', release)
        self.assertIn("bash tools/prepare-fluid-pro-voice-pack.sh", release)
        self.assertNotIn("bash tools/prepare-ultra-voice-pack.sh", release)
        self.assertIn("bootstrap_fluid_pro", release)
        self.assertIn("BUNDLE_MODE", release)
        self.assertIn(f'{verify} "$apk" "$BUNDLE_MODE"', release)

        installer = self.read("app/src/main/java/helium314/keyboard/latin/voice/VoiceModelInstaller.kt")
        # No-build-weight updates must retain the pinned, already verified copy.
        self.assertLess(installer.index("if (isInstalled(context, pack))"),
                        installer.index("hasBundled(appContext, pack)"))

    def test_gtcrn_model_is_in_every_apk_with_private_fail_safe_processing(self):
        release = self.read(".github/workflows/obtainium-release.yml")
        verification = release.split("\n  verify:\n", 1)[1].split("\n  build:\n", 1)[0]
        build = release.split("\n  build:\n", 1)[1].split("\n  publish:\n", 1)[0]
        publish = release.split("\n  publish:\n", 1)[1]
        for job in (verification, build):
            self.assertIn("bash tools/fetch-board-gtcrn.sh", job)
            self.assertIn("bash tools/fetch-board-brrclean.sh", job)
        for job in (build, publish):
            self.assertIn("bash tools/verify-gtcrn-packaging.sh", job)
            self.assertIn("bash tools/verify-brrclean-packaging.sh", job)
        native_fetch = self.read("tools/fetch-board-brrclean.sh")
        native_verify = self.read("tools/verify-brrclean-packaging.sh")
        self.assertIn("2014cd0d06b2effa24b1ab1c95013f785f38dc80", native_fetch)
        self.assertIn("4db48ff819e5ac18f5ccad1dfdce0968dde1a209c0cbbf9f24ba9dc4d9f48ded", native_verify)
        self.assertIn("libbrrclean", native_verify)
        self.assertIn("Copyright (c) 2026 chabandou",
            self.read("app/src/main/assets/licenses/brrclean-poise-mit.txt"))
        fetch = self.read("tools/fetch-board-gtcrn.sh")
        verify = self.read("tools/verify-gtcrn-packaging.sh")
        parakeet_policy = self.read("tools/verify-voice-model-packaging.sh")
        self.assertIn("502ebfab64da7c4a9af78dcb9c6ceef1ebb01c73", fetch)
        self.assertIn("015454eef64bd4328e6ff4946c231d4a4a632e93", fetch)
        self.assertIn("015454eef64bd4328e6ff4946c231d4a4a632e93", verify)
        self.assertIn("assets/voice/gtcrn_simple.onnx", verify)
        self.assertIn("assets/licenses/gtcrn-mit.txt", verify)
        # Auxiliary models are exact-path allowlisted, never a directory wildcard.
        for name in ("assets/voice/gtcrn_simple.onnx",
                     "assets/voice/silero_vad_v6_2_3.onnx",
                     "assets/voice/smart-turn-v3.2-cpu.onnx"):
            self.assertIn(f"-e '{name}'", parakeet_policy)
        for job in (verification, build):
            self.assertIn("bash tools/fetch-board-voice-endpoints.sh", job)
        for job in (build, publish):
            self.assertIn("bash tools/verify-voice-endpoints-packaging.sh", job)
        endpoint_verify = self.read("tools/verify-voice-endpoints-packaging.sh")
        self.assertIn("1a153a22f4509e292a94e67d6f9b85e8deb25b4988682b7e174c65279d8788e3", endpoint_verify)
        self.assertIn("2bb026316b14a660486a75b1733cd3fbab8c2fd0314dc9af7be49f8cca967e4f", endpoint_verify)
        self.assertIn("grep -Eq '^assets/voice-model/'", parakeet_policy)
        license_text = self.read("app/src/main/assets/licenses/gtcrn-mit.txt")
        self.assertIn("MIT License", license_text)
        self.assertIn("Rong Xiaobin", license_text)

        enhancer = self.read("app/src/main/java/helium314/keyboard/latin/voice/PrivateGtcrnDenoiser.kt")
        recognizer = self.read("app/src/main/java/helium314/keyboard/latin/voice/OfflineVoiceEngine.kt")
        gate = self.read("app/src/main/java/helium314/keyboard/latin/voice/VoiceNoiseProfile.kt")
        dashboard = self.read("app/src/main/java/helium314/keyboard/settings/screens/BrainDashboardScreen.kt")
        voice_settings = self.read("app/src/main/java/helium314/keyboard/settings/screens/FocusedSettingsScreens.kt")
        mic = self.read("app/src/main/java/helium314/keyboard/latin/KeyboardPcmAudioSource.kt")
        self.assertIn("assetManager = context.assets", enhancer)
        # Native denoiser must still never initialize in LatinIME's shared
        # decoder process; optional GTCRN is now isolated in a child service.
        self.assertNotIn("PrivateGtcrnDenoiser(", recognizer)
        self.assertNotIn("enhanceIfNoisy(", recognizer)
        self.assertIn("shouldDenoise(samples: FloatArray)", gate)
        self.assertIn("Voice cleaning · brrClean", voice_settings)
        self.assertIn("VoiceNoiseChoice.selected(ctx)", voice_settings)
        self.assertIn("VoiceNoiseChoice.select(ctx, mode)", voice_settings)
        for mode in ("GTCRN", "ANDROID", "OFF"):
            self.assertIn("VoiceNoiseMode." + mode, voice_settings)
        self.assertNotIn("brrClean native GTCRN (isolated process)", dashboard)
        self.assertNotIn("microphone.routedDevice", mic)
        # Both platform effect state and actual native success/fallback counters
        # are observable; only the service callback may count native successes.
        self.assertNotIn("voiceNoise.platformNoiseSuppression", dashboard)
        self.assertNotIn("voiceNoise.enhancedWindows", dashboard)
        self.assertIn("VoiceDenoiseMetrics.enhanced", self.read(
            "app/src/main/java/helium314/keyboard/latin/voice/BrrCleanVoiceBridge.kt"))
        # Only the phone's built-in mic may be preferred on the live keyboard.
        # BT communication routing stays in the optional lab; routedDevice
        # (the old ColorOS native crash suspect) remains forbidden.
        self.assertEqual(1, mic.count("setPreferredDevice("))
        for banned in ("http://", "https://", "HttpURLConnection", "Socket("):
            self.assertNotIn(banned, enhancer)
        # GTCRN is independent of the large optional Parakeet bootstrap.
        self.assertIn("default: false", release)

    def test_gtcrn_one_shot_is_private_explicit_and_process_separated(self):
        import xml.etree.ElementTree as ET
        root = ET.fromstring(self.read("app/src/main/AndroidManifest.xml"))
        android_name = "{http://schemas.android.com/apk/res/android}name"
        android_process = "{http://schemas.android.com/apk/res/android}process"
        android_exported = "{http://schemas.android.com/apk/res/android}exported"
        services = root.findall("application/service")
        child = next(s for s in services if s.get(android_name) ==
                     "helium314.keyboard.latin.voice.GtcrnProbeService")
        self.assertEqual(":brr_voice_probe", child.get(android_process))
        self.assertEqual("false", child.get(android_exported))

        report = self.read("app/src/main/java/helium314/keyboard/latin/voice/VoiceNativeCrashProbe.kt")
        child_code = self.read("app/src/main/java/helium314/keyboard/latin/voice/GtcrnProbeService.kt")
        dashboard = self.read("app/src/main/java/helium314/keyboard/settings/screens/BrainDashboardScreen.kt")
        checkup = ROOT / "app/src/main/java/helium314/keyboard/settings/screens/DeviceCheckupScreen.kt"
        checkup_report = ROOT / "app/src/main/java/helium314/keyboard/settings/screens/DeviceCheckupReport.kt"
        settings_routes = self.read("app/src/main/java/helium314/keyboard/settings/SettingsNavHost.kt")
        settings_home = self.read("app/src/main/java/helium314/keyboard/settings/screens/MainSettingsScreen.kt")
        self.assertIn("noBackupFilesDir", report)
        self.assertIn("getHistoricalProcessExitReasons", report)
        self.assertIn("AtomicFile", report)
        self.assertIn('":brr_voice_probe"', report)
        self.assertIn("Process.killProcess(Process.myPid())", child_code)
        self.assertIn("THREAD_PRIORITY_BACKGROUND", child_code)
        self.assertIn("MAX_PROBE_DURATION_MS", child_code)
        self.assertIn("MODE_IN_COMMUNICATION", report)
        self.assertIn("FloatArray(16_000)", child_code)
        self.assertFalse(checkup.exists())
        self.assertFalse(checkup_report.exists())
        self.assertNotIn("DeviceCheckup", settings_routes)
        self.assertNotIn("Device Checkup", settings_home)
        self.assertNotIn("Run one private check", dashboard)
        self.assertNotIn("Copy safe result", dashboard)
        # Never ingest a microphone or dump/tombstone/stack raw payload.
        for bad in ("getTraceInputStream(", "getDescription(", "readAudio(", "MediaRecorder",
                    "AudioRecord(", "recording.wav", "HttpURLConnection", "Socket("):
            self.assertNotIn(bad, report)
            self.assertNotIn(bad, child_code)
        self.assertNotIn("GET_TASKS", self.read("app/src/main/AndroidManifest.xml"))

    def test_network_permissions_are_explicitly_removed(self):
        # Android's manifest merger can inherit a dependency's network permission.
        # The final signed-APK gate separately checks the merged permissions.
        import xml.etree.ElementTree as ET
        root = ET.fromstring(self.read("app/src/main/AndroidManifest.xml"))
        android_name = "{http://schemas.android.com/apk/res/android}name"
        tools_node = "{http://schemas.android.com/tools}node"
        forbidden = {"android.permission.INTERNET", "android.permission.ACCESS_NETWORK_STATE"}
        removed = {
            element.get(android_name)
            for element in root.findall("uses-permission")
            if element.get(tools_node) == "remove"
        }
        self.assertTrue(forbidden.issubset(removed))

    def test_owner_armed_blue_voice_diagnostic_records_only_fixed_stage_codes(self):
        report = self.read("app/src/main/java/helium314/keyboard/latin/voice/VoiceSessionCrashTrail.kt")
        controller = self.read("app/src/main/java/helium314/keyboard/latin/OfflineBoardDictation.kt")
        model = self.read("app/src/main/java/helium314/keyboard/latin/voice/OfflineVoiceEngine.kt")
        dashboard = self.read("app/src/main/java/helium314/keyboard/settings/screens/BrainDashboardScreen.kt")
        self.assertIn('"voice-session-one-shot-v1.state"', report)
        self.assertIn("noBackupFilesDir", report)
        self.assertIn("getHistoricalProcessExitReasons", report)
        self.assertIn("AtomicFile", report)
        self.assertNotIn("VoiceSessionCrashTrail.arm(context)", dashboard)
        self.assertIn("VoiceSessionCrashTrail.begin(ime)", controller)
        self.assertIn('"ASR_LOADING"', model)
        self.assertIn('"ASR_READY"', model)
        self.assertIn('"ASR_DECODING"', model)
        self.assertIn("MAX_STEPS = 20", report)
        for bad in ("getTraceInputStream", "getDescription(", "getTextBeforeCursor(",
                    "AudioRecord(", "MediaRecorder", "HttpURLConnection", "Socket(",
                    "getStackTrace(", "android.util.Log"):
            self.assertNotIn(bad, report)

    def test_noise_suppression_is_local_and_never_calls_gtcrn_native_from_capture(self):
        source = self.read("app/src/main/java/helium314/keyboard/latin/KeyboardPcmAudioSource.kt")
        effect = self.read("app/src/main/java/helium314/keyboard/latin/voice/VoiceCaptureNoiseReduction.kt")
        dashboard = self.read("app/src/main/java/helium314/keyboard/settings/screens/BrainDashboardScreen.kt")
        self.assertIn("VOICE_RECOGNITION", source)
        self.assertIn("VoiceCaptureNoiseReduction.attach(context, microphone)", source)
        self.assertIn("suppression?.release()", source)
        self.assertIn("AudioDeviceInfo.TYPE_BUILTIN_MIC", source)
        self.assertIn("microphone.setPreferredDevice(phone)", source)
        self.assertIn("Android routed offline dictation away from phone mic", source)
        self.assertNotIn("AudioDeviceInfo.TYPE_BLUETOOTH_SCO", source)
        self.assertIn("NoiseSuppressor.isAvailable()", effect)
        self.assertIn("NoiseSuppressor.create(recorder.audioSessionId)", effect)
        self.assertIn("MODE_IN_COMMUNICATION", effect)
        voice_settings = self.read("app/src/main/java/helium314/keyboard/settings/screens/FocusedSettingsScreens.kt")
        self.assertIn("Voice cleaning · brrClean", voice_settings)
        self.assertNotIn("Current blue-mic engine:", dashboard)
        self.assertIn("brrClean", voice_settings)
        self.assertNotIn("PrivateGtcrnDenoiser", source)
        self.assertNotIn("PrivateGtcrnDenoiser", effect)


if __name__ == "__main__":
    unittest.main()
