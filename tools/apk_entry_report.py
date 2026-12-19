#!/usr/bin/env python3
"""Public build inventory. Read ZIP metadata and stream digests without extracting."""
import argparse
import hashlib
import json
import struct
from collections import defaultdict
from pathlib import Path
from zipfile import ZipFile


def category(name):
    rules = (
        ("assets/futo-swipe/", "FUTO swipe source", "FutoModelStore", "model"),
        ("assets/voice-model/", "Fluid Pro lock", "VoiceModelInstaller", "model"),
        ("assets/voice/", "pinned voice fetch scripts", "voice preprocessing", "model"),
        ("assets/contextlm/", "context table", "BrOfflineContext", "model"),
        ("assets/dicts/", "dictionary sources", "BinaryDictionary", "dictionary"),
        ("lib/", "native build and pinned runtime", "JNI loaders", "native"),
        ("classes", "Android build", "Android runtime", "application"),
        ("res/", "Android resources", "Android resources", "application"),
    )
    for prefix, source, reader, frequency in rules:
        if name.startswith(prefix):
            return {"source": source, "reader": reader, "frequency": frequency}
    return {"source": "unclassified", "reader": "unclassified", "frequency": "unclassified"}


def report(path, variant, mode, revision):
    entries = []
    hashes = defaultdict(list)
    with open(path, "rb") as raw, ZipFile(path) as apk:
        for info in sorted(apk.infolist(), key=lambda i: i.filename):
            if info.is_dir():
                continue
            raw.seek(info.header_offset)
            header = raw.read(30)
            if len(header) != 30 or header[:4] != b"PK\x03\x04":
                raise ValueError("Invalid local ZIP header")
            name_len, extra_len = struct.unpack_from("<HH", header, 26)
            offset = info.header_offset + 30 + name_len + extra_len
            digest = hashlib.sha256()
            with apk.open(info) as stream:
                for chunk in iter(lambda: stream.read(1024 * 1024), b""):
                    digest.update(chunk)
            sha = digest.hexdigest()
            hashes[sha].append(info.filename)
            entries.append({"name": info.filename, "bytes": info.file_size,
                            "compressed_bytes": info.compress_size, "method": info.compress_type,
                            "data_offset": offset, "aligned_4": offset % 4 == 0,
                            "aligned_16k": offset % 16384 == 0, "sha256": sha, **category(info.filename)})
    for entry in entries:
        entry["duplicate_names"] = [n for n in hashes[entry["sha256"]] if n != entry["name"]]
    return {"schema": 1, "variant": variant, "mode": mode, "revision": revision,
            "apk_bytes": Path(path).stat().st_size, "entries": entries}


if __name__ == "__main__":
    p = argparse.ArgumentParser()
    for arg in ("apk", "variant", "mode", "revision", "output"):
        p.add_argument("--" + arg, required=True)
    a = p.parse_args()
    Path(a.output).write_text(json.dumps(report(a.apk, a.variant, a.mode, a.revision),
                                        sort_keys=True, separators=(",", ":")) + "\n")
