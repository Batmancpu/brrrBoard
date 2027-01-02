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


PAGE_16K = 0x4000
PT_LOAD = 1


def pt_load_issues(data, entry_name):
    """Return list of human-readable 16 KB PT_LOAD alignment/congruence defects."""
    issues = []
    if len(data) < 52 or data[:4] != b"\x7fELF" or data[5] != 1:
        return [f"invalid ELF header: {entry_name}"]
    elf_class = data[4]
    if elf_class == 2:
        if len(data) < 64:
            return [f"truncated ELF64 header: {entry_name}"]
        phoff, = struct.unpack_from("<Q", data, 32)
        phentsize, phnum = struct.unpack_from("<HH", data, 54)
        for i in range(phnum):
            off = phoff + i * phentsize
            if off + 56 > len(data):
                issues.append(f"truncated ELF64 phdr[{i}]: {entry_name}")
                break
            p_type, = struct.unpack_from("<I", data, off)
            if p_type != PT_LOAD:
                continue
            p_offset, p_vaddr = struct.unpack_from("<QQ", data, off + 8)
            p_align, = struct.unpack_from("<Q", data, off + 48)
            if p_align < PAGE_16K:
                issues.append(f"{entry_name} phdr[{i}] p_align=0x{p_align:x} < 0x{PAGE_16K:x}")
            if (p_offset % PAGE_16K) != (p_vaddr % PAGE_16K):
                issues.append(
                    f"{entry_name} phdr[{i}] incongruent p_offset=0x{p_offset:x} p_vaddr=0x{p_vaddr:x}"
                )
    elif elf_class == 1:
        phoff, = struct.unpack_from("<I", data, 28)
        phentsize, phnum = struct.unpack_from("<HH", data, 42)
        for i in range(phnum):
            off = phoff + i * phentsize
            if off + 32 > len(data):
                issues.append(f"truncated ELF32 phdr[{i}]: {entry_name}")
                break
            p_type, p_offset, p_vaddr = struct.unpack_from("<III", data, off)
            if p_type != PT_LOAD:
                continue
            p_align, = struct.unpack_from("<I", data, off + 28)
            if p_align < PAGE_16K:
                issues.append(f"{entry_name} phdr[{i}] p_align=0x{p_align:x} < 0x{PAGE_16K:x}")
            if (p_offset % PAGE_16K) != (p_vaddr % PAGE_16K):
                issues.append(
                    f"{entry_name} phdr[{i}] incongruent p_offset=0x{p_offset:x} p_vaddr=0x{p_vaddr:x}"
                )
    return issues


def verify(apk, variant, *, report_pt_load=False, strict_pt_load=False):
    if variant not in ("arm64-v8a", "universal"):
        raise ValueError("Unknown distribution ABI")
    expected = {"arm64-v8a"} if variant == "arm64-v8a" else set(ABIS)
    seen = defaultdict(set)
    totals = defaultdict(int)
    load_issues = []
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
            if (report_pt_load or strict_pt_load) and abi in ("arm64-v8a", "x86_64"):
                data = archive.read(entry)
                header = data[:64]
            else:
                with archive.open(entry) as lib:
                    header = lib.read(64)
                data = None
            if len(header) < 52 or header[:4] != b"\x7fELF" or header[5] != 1:
                raise ValueError(f"Invalid ELF: {entry.filename}")
            if (header[4], struct.unpack_from("<H", header, 18)[0]) != ABIS[abi]:
                raise ValueError(f"Wrong ELF architecture: {entry.filename}")
            if data is not None:
                load_issues.extend(pt_load_issues(data, entry.filename))
        if set(seen) != expected:
            raise ValueError(f"Expected {sorted(expected)}, found {sorted(seen)}")
        for abi in expected:
            required = CORE | (ARM64_ASR if abi == "arm64-v8a" else set())
            if required - seen[abi]:
                raise ValueError(f"Missing {abi} libraries: {sorted(required - seen[abi])}")
    print("Verified native compressed bytes:", dict(sorted(totals.items())))
    if load_issues:
        for issue in load_issues:
            print(f"::warning::16KB ELF PT_LOAD issue: {issue}")
        if strict_pt_load:
            raise ValueError(f"Found {len(load_issues)} 16 KB ELF PT_LOAD issue(s)")
        print(f"16KB ELF PT_LOAD audit: {len(load_issues)} issue(s) reported (non-blocking until WebP libs fixed)")
    elif report_pt_load or strict_pt_load:
        print("Verified 16KB ELF PT_LOAD alignment and congruence for arm64-v8a/x86_64.")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("apk")
    parser.add_argument("variant", choices=("arm64-v8a", "universal"))
    parser.add_argument("--report-pt-load", action="store_true")
    parser.add_argument("--strict-pt-load", action="store_true")
    args = parser.parse_args()
    verify(args.apk, args.variant,
           report_pt_load=args.report_pt_load,
           strict_pt_load=args.strict_pt_load)
