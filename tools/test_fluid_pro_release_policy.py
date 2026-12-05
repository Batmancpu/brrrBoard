import copy
import unittest
from fluid_pro_release_policy import bootstrap_tag, TITLE, MARKER

class FluidProReleasePolicyTest(unittest.TestCase):
    def release(self):
        digest = "a" * 64
        return {"name": TITLE, "tag_name": "v1.0.464", "target_commitish": "b" * 40,
                "draft": False, "prerelease": False,
                "body": MARKER + "\nAPK SHA-256: " + digest + ".",
                "assets": [{"name": "brrBoard.apk", "digest": "sha256:" + digest,
                            "size": 834_000_000}]}
    def test_only_first_verified_release_consumes_bootstrap(self):
        self.assertEqual("", bootstrap_tag([{"name": "brrBoard Obtainium 1.0.463"}]))
        self.assertEqual("v1.0.464", bootstrap_tag([[self.release()]]))
    def test_partial_publications_fail_closed(self):
        for key, value in [("draft", True), ("prerelease", True), ("body", MARKER),
                           ("assets", []), ("target_commitish", "main"), ("name", "wrong")]:
            row = self.release()
            row[key] = value
            with self.subTest(key=key), self.assertRaises(ValueError):
                bootstrap_tag([row])
    def test_no_double_bootstrap(self):
        first = self.release()
        second = copy.deepcopy(first)
        second["tag_name"] = "v1.0.465"
        with self.assertRaises(ValueError):
            bootstrap_tag([first, second])
