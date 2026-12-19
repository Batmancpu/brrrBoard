import importlib.util
from pathlib import Path
import unittest
spec = importlib.util.spec_from_file_location("timing", Path(__file__).resolve().parents[1] / "ci_timing_report.py")
timing = importlib.util.module_from_spec(spec)
spec.loader.exec_module(timing)

class TimingTest(unittest.TestCase):
    def test_parallel_wall_and_runner_time(self):
        run = {"id": 1, "created_at": "2026-01-01T00:00:00Z", "conclusion": "success"}
        jobs = [{"name": str(n), "started_at": "2026-01-01T00:00:10Z",
                 "completed_at": f"2026-01-01T00:00:{n:02d}Z"} for n in (20, 40)]
        report = timing.summarize(run, jobs)
        self.assertEqual((10, 30, 40), (report["queue_seconds"], report["wall_seconds"], report["runner_seconds"]))
        self.assertEqual(timing.compare([report])["median_wall_seconds"], 30)

    def test_failed_and_incomplete_runs_excluded(self):
        self.assertIsNone(timing.compare([{"conclusion": "failure", "wall_seconds": 100}])["median_wall_seconds"])
        self.assertIsNone(timing.duration(None, None))
