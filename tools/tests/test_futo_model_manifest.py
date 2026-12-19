"""Validate the model contract against actual checkout bytes and reject corruption."""
import importlib.util
from pathlib import Path
import unittest

spec = importlib.util.spec_from_file_location(
    "futo_manifest_verifier", Path(__file__).resolve().parents[1] / "verify_futo_swipe_packaging.py")
model = importlib.util.module_from_spec(spec)
spec.loader.exec_module(model)


class FutoManifestTest(unittest.TestCase):
    def test_all_entries_match_and_same_length_corruption_is_rejected(self):
        for entry in model.manifest():
            payload = (model.ASSET_DIRECTORY / entry["path"]).read_bytes()
            model.verify_bytes(entry, payload)
            with self.assertRaises(ValueError):
                model.verify_bytes(entry, bytes([payload[0] ^ 1]) + payload[1:])


if __name__ == "__main__":
    unittest.main()
