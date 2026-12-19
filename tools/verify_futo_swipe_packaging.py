#!/usr/bin/env python3
"""Verify the signed model contract, pinned source bytes, APK payload and JNI."""
import hashlib
import json
from pathlib import Path
import subprocess
import sys
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
ASSET_DIRECTORY = ROOT / "app/src/main/assets/futo-swipe"
MANIFEST = ROOT / "app/src/main/assets/offline-futo-manifest.json"
ABIS = ("armeabi-v7a", "arm64-v8a", "x86", "x86_64")
REQUIRED = {
    "honorable_sturgeon/model_fp32.pte", "honorable_sturgeon/metadata.json",
    "magic_macaw/model_fp32.pte", "magic_macaw/metadata.json",
    "chosen_planarian/context_lm.pte", "chosen_planarian/metadata.json",
    "chosen_planarian/vocab.txt", "scoring.json",
}


def manifest():
    data = json.loads(MANIFEST.read_text())
    entries = data["files"]
    if (data["schema"] != 1 or data["contract"] != "futo-swipe-jni-v1"
            or len(entries) != len(REQUIRED) or {e["path"] for e in entries} != REQUIRED):
        raise ValueError("Invalid FUTO contract")
    for entry in entries:
        if not 0 < entry["length"] <= 64_000_000 or len(entry["sha256"]) != 64:
            raise ValueError("Invalid FUTO entry")
    return entries


def verify_bytes(entry, actual):
    if len(actual) != entry["length"] or hashlib.sha256(actual).hexdigest() != entry["sha256"]:
        raise ValueError("FUTO bytes do not match manifest: " + entry["path"])


def verify(apk, variant="universal"):
    if variant not in ("universal", "arm64-v8a"):
        raise ValueError("Unknown distribution ABI")
    abis = ("arm64-v8a",) if variant == "arm64-v8a" else ABIS
    with ZipFile(apk) as archive:
        if "assets/futo-swipe/animations/swipe_demo_computer.gif" in archive.namelist():
            raise ValueError("FUTO demo animation must not be shipped")
        if archive.read("assets/offline-futo-manifest.json") != MANIFEST.read_bytes():
            raise ValueError("Packaged FUTO manifest differs")
        for entry in manifest():
            name = entry["path"]
            pinned = subprocess.check_output(["git", "-C", str(ASSET_DIRECTORY), "show", "HEAD:" + name])
            actual = archive.read("assets/futo-swipe/" + name)
            verify_bytes(entry, actual)
            if pinned.startswith(b"version https://git-lfs.github.com/spec/v1\n"):
                _, oid, size = pinned.splitlines()
                if oid != b"oid sha256:" + entry["sha256"].encode() or size != b"size " + str(entry["length"]).encode():
                    raise ValueError("Manifest differs from pinned LFS object: " + name)
            elif actual != pinned:
                raise ValueError("FUTO metadata differs from pinned source: " + name)
        for abi in abis:
            with archive.open(f"lib/{abi}/libswipe_jni.so") as library:
                if library.read(4) != b"\x7fELF":
                    raise ValueError("Invalid FUTO JNI ELF for " + abi)
    print("Verified FUTO contract, pinned model bytes and JNI payloads")


if __name__ == "__main__":
    verify(sys.argv[1], sys.argv[2] if len(sys.argv) == 3 else "universal")
