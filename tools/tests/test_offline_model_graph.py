import copy
import importlib.util
from pathlib import Path
import unittest

spec = importlib.util.spec_from_file_location("graph", Path(__file__).resolve().parents[1] / "offline_model_graph.py")
graph = importlib.util.module_from_spec(spec)
spec.loader.exec_module(graph)

class GraphTest(unittest.TestCase):
    def setUp(self):
        self.old = {"schema": 1, "pins": {"weights": ["v1", "abc"]}, "nodes": {
            "runtime": {"id": "r1", "dependencies": [], "inputs": "a", "outputs": "b", "pins": []},
            "model": {"id": "m1", "dependencies": ["runtime"], "inputs": "a", "outputs": "b", "pins": ["weights"]},
            "feature": {"id": "f1", "dependencies": ["model"], "inputs": "a", "outputs": "b", "pins": []}}}

    def test_transitive_review_and_generation_reuse(self):
        new = copy.deepcopy(self.old)
        new["pins"]["weights"][1] = "different"
        self.assertEqual(graph.affected(self.old, new), ["feature", "model"])
        with self.assertRaises(ValueError):
            graph.validate_transition(self.old, new)
        new["nodes"]["model"]["id"] = "m2"
        graph.validate_transition(self.old, new)

    def test_interface_change_and_unknown_baseline(self):
        new = copy.deepcopy(self.old)
        new["nodes"]["runtime"]["inputs"] = "changed"
        self.assertEqual(graph.affected(self.old, new), ["feature", "model", "runtime"])
        with self.assertRaises(ValueError):
            graph.validate_transition(self.old, new)
        self.assertEqual(len(graph.affected(None, new)), 3)

    def test_unknown_dependency_rejected(self):
        new = copy.deepcopy(self.old)
        new["nodes"]["model"]["dependencies"].append("missing")
        with self.assertRaises(ValueError):
            graph.validate_graph(new)
