#!/usr/bin/env python3
"""Check that the decoder can find its pinned payload in the APK."""
import hashlib
from pathlib import Path
import re
import subprocess
import sys
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
ASSET_DIRECTORY = ROOT / "app/src/main/assets/futo-swipe"
RUNTIME = ROOT / "app/src/main/java/helium314/keyboard/latin/brain/FutoSwipeRuntime.kt"
ABIS = ("armeabi-v7a", "arm64-v8a", "x86", "x86_64")


def pinned_files():
    names = re.findall(r'copy\(context,\s*"([^"]+)"\s*,', RUNTIME.read_text())
    if not names or sum(name.endswith(".pte") for name in names) != 3:
        raise SystemExit("Expected a FUTO encoder, decoder, and context model")
    return names


def verify(apk, variant="universal"):
    if variant not in ("universal", "arm64-v8a"):
        raise ValueError("Unknown distribution ABI")
    abis = ("arm64-v8a",) if variant == "arm64-v8a" else ABIS
    with ZipFile(apk) as archive:
        for name in pinned_files():
            pinned = subprocess.check_output(
                ["git", "-C", str(ASSET_DIRECTORY), "show", "HEAD:" + name])
            entry = "assets/futo-swipe/" + name
            actual = archive.read(entry)
            if pinned.startswith(b"version https://git-lfs.github.com/spec/v1\n"):
                version, oid, size = pinned.splitlines()
                if (oid != b"oid sha256:" + hashlib.sha256(actual).hexdigest().encode()
                        or size != b"size " + str(len(actual)).encode()):
                    raise SystemExit(f"FUTO model does not match pinned LFS bytes: {entry}")
            elif actual != pinned:
                raise SystemExit(f"FUTO metadata does not match pinned bytes: {entry}")
        for abi in abis:
            with archive.open(f"lib/{abi}/libswipe_jni.so") as library:
                if library.read(4) != b"\x7fELF":
                    raise SystemExit(f"FUTO JNI payload for {abi} is not an ELF library")
    print("Verified APK-bundled FUTO model, metadata, and JNI payloads")


if __name__ == "__main__":
    verify(sys.argv[1], sys.argv[2] if len(sys.argv) == 3 else "universal")
