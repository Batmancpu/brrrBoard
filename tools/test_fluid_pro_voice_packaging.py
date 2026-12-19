#!/usr/bin/env python3
"""Guardrails for the one-time Fluid Pro migration and subsequent explicit bundles."""
from pathlib import Path
import re
import subprocess
import unittest

ROOT = Path(__file__).resolve().parents[1]

class FluidProPackagingContractTest(unittest.TestCase):
    def read(self, path):
        return (ROOT / path).read_text(encoding="utf-8")

    def test_pack_is_exactly_pinned(self):
        entries = [line.split("|") for line in self.read("tools/offline-fluid-pro-voice-model.lock").splitlines()
                   if line and not line.startswith("#")]
        self.assertEqual(["encoder.onnx", "decoder.onnx", "joiner.onnx", "tokens.txt"], [e[1] for e in entries])
        self.assertTrue(all(len(e) == 4 and re.fullmatch(r"[a-f0-9]{64}", e[3]) for e in entries))
        self.assertEqual(727_877_572, sum(int(e[2]) for e in entries))
        manifest = self.read("app/src/main/java/helium314/keyboard/latin/voice/VoiceModelManifest.kt")
        for _, name, size, digest in entries:
            self.assertIn(digest, manifest)
            self.assertIn(f'{int(size):_}L', manifest)
        fetch = self.read("tools/prepare-fluid-pro-voice-pack.sh")
        self.assertIn("DevEmperor/DictateKeyboard/releases/download/whisper-models-v1", fetch)
        self.assertIn("sha256sum -c", fetch)
        self.assertIn("curl -fSL", fetch)

    def test_bootstrap_and_later_explicit_bundles(self):
        release = self.read(".github/workflows/obtainium-release.yml")
        verify = release.split("\n  verify:\n", 1)[1].split("\n  build:\n", 1)[0]
        for forbidden in ("ultra_ab_test_artifact", "sign-ultra-abtest-apk.sh",
                          "join-ultra-abtest-apk.sh", "split -b 300M", "prepare-fluid-pro-voice-pack.sh"):
            self.assertNotIn(forbidden, verify)
        self.assertNotIn("prepare-ultra-voice-pack.sh", release)
        self.assertNotIn("UltraVoiceTestService", self.read("app/src/main/AndroidManifest.xml"))
        settings = self.read("app/src/main/java/helium314/keyboard/settings/screens/FocusedSettingsScreens.kt")
        self.assertNotIn("Compare voice models", settings)
        self.assertNotIn("VoiceNoiseLab", settings)
        self.assertRegex(release, r"bundle_fluid_pro_model:[\s\S]{0,180}default: false")
        self.assertIn("inputs.bundle_fluid_pro_model", release)
        self.assertRegex(release, r"if: env\.BUNDLE_MODE == 'fluid_pro'[\s\S]{0,120}prepare-fluid-pro-voice-pack\.sh")
        self.assertIn('bundle_fluid_pro=true', release)
        self.assertIn("established automatic channel", release)
        self.assertIn('[[ -z "$bootstrap_tag" || "$bootstrap_tag" == "v1.0.$GITHUB_RUN_NUMBER" ]]', release)
        self.assertIn('[[ "$GITHUB_EVENT_NAME" == workflow_dispatch && "$REQUEST_FLUID_PRO" == true ]]', release)
        self.assertIn("fluid_pro_release_policy.py", release)
        self.assertIn("BRR board fluid pro engine", release)
        self.assertIn("brrboard-fluid-pro-bootstrap-v1", release)
        self.assertIn('SPECIAL_EDITION: "false"', release)

    def test_fluid_preferred_and_retirement_requires_settled_delivery(self):
        base = "app/src/main/java/helium314/keyboard/latin/"
        choice = self.read(base + "voice/VoiceModelChoice.kt")
        installer = self.read(base + "voice/VoiceModelInstaller.kt")
        self.assertIn("listOf(FluidProVoiceModelManifest.pack) + FluidProVoiceModelManifest.retiredPacks", choice)
        self.assertLess(installer.index("if (isInstalled(context, pack))"), installer.index("hasBundled(appContext, pack)"))
        self.assertIn("retireObsoleteAsrPacks", installer)
        self.assertIn("confirmFluidDeliveryAndRetire", installer)
        self.assertIn("resumeVerifiedRetirement", installer)
        self.assertNotIn("deleteRecursively()", installer)
        self.assertIn("for (name in legacy.assets.map { it.name }", installer)
        engine = self.read(base + "voice/OfflineVoiceEngine.kt")
        self.assertIn("fun onVerifiedDelivery()", engine)
        self.assertIn("confirmFluidDeliveryAndRetire(context)", engine)
        self.assertIn("if (modelPack.id != FluidProVoiceModelManifest.ID) return", engine)
        delivery = self.read(base + "OfflineBoardDictation.kt")
        self.assertIn("if (settled && !partialResult) engine.onVerifiedDelivery()", delivery)
        self.assertIn("Verified no English ASR model weights", self.read("tools/verify-voice-model-packaging.sh"))

    def test_scripts_valid_bash(self):
        for path in ("tools/prepare-fluid-pro-voice-pack.sh", "tools/verify-bundled-fluid-pro-voice-model.sh",
                     "tools/verify-voice-model-packaging.sh"):
            checked = subprocess.run(["bash", "-n", str(ROOT / path)], capture_output=True, text=True)
            self.assertEqual(0, checked.returncode, checked.stderr)
