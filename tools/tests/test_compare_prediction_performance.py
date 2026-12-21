# SPDX-License-Identifier: GPL-3.0-only
import subprocess
import tempfile
import unittest
from pathlib import Path

SCRIPT = Path(__file__).resolve().parents[1] / "compare_prediction_performance.py"
METRICS = ("warm_touch_up_to_test_editor_event", "warm_touch_up_to_ime_dispatch",
           "warm_ime_dispatch_to_test_editor_event")


class PerformanceComparisonTest(unittest.TestCase):
    def run_fixture(self, candidate, count=400):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            for pair in range(1, 6):
                directory = root / f"pair-{pair}"
                directory.mkdir()
                for side, value in (("baseline", 10), ("candidate", candidate)):
                    rows = ["operation\tcount\tp50_ms\tp95_ms\tp99_ms"]
                    rows.extend(f"{metric}\t{count}\t{value}\t{value}\t{value}" for metric in METRICS)
                    (directory / f"{side}.tsv").write_text("\n".join(rows) + "\n")
            return subprocess.run(["python3", str(SCRIPT), tmp], capture_output=True).returncode

    def test_paired_deltas_and_baseline_noise_are_reported(self):
        import json
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            for pair in range(1, 6):
                directory = root / f"pair-{pair}"
                directory.mkdir()
                for side, value in (("baseline", 10), ("candidate", 15)):
                    rows = ["operation\tcount\tp50_ms\tp95_ms\tp99_ms"]
                    rows.extend(f"{metric}\t400\t{value}\t{value}\t{value}" for metric in METRICS)
                    (directory / f"{side}.tsv").write_text("\n".join(rows) + "\n")
            result = subprocess.run(["python3", str(SCRIPT), tmp], capture_output=True)
            self.assertNotEqual(0, result.returncode)
            item = json.loads((root / "comparison.json").read_text())[METRICS[0]]["p50_ms"]
            self.assertEqual([5] * 5, item["paired_delta_ms"])
            self.assertTrue(item["paired_regression"])

    def test_accepts_equal_runs_and_rejects_regression_or_missing_samples(self):
        self.assertEqual(0, self.run_fixture(10))
        self.assertNotEqual(0, self.run_fixture(20))
        self.assertNotEqual(0, self.run_fixture(10, count=399))


if __name__ == "__main__":
    unittest.main()
