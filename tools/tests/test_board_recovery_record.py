import importlib.util
from pathlib import Path
import unittest

path = Path(__file__).resolve().parents[1] / "generate_board_recovery_record.py"
spec = importlib.util.spec_from_file_location("recovery_record", path)
module = importlib.util.module_from_spec(spec)
spec.loader.exec_module(module)

class RecoveryRecordTest(unittest.TestCase):
    def test_routes_are_versioned_and_public(self):
        r = module.record(533, "a" * 40)
        self.assertEqual(r["assets"]["arm64-v8a"], "brrBoard_arm64-v8a_1.0.533.apk")
        self.assertTrue(r["release_page"].endswith("/tag/v1.0.533"))
        self.assertEqual(len(r["voice_manifest_sha256"]), 64)
        self.assertNotIn("?", r["latest_page"])

    def test_invalid_identity_rejected(self):
        for build, revision in ((0, "a" * 40), (1, "main"), (1, "../secret")):
            with self.assertRaises(ValueError):
                module.record(build, revision)
