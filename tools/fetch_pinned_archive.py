#!/usr/bin/env python3
"""Fetch a public build archive into a content-addressed, reverified CI cache."""
import argparse
import hashlib
import os
from pathlib import Path
import re
import subprocess
import tempfile

def valid(path, digest, size):
    if not path.is_file() or not 0 < path.stat().st_size <= 250_000_000 or (size and path.stat().st_size != size):
        return False
    h = hashlib.sha256()
    with path.open("rb") as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b""):
            h.update(block)
    return h.hexdigest() == digest

def fetch(url, digest, size, root):
    if not url.startswith("https://") or not re.fullmatch(r"[a-f0-9]{64}", digest) or size < 0:
        raise ValueError("Invalid pinned archive")
    root.mkdir(parents=True, exist_ok=True)
    target = root / digest
    if valid(target, digest, size):
        return target
    with tempfile.NamedTemporaryFile(dir=root, delete=False) as temp:
        staging = Path(temp.name)
    try:
        subprocess.run(["curl", "--fail", "--location", "--silent", "--show-error",
                        "--retry", "5", "--retry-max-time", "180", "--connect-timeout", "30", "--max-filesize", "250000000", "--output", str(staging), url], check=True)
        if not valid(staging, digest, size):
            raise ValueError("Downloaded archive failed pinned verification")
        os.replace(staging, target)
        return target
    finally:
        staging.unlink(missing_ok=True)

if __name__ == "__main__":
    p = argparse.ArgumentParser()
    p.add_argument("url")
    p.add_argument("sha256")
    p.add_argument("bytes", type=int)
    a = p.parse_args()
    root = Path(os.environ.get("RUNNER_TEMP", tempfile.gettempdir())) / "brr-pinned-downloads"
    print(fetch(a.url, a.sha256, a.bytes, root))
