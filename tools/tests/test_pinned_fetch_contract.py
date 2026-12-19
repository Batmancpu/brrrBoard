from pathlib import Path
import unittest
ROOT = Path(__file__).resolve().parents[2]

class PinnedFetchContractTest(unittest.TestCase):
    def test_archive_variables_are_assigned_before_use(self):
        script = (ROOT / "tools/fetch-board-voice-endpoints.sh").read_text()
        self.assertIn('ORT_ARCHIVE="$(python3 ', script)
        self.assertLess(script.index('ORT_ARCHIVE='), script.index('unzip -q "$ORT_ARCHIVE"'))
        self.assertNotIn('"$TMP/ort.zip"', script)
        sherpa = (ROOT / "tools/fetch-board-sherpa-onnx.sh").read_text()
        self.assertLess(sherpa.index('ARCHIVE="$(python3 '), sherpa.index('unzip -p "$ARCHIVE"'))
