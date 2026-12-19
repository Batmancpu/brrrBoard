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



import importlib.util
from pathlib import Path
import unittest

spec = importlib.util.spec_from_file_location(
    "workflow_revision", Path(__file__).resolve().parents[1] / "check_release_workflow_revision.py")
module = importlib.util.module_from_spec(spec)
spec.loader.exec_module(module)


class WorkflowRevisionTest(unittest.TestCase):
    def setUp(self):
        self.data = {
            "git/commits/a": {"tree": {"sha": "ra"}},
            "git/commits/b": {"tree": {"sha": "rb"}},
            "git/trees/ra": {"tree": [{"path": ".github", "type": "tree", "sha": "ga"}]},
            "git/trees/rb": {"tree": [{"path": ".github", "type": "tree", "sha": "gb"}]},
            "git/trees/ga": {"tree": [{"path": "workflows", "type": "tree", "sha": "w1"}]},
            "git/trees/gb": {"tree": [{"path": "workflows", "type": "tree", "sha": "w2"}]},
        }

    def test_same_commit_needs_no_network(self):
        self.assertTrue(module.compatible("a", "a", lambda _: self.fail("unexpected request")))

    def test_changed_workflows_rejected(self):
        self.assertFalse(module.compatible("a", "b", self.data.__getitem__))

    def test_equal_workflow_trees_allowed(self):
        self.data["git/trees/gb"]["tree"][0]["sha"] = "w1"
        self.assertTrue(module.compatible("a", "b", self.data.__getitem__))

    def test_missing_workflow_directory_is_distinct(self):
        self.data["git/trees/gb"]["tree"] = []
        self.assertFalse(module.compatible("a", "b", self.data.__getitem__))

    def test_api_failure_does_not_authorize_release(self):
        with self.assertRaises(KeyError):
            module.compatible("a", "missing", self.data.__getitem__)


if __name__ == "__main__":
    unittest.main()
