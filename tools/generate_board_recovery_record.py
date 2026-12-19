#!/usr/bin/env python3
"""Generate public, immutable recovery routes for a signed release build."""
import argparse
import hashlib
import json
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[1]
LOCK = ROOT / "tools/offline-fluid-pro-voice-model.lock"

def record(build: int, revision: str) -> dict:
    if build <= 0 or not re.fullmatch(r"[0-9a-f]{40}", revision):
        raise ValueError("Invalid public build identity")
    tag = f"v1.0.{build}"
    return {
        "schema": 1, "application_id": "com.mangoloads.board", "version_code": build,
        "full_tag": tag, "source_revision": revision, "minimum_api": 24,
        "voice_manifest_sha256": hashlib.sha256(LOCK.read_bytes()).hexdigest(),
        "release_page": f"https://github.com/Batmancpu/brrrBoard/releases/tag/{tag}",
        "latest_page": "https://github.com/Batmancpu/brrrBoard/releases/latest",
        "assets": {abi: f"brrBoard_{abi}_1.0.{build}.apk" for abi in ("arm64-v8a", "universal")},
    }

if __name__ == "__main__":
    p = argparse.ArgumentParser()
    p.add_argument("--build", required=True, type=int)
    p.add_argument("--revision", required=True)
    p.add_argument("--output", required=True, type=Path)
    args = p.parse_args()
    args.output.write_text(json.dumps(record(args.build, args.revision), sort_keys=True, indent=2) + "\n")
