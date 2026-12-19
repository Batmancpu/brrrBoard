#!/usr/bin/env python3
"""Verify the signed recovery record against the controlled build inputs."""
import json
import sys
from zipfile import ZipFile
from generate_board_recovery_record import record

if __name__ == "__main__":
    apk, build, revision = sys.argv[1:]
    with ZipFile(apk) as archive:
        if json.loads(archive.read("assets/board-recovery.json")) != record(int(build), revision):
            raise SystemExit("Recovery record does not match this release")
