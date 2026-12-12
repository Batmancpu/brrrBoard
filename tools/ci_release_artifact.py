"""Exact-source, run and model provenance for an immutable APK handoff."""
import hashlib
import json
from pathlib import Path
import re
import sys

PAYLOADS = ("unsigned.apk", "release-notes.md")
MANIFEST = "provenance.json"

def digest(path):
    if path.is_symlink() or not path.is_file() or path.stat().st_size <= 0:
        raise ValueError("Missing, empty or linked artifact")
    h = hashlib.sha256()
    with path.open("rb") as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b""):
            h.update(block)
    return {"sha256": h.hexdigest(), "bytes": path.stat().st_size}

def check(directory, operation, run, attempt, source, version, mode, variant="universal"):
    if variant not in ("universal", "arm64-v8a"):
        raise ValueError("Invalid distribution ABI")
    directory = Path(directory)
    if not all(re.fullmatch(r"[1-9][0-9]*", n) for n in (run, attempt, version)):
        raise ValueError("Invalid run, attempt or version")
    if not re.fullmatch(r"[a-f0-9]{40}", source) or mode not in ("fluid_pro", "unbundled"):
        raise ValueError("Invalid source or model mode")
    expected = set(PAYLOADS)
    if operation == "verify":
        expected.add(MANIFEST)
    elif operation != "create":
        raise ValueError("Invalid operation")
    if {p.name for p in directory.iterdir()} != expected:
        raise ValueError("Unexpected or missing artifact file")
    payload = {"schema": 2, "variant": variant, "run": run, "attempt": attempt, "source": source,
               "version": "1.0." + version, "model": mode, "special": False,
               "files": {n: digest(directory / n) for n in PAYLOADS}}
    manifest = directory / MANIFEST
    if operation == "create":
        with manifest.open("x", encoding="utf-8") as out:
            json.dump(payload, out, sort_keys=True)
    else:
        if manifest.is_symlink() or not manifest.is_file() or manifest.stat().st_size > 4096:
            raise ValueError("Invalid artifact manifest")
        if json.loads(manifest.read_text(encoding="utf-8")) != payload:
            raise ValueError("Artifact provenance or digest mismatch")

if __name__ == "__main__":
    check(sys.argv[2], sys.argv[1], *sys.argv[3:])
