import struct
import tempfile
import unittest
import zipfile
from pathlib import Path
from verify_distribution_abi import ABIS, CORE, ARM64_ASR, verify


class DistributionAbiTest(unittest.TestCase):
    def make(self, abis, missing=None, wrong=None):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        path = Path(temp.name) / "fake.apk"
        with zipfile.ZipFile(path, "w") as apk:
            for abi in abis:
                for lib in CORE | (ARM64_ASR if abi == "arm64-v8a" else set()):
                    if (abi, lib) == missing:
                        continue
                    kind, machine = ABIS["x86"] if (abi, lib) == wrong else ABIS[abi]
                    header = bytearray(64)
                    header[:6] = b"\x7fELF" + bytes((kind, 1))
                    struct.pack_into("<H", header, 18, machine)
                    apk.writestr(f"lib/{abi}/{lib}", header)
        return path

    def test_valid_variants(self):
        verify(self.make(["arm64-v8a"]), "arm64-v8a")
        verify(self.make(ABIS), "universal")

    def test_wrong_or_missing_abi(self):
        for abis, variant in ((ABIS, "arm64-v8a"), (["arm64-v8a"], "universal")):
            with self.assertRaises(ValueError):
                verify(self.make(abis), variant)

    def test_missing_or_wrong_native_library(self):
        for kwargs in ({"missing": ("arm64-v8a", "libonnxruntime.so")},
                       {"wrong": ("arm64-v8a", "libjni_latinime.so")}):
            with self.assertRaises(ValueError):
                verify(self.make(["arm64-v8a"], **kwargs), "arm64-v8a")
