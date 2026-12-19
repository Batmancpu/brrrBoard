import importlib.util
from pathlib import Path
import unittest
spec = importlib.util.spec_from_file_location("verdict", Path(__file__).resolve().parents[1] / "verify_ci_verdict.py")
verdict = importlib.util.module_from_spec(spec)
spec.loader.exec_module(verdict)

class VerdictTest(unittest.TestCase):
    def fixture(self):
        jobs = [dict(name=name, run_id=123, run_attempt=2, head_sha="a"*40,
                     status="completed", conclusion="success") for name in verdict.REQUIRED]
        needs = {name: {"result": "success"} for name in ("preflight", "verify", "emulator")}
        return jobs, needs

    def test_all_required(self):
        jobs, needs = self.fixture()
        verdict.verify([{"jobs": jobs[:2]}, {"jobs": jobs[2:]}], 123, 2, "a"*40, needs)

    def test_rejects_missing_duplicate_failed_skipped_cancelled_or_stale(self):
        for change in ("missing", "duplicate", "failure", "skipped", "cancelled", "attempt", "sha", "run", "pending"):
            jobs, needs = self.fixture()
            if change == "missing": jobs.pop()
            elif change == "duplicate": jobs.append(jobs[-1].copy())
            elif change in ("failure", "skipped", "cancelled"): jobs[-1]["conclusion"] = change
            elif change == "attempt": jobs[-1]["run_attempt"] = 1
            elif change == "sha": jobs[-1]["head_sha"] = "b"*40
            elif change == "run": jobs[-1]["run_id"] = 124
            else: jobs[-1]["status"] = "in_progress"
            with self.subTest(change=change), self.assertRaises(ValueError):
                verdict.verify([{"jobs": jobs}], 123, 2, "a"*40, needs)

    def test_failed_matrix_cannot_authorize(self):
        jobs, needs = self.fixture()
        needs["emulator"]["result"] = "failure"
        with self.assertRaises(ValueError):
            verdict.verify([{"jobs": jobs}], 123, 2, "a"*40, needs)
