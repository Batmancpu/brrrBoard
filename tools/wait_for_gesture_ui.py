#!/usr/bin/env python3
"""Require an uncontested Android HOME window before installing test APKs."""
import os
from pathlib import Path
import re
import subprocess
import time


class BootNotReady(RuntimeError):
    pass


class UnexpectedAnr(RuntimeError):
    pass


def adb(*args):
    return subprocess.run(
        ("adb", *args), stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
        text=True, check=True, timeout=12,
    ).stdout


def parse_home(output):
    for line in reversed(output.splitlines()):
        name = line.strip()
        if re.fullmatch(r"[\w.]+/[\w.$]+", name) and "FallbackHome" not in name:
            return name.split("/", 1)[0]
    return None


def focused_home(output, package):
    return all(any(f" {package}/" in entry for entry in re.findall(
        rf"^\s*{kind}=(.*)$", output, re.MULTILINE,
    )) for kind in ("mCurrentFocus", "mFocusedApp"))


def reject_anrs(events, home):
    launcher_event = None
    for line in events.splitlines():
        if not re.search(r"\bam_anr\s*:", line):
            continue
        # Android's am_anr event begins [user, pid, package, ...].
        parsed = re.search(r"\bam_anr\s*:\s*\[\s*\d+\s*,\s*\d+\s*,\s*([\w.]+)\s*,", line)
        package = parsed.group(1) if parsed else None
        if package is None or package != home:
            raise UnexpectedAnr("ANR from an unrecognized or non-HOME process: " + line)
        launcher_event = line
    if launcher_event is not None:
        raise BootNotReady("HOME ANR before installing any test APK: " + launcher_event)


def wait_for_home(emit, previous_boot=None, seconds=145):
    deadline = time.monotonic() + seconds
    stable = 0
    unlocked_boot = None
    previous_home = None
    latest = "waiting for adb"
    while time.monotonic() < deadline:
        try:
            boot = adb("shell", "cat", "/proc/sys/kernel/random/boot_id").strip()
            ready = adb("shell", "getprop", "sys.boot_completed").strip() == "1"
            if not ready or not boot or boot == previous_boot:
                stable = 0
                latest = "waiting for a completed, new guest boot"
                time.sleep(2)
                continue
            if unlocked_boot != boot:
                adb("shell", "wm", "dismiss-keyguard")
                unlocked_boot = boot
            home = parse_home(adb("shell", "cmd", "package", "resolve-activity",
                                  "--brief", "-a", "android.intent.action.MAIN",
                                  "-c", "android.intent.category.HOME"))
            reject_anrs(adb("logcat", "-b", "events", "-d", "-s", "am_anr"), home)
            focused = home and focused_home(adb("shell", "dumpsys", "window"), home)
            if home != previous_home:
                stable = 0
                previous_home = home
            stable = stable + 1 if focused else 0
            latest = f"HOME={home}, focused={bool(focused)}, stable samples={stable}"
            if stable >= 3:
                emit(latest)
                return
        except (subprocess.SubprocessError, OSError) as exc:
            stable = 0
            latest = str(exc)
        time.sleep(2)
    raise BootNotReady("Android did not reach stable HOME: " + latest)


def main():
    path = Path(os.environ.get("RUNNER_TEMP", "/tmp")) / "gesture-evidence"
    path.mkdir(parents=True, exist_ok=True)
    with (path / "emulator-readiness.txt").open("w", encoding="utf-8") as receipt:
        def emit(line):
            print(line, flush=True)
            print(line, file=receipt, flush=True)
        try:
            try:
                wait_for_home(emit)
            except BootNotReady as exc:
                previous = adb("shell", "cat", "/proc/sys/kernel/random/boot_id").strip()
                if not previous:
                    raise BootNotReady("Cannot prove identity of previous boot") from exc
                emit(str(exc))
                emit("Retry once before installing any tests; require a different boot ID.")
                adb("reboot")
                wait_for_home(emit, previous_boot=previous, seconds=140)
        except (BootNotReady, UnexpectedAnr, subprocess.SubprocessError, OSError) as exc:
            emit(str(exc))
            return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
