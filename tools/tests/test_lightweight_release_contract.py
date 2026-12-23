from pathlib import Path
import unittest
import re

ROOT = Path(__file__).resolve().parents[2]

class LightweightReleaseContractTest(unittest.TestCase):
    def test_unbundled_is_default_and_light_requires_verified_full(self):
        workflow = (ROOT / ".github/workflows/obtainium-release.yml").read_text()
        self.assertIn("bundle_fluid_pro=false", workflow)
        for variant in ("arm64", "universal"):
            section = workflow.split(f"  publish_light_{variant}:\n", 1)[1].split("\n  publish_light_", 1)[0]
            # Dependencies include both independently verified full releases.
            self.assertIn("publish_universal", section)
            self.assertIn("needs.publish.result == 'success'", section)
            self.assertIn("needs.publish_universal.result == 'success'", section)
            self.assertIn("BUNDLE_MODE: unbundled", section)
            self.assertIn("ASSET_PREFIX: brrBoard_light", section)
        guard = workflow.split("      - name: Independently verify the paired full recovery APK", 1)[1].split("      - uses:", 1)[0]
        for check in ("sha256sum", "apksigner", "verify-voice-model-packaging.sh",
                      "verify_distribution_abi.py", "verify_board_recovery_record.py"):
            self.assertIn(check, guard)

    def test_filters_do_not_select_light_on_fresh_install(self):
        guide = (ROOT / "docs/OBTAINIUM.md").read_text()
        self.assertIn("^brrBoard_arm64-v8a_1[.]0[.][0-9]+[.]apk$", guide)
        self.assertIn("^brrBoard_light_arm64-v8a_1[.]0[.][0-9]+[.]apk$", guide)
        self.assertIn("Restore from", guide)
