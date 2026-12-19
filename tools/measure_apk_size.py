#!/usr/bin/env python3
"""Compare unsigned experimental APKs. Never publish these artifacts."""
import argparse
import hashlib
import json
from collections import Counter
from pathlib import Path
from zipfile import ZipFile

# ART profiles are generated from the compiled DEX and necessarily change
# with R8. They are not offline model data. Everything else stays byte-exact.
GENERATED_PROFILES = {"assets/dexopt/baseline.prof", "assets/dexopt/baseline.profm"}

def inventory(path):
    immutable = {}
    sizes = Counter()
    with ZipFile(path) as apk:
        for info in apk.infolist():
            if info.is_dir():
                continue
            name = info.filename
            category = ("native" if name.startswith("lib/") else
                        "profile" if name in GENERATED_PROFILES else
                        "assets" if name.startswith("assets/") else
                        "dex" if name.endswith(".dex") else "resources")
            sizes[category + "_compressed"] += info.compress_size
            sizes[category + "_raw"] += info.file_size
            if category in ("native", "assets"):
                digest = hashlib.sha256()
                with apk.open(info) as stream:
                    for chunk in iter(lambda: stream.read(1024 * 1024), b""):
                        digest.update(chunk)
                if name in immutable:
                    raise ValueError("Duplicate APK entry: " + name)
                immutable[name] = digest.hexdigest()
    return {"bytes": Path(path).stat().st_size, "entries": dict(sizes)}, immutable

def compare(paths):
    result = {}
    reference = None
    for label, path in paths:
        summary, immutable = inventory(path)
        if reference is None:
            reference = immutable
        elif immutable != reference:
            changed = sorted(name for name in set(immutable) | set(reference)
                             if immutable.get(name) != reference.get(name))
            raise ValueError("Native or model asset content changed in " + label +
                             ": " + ", ".join(changed[:50]))
        result[label] = summary
    return result

if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--output", required=True)
    parser.add_argument("apks", nargs="+", help="label=path")
    args = parser.parse_args()
    paths = [item.split("=", 1) for item in args.apks]
    Path(args.output).write_text(json.dumps(compare(paths), sort_keys=True, indent=2) + "\n")
