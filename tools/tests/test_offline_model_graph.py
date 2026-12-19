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

    def test_inventory_migration_requires_exact_published_reader_bytes(self):
        import hashlib
        import json
        import tempfile
        from unittest.mock import patch
        old = copy.deepcopy(self.old)
        old["nodes"]["consumer_inventory"] = {"id": "i1", "dependencies": [], "pins": [], "source_hashes": {"list": "old"}}
        new = copy.deepcopy(old)
        new["nodes"]["consumer_inventory"]["source_hashes"] = {"list": "new"}
        previous = {"schema": 1, "consumers": {"source.kt": ["assets"]}}
        current = {"schema": 1, "consumers": {"source.kt": {
            "access": ["assets"], "sha256": hashlib.sha256(b"reader").hexdigest()}}}
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            (root / "tools").mkdir()
            (root / "tools/offline-consumers.json").write_text(json.dumps(current))
            def show(command, **kwargs):
                if command[-1].endswith("offline-consumers.json"):
                    return json.dumps(previous)
                return b"reader"
            with patch.object(graph, "ROOT", root), patch.object(graph.subprocess, "check_output", side_effect=show):
                self.assertTrue(graph.reviewed_inventory_migration("base", old, new))
                current["consumers"]["source.kt"]["sha256"] = hashlib.sha256(b"changed").hexdigest()
                (root / "tools/offline-consumers.json").write_text(json.dumps(current))
                self.assertFalse(graph.reviewed_inventory_migration("base", old, new))
