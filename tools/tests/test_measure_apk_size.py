import importlib.util
from pathlib import Path
import tempfile
import unittest
from zipfile import ZipFile

spec = importlib.util.spec_from_file_location("measure", Path(__file__).resolve().parents[1] / "measure_apk_size.py")
measure = importlib.util.module_from_spec(spec)
spec.loader.exec_module(measure)

class SizeExperimentTest(unittest.TestCase):
    def test_only_code_and_resources_may_change(self):
        with tempfile.TemporaryDirectory() as tmp:
            paths = [Path(tmp) / (str(i) + ".apk") for i in range(3)]
            for index, path in enumerate(paths):
                with ZipFile(path, "w") as apk:
                    apk.writestr("lib/arm64-v8a/libnative.so", b"native")
                    apk.writestr("assets/model", b"changed" if index == 2 else b"model")
                    apk.writestr("classes.dex", str(index))
            self.assertEqual(len(measure.compare([("base", paths[0]), ("r8", paths[1])])), 2)
            with self.assertRaises(ValueError):
                measure.compare([("base", paths[0]), ("bad", paths[2])])

    def test_generated_art_profile_can_follow_dex(self):
        with tempfile.TemporaryDirectory() as tmp:
            paths = [Path(tmp) / (str(i) + ".apk") for i in range(2)]
            for i, path in enumerate(paths):
                with ZipFile(path, "w") as apk:
                    apk.writestr("assets/dexopt/baseline.prof", str(i))
                    apk.writestr("assets/model.pte", b"same model")
            self.assertEqual(len(measure.compare([("base", paths[0]), ("r8", paths[1])])), 2)
