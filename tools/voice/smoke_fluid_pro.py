#!/usr/bin/env python3
"""Run native CPU recognition against deterministic synthetic speech; not a WER benchmark."""
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import wave
import numpy as np
from benchmark_parakeet_pair import make_recognizer, decode, normalize, distance

def main(model):
    recognizer = make_recognizer(model, 2)
    phrase = "this is an offline speech recognition test"
    with tempfile.TemporaryDirectory() as directory:
        wav = Path(directory) / "fixture.wav"
        subprocess.run(["espeak-ng", "-v", "en-in", "-s", "150", "-w", str(wav), phrase], check=True)
        with wave.open(str(wav), "rb") as stream:
            assert stream.getnchannels() == 1 and stream.getsampwidth() == 2
            rate = stream.getframerate()
            pcm = np.frombuffer(stream.readframes(stream.getnframes()), dtype="<i2").astype(np.float32) / 32768
        positions = np.arange(int(len(pcm) * 16000 / rate)) * rate / 16000
        samples = np.interp(positions, np.arange(len(pcm)), pcm).astype(np.float32)
        transcript = decode(recognizer, samples)
        reference = normalize(phrase)
        actual = normalize(transcript)
        errors = distance(reference, actual)
        assert actual and errors <= 4, "Fluid Pro did not produce usable English on smoke fixture"
        print(json.dumps({"fixture": "synthetic English", "words": len(reference),
                          "errors": errors, "native_cpu_smoke": "passed"}))

if __name__ == "__main__":
    main(Path(sys.argv[1]))
