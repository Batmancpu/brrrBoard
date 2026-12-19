import importlib.util
from pathlib import Path
import tempfile
import unittest
from zipfile import ZipFile, ZIP_DEFLATED

spec = importlib.util.spec_from_file_location("report", Path(__file__).resolve().parents[1] / "apk_entry_report.py")
module = importlib.util.module_from_spec(spec)
spec.loader.exec_module(module)

class ReportTest(unittest.TestCase):
    def test_digests_offsets_duplicates_and_classification(self):
        with tempfile.TemporaryDirectory() as root:
            path = Path(root) / "test.apk"
            with ZipFile(path, "w", ZIP_DEFLATED) as apk:
                apk.writestr("assets/futo-swipe/a", b"same")
                apk.writestr("assets/futo-swipe/b", b"same")
            result = module.report(path, "arm64-v8a", "unbundled", "a" * 40)
            a, b = result["entries"]
            self.assertEqual(a["duplicate_names"], [b["name"]])
            self.assertEqual(a["reader"], "FutoModelStore")
            self.assertGreater(a["data_offset"], 30)
            self.assertEqual(result["apk_bytes"], path.stat().st_size)
