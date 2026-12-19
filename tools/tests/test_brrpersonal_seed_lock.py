import importlib.util
from pathlib import Path
import unittest
ROOT = Path(__file__).resolve().parents[2]
spec = importlib.util.spec_from_file_location("seed_lock", ROOT / "tools/verify_brrpersonal_seed.py")
lock = importlib.util.module_from_spec(spec)
spec.loader.exec_module(lock)

class SeedLockTest(unittest.TestCase):
    def test_checked_in_seed_matches_all_inputs(self):
        lock.verify()

    def test_build_has_no_corpus_download(self):
        gradle = (ROOT / "app/build.gradle.kts").read_text()
        task = gradle.split('tasks.register<Exec>("prepareBrrPersonalDictionary")', 1)[1].split('tasks.named("preBuild")', 1)[0]
        self.assertIn("verify_brrpersonal_seed.py", task)
        self.assertIn('commandLine("python3", verifier.absolutePath)', task)
