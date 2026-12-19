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
