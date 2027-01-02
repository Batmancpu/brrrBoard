#!/usr/bin/env python3
"""Review gate for offline model data and its readers. No device or user data."""
import argparse
import hashlib
import json
from pathlib import Path
import subprocess

ROOT = Path(__file__).resolve().parents[1]
GRAPH = "tools/offline-model-graph.json"
JAVA = "app/src/main/java/helium314/keyboard/latin/"
# Interfaces are reviewed descriptions of the actual readers. Source fingerprints
# force review even when a change leaves model bytes unchanged.
SPECS = {
    "futo": {
        "id": "futo-swipe-jni-v1.1", "dependencies": [],
        "inputs": "Normalized keyboard coordinates and token context, as defined by JNI",
        "outputs": "Ranked word candidates",
        "sources": [JAVA + "brain/FutoModelStore.kt", JAVA + "brain/FutoSwipeRuntime.kt",
                    JAVA + "brain/FutoSwipeTrie.java", JAVA + "brain/FutoModelSmoke.kt",
                    JAVA + "brain/FutoStageSmoke.kt", JAVA + "voice/BoardModelSelfTest.kt",
                    JAVA + "brain/BrSuggestionBrain.java", JAVA + "brain/BrHybridRankingPolicy.java", "app/src/main/jni/brrfutotrie",
                    "app/src/main/assets/offline-futo-manifest.json"],
        "pins": ["futo"],
    },
    "voice": {
        "id": "fluid-speech-pro-int8-v1", "dependencies": ["voice_runtime", "audio"],
        "inputs": "16 kHz PCM, 80-dimensional features; Sherpa TDT encoder, decoder and joiner",
        "outputs": "English transcript and token metadata",
        "sources": [JAVA + "voice/VoiceModelManifest.kt", JAVA + "voice/VoiceModelInstaller.kt",
                    JAVA + "voice/OfflineVoiceEngine.kt", JAVA + "voice/BoardModelSelfTest.kt",
                    JAVA + "voice/VoiceModelSmoke.kt", JAVA + "voice/VoiceStageProbe.kt",
                    JAVA + "voice/FullApkModelImport.kt", JAVA + "voice/ArchiveSafety.java",
                    JAVA + "voice/BoardModelRecovery.kt", JAVA + "voice/VoiceModelChoice.kt",
                    JAVA + "voice/BrrBrainStreamService.kt", JAVA + "voice/PrivateVoiceStreamingPipeline.kt",
                    "tools/offline-fluid-pro-voice-model.lock",
                    "tools/prepare-fluid-pro-voice-pack.sh"],
        "pins": ["voice"],
    },
    "voice_runtime": {
        "id": "sherpa-runtime-v1", "dependencies": [],
        "inputs": "Pinned Sherpa ONNX native ABI and TDT tensors",
        "outputs": "Native recognition results",
        "sources": ["tools/fetch-board-sherpa-onnx.sh", "tools/fetch-board-voice-endpoints.sh",
                    "tools/fetch_pinned_archive.py"],
        "pins": ["runtime"],
    },
    "audio": {
        "id": "audio-endpoints-v1", "dependencies": ["voice_runtime"],
        "inputs": "16 kHz mono PCM; VAD and bounded endpoint windows",
        "outputs": "Speech activity, endpoint and enhanced PCM",
        "sources": [JAVA + "voice/PrivatePcmBuffer.kt", JAVA + "voice/PrivateVoiceEndpointDetector.kt",
                    JAVA + "voice/PrivateGtcrnDenoiser.kt", JAVA + "voice/BrrCleanSpeechProtection.kt",
                    JAVA + "voice/BrrCleanVoiceService.kt", JAVA + "voice/VoiceCaptureNoiseReduction.kt",
                    JAVA + "voice/BrrBrainBlockAssembler.kt",
                    "tools/fetch-board-gtcrn.sh", "tools/fetch-board-brrclean.sh",
                    "tools/fetch-board-voice-endpoints.sh", "app/src/main/jni/voiceendpoint",
                    "app/src/main/jni/brrclean"],
        "pins": ["audio"],
    },
    "context": {
        "id": "brr-context-1", "dependencies": [],
        "inputs": "Bounded English and Roman Hindi token context",
        "outputs": "Ranked contextual candidates",
        "sources": [JAVA + "brain/BrOfflineContext.kt", JAVA + "brain/BrContextLmInt8.java",
                    "app/src/main/assets/contextlm/production.tsv"],
        "pins": [],
    },
    "consumer_inventory": {
        "id": "offline-consumers-v1", "dependencies": [],
        "inputs": "Reviewed application asset and storage access inventory",
        "outputs": "Release compatibility review boundary",
        "sources": ["tools/offline-consumers.json", "tools/verify_offline_consumers.py"],
        "pins": [],
    },
    "dictionary": {
        "id": "bundled-dictionaries-v1", "dependencies": [],
        "inputs": "Locale and prefix; English, British English and Roman Hindi",
        "outputs": "Dictionary candidates with basic offline fallback",
        "sources": ["app/src/main/java/com/android/inputmethod/latin/BinaryDictionary.java",
                    JAVA + "dictionary/ReadOnlyBinaryDictionary.java",
                    JAVA + "DictionaryFacilitator.java", "tools/clean_dictionary_assets.json",
                    "app/src/main/assets/dicts/main_en-US.dict",
                    "app/src/main/assets/dicts/main_en-GB.dict",
                    "app/src/main/assets/brrPersonal.tsv", "app/src/main/assets/brrPersonal_rules.tsv"],
        "pins": [],
    },
}


def file_hashes(path):
    p = ROOT / path
    if not p.exists():
        raise ValueError("Missing reviewed source: " + path)
    if p.is_dir():
        files = [ROOT / name for name in subprocess.check_output(
            ["git", "ls-files", "-z", "--", path], cwd=ROOT).decode().split("\0") if name]
        if not files:
            raise ValueError("No tracked sources: " + path)
    else:
        files = [p]
    h = hashlib.sha256()
    for file in files:
        name = file.relative_to(ROOT).as_posix().encode()
        h.update(len(name).to_bytes(4, "big"))
        h.update(name)
        h.update(hashlib.sha256(file.read_bytes()).digest())
    return h.hexdigest()


def current():
    futo = json.loads((ROOT / "app/src/main/assets/offline-futo-manifest.json").read_text())
    voice = [line.split("|")[1:] for line in (ROOT / "tools/offline-fluid-pro-voice-model.lock").read_text().splitlines()
             if line and not line.startswith("#")]
    return {"schema": 1, "pins": {"futo": futo, "voice": voice,
            "runtime": [file_hashes("tools/fetch-board-sherpa-onnx.sh"),
                        file_hashes("tools/fetch-board-voice-endpoints.sh")],
            "audio": [file_hashes("tools/fetch-board-gtcrn.sh"),
                      file_hashes("tools/fetch-board-brrclean.sh"),
                      file_hashes("tools/fetch-board-voice-endpoints.sh")]},
            "nodes": {key: {**spec, "source_hashes": {p: file_hashes(p) for p in spec["sources"]}}
                      for key, spec in SPECS.items()}}


def affected(old, new):
    if not old or old.get("schema") != 1:
        return sorted(new["nodes"])
    nodes = new["nodes"]
    changed = {key for key in set(old["nodes"]) | set(nodes)
               if old["nodes"].get(key) != nodes.get(key)}
    for key, node in nodes.items():
        if any(old.get("pins", {}).get(pin) != new["pins"].get(pin) for pin in node["pins"]):
            changed.add(key)
    while True:
        expanded = changed | {key for key, node in nodes.items() if set(node["dependencies"]) & changed}
        if expanded == changed:
            return sorted(changed)
        changed = expanded


def reviewed_inventory_migration(base, old, new):
    """Prove a list-to-hashed-inventory migration leaves every reader unchanged.

    The original inventory records paths and access categories. Compare each
    current fingerprint with the exact published source before permitting
    reuse. Any other inventory or runtime change remains a full update.
    """
    if not old or affected(old, new) != ["consumer_inventory"]:
        return False
    try:
        previous = json.loads(subprocess.check_output(
            ["git", "show", base + ":tools/offline-consumers.json"], cwd=ROOT, text=True))
        current = json.loads((ROOT / "tools/offline-consumers.json").read_text())
        if {k: v for k, v in previous.items() if k != "consumers"} != {
                k: v for k, v in current.items() if k != "consumers"}:
            return False
        before, after = previous["consumers"], current["consumers"]
        if before.keys() != after.keys():
            return False
        for path, access in before.items():
            if not isinstance(access, list) or after[path]["access"] != access:
                return False
            raw = subprocess.check_output(["git", "show", base + ":" + path], cwd=ROOT)
            digest = hashlib.sha256(raw.decode("utf-8", errors="replace").encode()).hexdigest()
            if digest != after[path]["sha256"]:
                return False
        return True
    except (KeyError, ValueError, TypeError, subprocess.CalledProcessError):
        return False


def validate_transition(old, new):
    if not old or old.get("schema") != 1:
        return
    for key, node in new["nodes"].items():
        prior = old["nodes"].get(key)
        if not prior or prior["id"] != node["id"]:
            continue
        if (prior["inputs"] != node["inputs"] or prior["outputs"] != node["outputs"] or
                any(old["pins"].get(pin) != new["pins"].get(pin) for pin in node["pins"])):
            raise ValueError("Changed model contract requires a new generation: " + key)


def validate_graph(graph):
    for key, node in graph["nodes"].items():
        if not set(node["dependencies"]) <= set(graph["nodes"]):
            raise ValueError("Unknown dependency: " + key)
        if not set(node["pins"]) <= set(graph["pins"]):
            raise ValueError("Unknown pin: " + key)


if __name__ == "__main__":
    p = argparse.ArgumentParser()
    p.add_argument("--refresh", action="store_true", help="Write fingerprints after reviewing interfaces and dependencies")
    p.add_argument("--base", help="Exact prior published commit")
    a = p.parse_args()
    now = current()
    validate_graph(now)
    target = ROOT / GRAPH
    if a.refresh:
        target.write_text(json.dumps(now, sort_keys=True, indent=2) + "\n")
    else:
        if not target.exists() or json.loads(target.read_text()) != now:
            raise SystemExit("Offline model readers changed. Review the contract before refreshing fingerprints.")
        if a.base:
            result = subprocess.run(["git", "show", a.base + ":" + GRAPH], cwd=ROOT, capture_output=True, text=True)
            old = json.loads(result.stdout) if result.returncode == 0 else None
            validate_transition(old, now)
            changed = affected(old, now)
            inventory_only = reviewed_inventory_migration(a.base, old, now)
            print(json.dumps({"baseline_reviewed": old is not None, "affected": changed,
                              "reviewed_inventory_migration": inventory_only,
                              "lightweight_approved": old is not None and (not changed or inventory_only)}, sort_keys=True))
