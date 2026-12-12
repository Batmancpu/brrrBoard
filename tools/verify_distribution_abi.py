#!/usr/bin/env python3
"""Verify intended ABI set, native library completeness and ELF identity."""
import argparse
import struct
import zipfile
from collections import defaultdict

ABIS = {"arm64-v8a": (2, 183), "armeabi-v7a": (1, 40), "x86": (1, 3), "x86_64": (2, 62)}
CORE = {"libjni_latinime.so", "libbrrfutotrie.so", "libswipe_jni.so",
        "libbrrclean.so", "libbrrvoiceendpoint.so"}
ARM64_ASR = {"libsherpa-onnx-jni.so", "libonnxruntime.so"}


def verify(apk, variant):
    if variant not in ("arm64-v8a", "universal"):
        raise ValueError("Unknown distribution ABI")
    expected = {"arm64-v8a"} if variant == "arm64-v8a" else set(ABIS)
    seen = defaultdict(set)
    totals = defaultdict(int)
    with zipfile.ZipFile(apk) as archive:
        for entry in archive.infolist():
            if not entry.filename.startswith("lib/") or entry.is_dir():
                continue
            parts = entry.filename.split("/")
            if len(parts) != 3 or parts[1] not in expected or not parts[2].endswith(".so"):
                raise ValueError(f"Unexpected native payload: {entry.filename}")
            _, abi, name = parts
            if name in seen[abi]:
                raise ValueError(f"Duplicate native payload: {entry.filename}")
            seen[abi].add(name)
            totals[abi] += entry.compress_size
            with archive.open(entry) as lib:
                header = lib.read(64)
            if len(header) < 52 or header[:4] != b"\x7fELF" or header[5] != 1:
                raise ValueError(f"Invalid ELF: {entry.filename}")
            if (header[4], struct.unpack_from("<H", header, 18)[0]) != ABIS[abi]:
                raise ValueError(f"Wrong ELF architecture: {entry.filename}")
        if set(seen) != expected:
            raise ValueError(f"Expected {sorted(expected)}, found {sorted(seen)}")
        for abi in expected:
            required = CORE | (ARM64_ASR if abi == "arm64-v8a" else set())
            if required - seen[abi]:
                raise ValueError(f"Missing {abi} libraries: {sorted(required - seen[abi])}")
    print("Verified native compressed bytes:", dict(sorted(totals.items())))


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("apk")
    parser.add_argument("variant", choices=("arm64-v8a", "universal"))
    args = parser.parse_args()
    verify(args.apk, args.variant)
