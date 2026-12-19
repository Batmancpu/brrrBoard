#!/usr/bin/env python3
"""Review inventory of source files that can access offline assets or storage.

This is a conservative source inventory, not a proof of runtime reachability.
A changed inventory requires review alongside the model graph.
"""
import argparse
import hashlib
import json
from pathlib import Path
import re
import subprocess

ROOT = Path(__file__).resolve().parents[1]
INVENTORY = ROOT / "tools/offline-consumers.json"
RULES = {
    "assets": r"\b(?:AssetManager|openFd)\b|\b(?:assets|getAssets\(\))\s*\.",
    "raw_resources": r"\b(?:openRawResource|openRawResourceFd)\b",
    "cache": r"\b(?:cacheDir|externalCacheDir|getCacheDir|getExternalCacheDir)\b",
    "private_storage": r"\b(?:noBackupFilesDir|getNoBackupFilesDir)\b",
    "native_loading": r"\b(?:System\.loadLibrary|System\.load|dlopen|JNI_OnLoad)\b",
    "resource_ids": r"\bR\.(?:raw|font|xml)\.",
}

def inventory():
    paths = subprocess.check_output(["git", "ls-files", "-z", "app/src/main"], cwd=ROOT).decode().split("\0")
    entries = {}
    for name in paths:
        if not name or not name.endswith((".java", ".kt", ".cpp", ".cc", ".c", ".h")):
            continue
        text = (ROOT / name).read_text(errors="replace")
        matches = sorted(key for key, pattern in RULES.items() if re.search(pattern, text))
        if matches:
            # Changes inside an existing reader can alter its input contract
            # without changing its filenames or the kinds of API it calls.
            entries[name] = {"access": matches, "sha256": hashlib.sha256(text.encode()).hexdigest()}
    return {"schema": 1, "scope": "tracked application sources, all processes and ABIs",
            "storage_policy": {"assets": "signed APK or verified private copy",
                "raw_resources": "signed APK", "cache": "reproducible only",
                "private_storage": "durable models or separately protected user data",
                "native_loading": "signed APK native libraries only",
                "resource_ids": "signed APK resources"}, "consumers": entries}

if __name__ == "__main__":
    p = argparse.ArgumentParser()
    p.add_argument("--refresh", action="store_true")
    args = p.parse_args()
    current = inventory()
    if args.refresh:
        INVENTORY.write_text(json.dumps(current, sort_keys=True, indent=2) + "\n")
    elif not INVENTORY.exists() or json.loads(INVENTORY.read_text()) != current:
        raise SystemExit("Offline consumer inventory changed. Review storage and model contracts before refreshing.")
    else:
        print("Reviewed offline consumer files:", len(current["consumers"]))
