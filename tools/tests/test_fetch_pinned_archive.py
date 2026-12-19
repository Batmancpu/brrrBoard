import hashlib
import importlib.util
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
spec = importlib.util.spec_from_file_location("pinned", Path(__file__).resolve().parents[1] / "fetch_pinned_archive.py")
pinned = importlib.util.module_from_spec(spec)
spec.loader.exec_module(pinned)

class PinnedArchiveTest(unittest.TestCase):
    def test_cache_is_reverified_and_corruption_rejected(self):
        data = b"pinned archive"
        digest = hashlib.sha256(data).hexdigest()
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root / digest).write_bytes(data)
            with patch.object(pinned.subprocess, "run") as download:
                self.assertEqual(pinned.fetch("https://example.org/a", digest, len(data), root).read_bytes(), data)
                download.assert_not_called()
            (root / digest).write_bytes(b"x" * len(data))
            def corrupt(command, **kwargs):
                Path(command[command.index("--output") + 1]).write_bytes(b"bad")
            with patch.object(pinned.subprocess, "run", side_effect=corrupt):
                with self.assertRaises(ValueError):
                    pinned.fetch("https://example.org/a", digest, len(data), root)
            self.assertFalse(pinned.valid(root / digest, digest, len(data)))

    def test_rejects_unpinned_input(self):
        with tempfile.TemporaryDirectory() as directory:
            with self.assertRaises(ValueError):
                pinned.fetch("http://example.org", "a" * 64, 1, Path(directory))
