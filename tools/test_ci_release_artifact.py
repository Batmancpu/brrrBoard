"""Non-publishing artifact tamper fixtures."""
from pathlib import Path
import tempfile
import unittest
from ci_release_artifact import check

class ArtifactContractTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.d = Path(self.temp.name)
        (self.d / "unsigned.apk").write_bytes(b"synthetic apk")
        (self.d / "release-notes.md").write_text("synthetic notes")
        self.identity = ["123", "1", "a" * 40, "457", "unbundled", "arm64-v8a"]
        check(self.d, "create", *self.identity)

    def test_valid(self):
        check(self.d, "verify", *self.identity)

    def test_identity_mismatches(self):
        for i, value in enumerate(["124", "2", "b" * 40, "458", "fluid_pro", "universal"]):
            wrong = self.identity.copy()
            wrong[i] = value
            with self.subTest(i=i), self.assertRaises(ValueError):
                check(self.d, "verify", *wrong)

    def test_bytes(self):
        for name in ("unsigned.apk", "release-notes.md"):
            path = self.d / name
            original = path.read_bytes()
            path.write_bytes(original + b"tamper")
            with self.subTest(name=name), self.assertRaises(ValueError):
                check(self.d, "verify", *self.identity)
            path.write_bytes(original)

    def test_extra_and_missing(self):
        extra = self.d / "other"
        extra.touch()
        with self.assertRaises(ValueError):
            check(self.d, "verify", *self.identity)
        extra.unlink()
        (self.d / "unsigned.apk").unlink()
        with self.assertRaises(ValueError):
            check(self.d, "verify", *self.identity)
