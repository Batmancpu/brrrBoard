"""Exercise the preflight selector against paginated GitHub release responses."""
import json
from pathlib import Path
import re
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[2]


class ReleaseSelectionTest(unittest.TestCase):
    def test_paginated_selection_excludes_untrusted_and_current_release(self):
        workflow = (ROOT / ".github/workflows/obtainium-release.yml").read_text()
        query = re.search(r'last_signed_tag="\$\(jq -r \'(.*?)\' "\$RUNNER_TEMP/preflight-releases.json"', workflow, re.S).group(1)
        def release(tag, name="brrBoard Obtainium release", **extra):
            return dict(tag_name=tag, name=name, draft=False, prerelease=False,
                        assets=[dict(name="brrBoard_arm64-v8a_" + tag[1:] + ".apk",
                                     digest="sha256:" + "a" * 64)], **extra)
        pages = [[release("v1.0.531"), release("v1.0.533")],
                 [release("v1.0.532"), release("v1.0.999", name="Unrelated")]]
        pages[1][1]["prerelease"] = True
        with tempfile.NamedTemporaryFile(mode="w", suffix=".json") as f:
            json.dump(pages, f)
            f.flush()
            result = subprocess.run(["jq", "-r", query, f.name], check=True, text=True, capture_output=True)
        self.assertEqual(set(result.stdout.splitlines()), {"v1.0.531", "v1.0.532", "v1.0.533"})
        tags = subprocess.run(["sort", "-V"], input="v1.0.531\nv1.0.532\n", text=True, capture_output=True, check=True)
        self.assertEqual(tags.stdout.splitlines()[-1], "v1.0.532")


if __name__ == "__main__":
    unittest.main()
