#!/usr/bin/env python3
"""Validate the checked-in deterministic seed and its reviewed build inputs."""
import argparse
import hashlib
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "app/src/main/assets"
LOCK = ROOT / "tools/brrpersonal_seed.lock.json"
INPUTS = ("brrPersonal_rules.tsv", "brrPersonal_social.tsv", "brrPersonal_english_valid_only.tsv")

def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()

def expected():
    return {"schema": 1, "generator_sha256": sha(ROOT / "tools/prepare_brrpersonal.py"),
            "inputs": {name: sha(ASSETS / name) for name in INPUTS},
            "seed_sha256": sha(ASSETS / "brrPersonal.tsv")}

def verify():
    if json.loads(LOCK.read_text()) != expected():
        raise SystemExit("brrPersonal seed or inputs changed. Regenerate and review the seed and lock.")

if __name__ == "__main__":
    p = argparse.ArgumentParser()
    p.add_argument("--write-lock", action="store_true")
    args = p.parse_args()
    if args.write_lock:
        LOCK.write_text(json.dumps(expected(), indent=2, sort_keys=True) + "\n")
    else:
        verify()
