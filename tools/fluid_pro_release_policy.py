#!/usr/bin/env python3
"""Recognize the one-time production bootstrap by immutable release metadata."""
import json
import re
import sys

TITLE = "BRR board fluid pro engine"
MARKER = "<!-- brrboard-fluid-pro-bootstrap-v1 -->"
MODEL_BYTES = 727_877_572

def bootstrap_tag(releases):
    if not isinstance(releases, list):
        raise ValueError("Invalid release list")
    if releases and isinstance(releases[0], list):
        releases = [release for page in releases for release in page]
    found = []
    for release in releases:
        if not isinstance(release, dict):
            raise ValueError("Invalid release metadata")
        body = release.get("body") or ""
        if release.get("name") != TITLE and MARKER not in body:
            continue
        tag = release.get("tag_name") or ""
        sha = release.get("target_commitish") or ""
        assets = release.get("assets") or []
        names = {"brrBoard.apk", f"brrBoard_arm64-v8a_{tag[1:]}.apk", f"brrBoard_universal_{tag[1:]}.apk"}
        apk = [a for a in assets if a.get("name") in names]
        def valid_asset(a):
            digest = a.get("digest")
            return (isinstance(digest, str) and re.fullmatch(r"sha256:[a-f0-9]{64}", digest)
                    and a.get("size", 0) > MODEL_BYTES
                    and f"APK SHA-256: {digest[7:]}." in body)
        if (release.get("name") != TITLE or MARKER not in body
                or release.get("draft") is not False or release.get("prerelease") is not False
                or not re.fullmatch(r"v1\.0\.[0-9]+", tag)
                or not re.fullmatch(r"[0-9a-f]{40}", sha)
                or not apk or len({a.get("name") for a in apk}) != len(apk)
                or not all(valid_asset(a) for a in apk)
                or (any(a.get("name") == "brrBoard.apk" for a in apk) and len(apk) != 1)):
            raise ValueError("Incomplete or inconsistent Fluid Pro bootstrap publication; refusing to consume authorization")
        found.append(tag)
    if len(found) > 1:
        raise ValueError("Multiple bootstrap releases")
    return found[0] if found else ""

if __name__ == "__main__":
    with open(sys.argv[1], encoding="utf-8") as stream:
        print(bootstrap_tag(json.load(stream)))
