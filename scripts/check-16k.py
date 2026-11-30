# Copyright (C) 2026 GeekPigeon
#!/usr/bin/env python3
"""16KB LOAD-segment alignment check for every produced .so (plan 3.2 / contract E).

For each .so under native/dist/<abi>/ and app/src/main/jniLibs/<abi>/, every
LOAD segment's Align must be 0x4000 (16384), i.e. what
`readelf -lW <lib>.so | grep LOAD | awk '{print $NF}'` reports.

Usage: python3 scripts/check-16k.py [dir ...]   (defaults to the two dirs above)
Exit code 0 = all PASS, 1 = at least one FAIL, 2 = nothing to check.
"""
import os
import re
import subprocess
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
READELF_CANDIDATES = [
    os.environ.get("READELF", ""),
    os.path.join(
        os.environ.get("ANDROID_HOME", ""),
        "ndk", "27.0.12077973",
        "toolchains", "llvm", "prebuilt", "windows-x86_64", "bin",
        "llvm-readelf.exe",
    ),
    "readelf",
    "llvm-readelf",
]
LOAD_RE = re.compile(r"^\s*LOAD\s+.*\s(0x[0-9a-fA-F]+)\s*$")


def find_readelf():
    for cand in READELF_CANDIDATES:
        if cand and (os.path.isfile(cand) or shutil_which(cand)):
            return cand
    sys.stderr.write("check-16k: no readelf found (set READELF)\n")
    sys.exit(2)


def shutil_which(cmd):
    for d in os.environ.get("PATH", "").split(os.pathsep):
        p = os.path.join(d, cmd)
        if os.path.isfile(p):
            return p
        for ext in (".exe", ""):
            if os.path.isfile(p + ext):
                return p + ext
    return None


def check_one(readelf, path):
    out = subprocess.run(
        [readelf, "-lW", path], capture_output=True, text=True
    ).stdout
    aligns = []
    for line in out.splitlines():
        m = LOAD_RE.match(line)
        if m:
            aligns.append(int(m.group(1), 16))
    return aligns


def main():
    dirs = sys.argv[1:] or [
        os.path.join(ROOT, "native", "dist"),
        os.path.join(ROOT, "app", "src", "main", "jniLibs"),
    ]
    readelf = find_readelf()
    libs = []
    for d in dirs:
        for base, _dirs, files in os.walk(d):
            for f in files:
                if f.endswith(".so"):
                    libs.append(os.path.join(base, f))
    libs.sort()
    if not libs:
        sys.stderr.write("check-16k: no .so files found\n")
        sys.exit(2)

    fails = 0
    segs = 0
    for so in libs:
        aligns = check_one(readelf, so)
        segs += len(aligns)
        bad = [hex(a) for a in aligns if a != 0x4000]
        if aligns and not bad:
            print(f"PASS {so} ({len(aligns)} LOAD segments)")
        else:
            fails += 1
            if not aligns:
                print(f"FAIL {so} (no LOAD segments found)")
            else:
                print(f"FAIL {so} (alignments: {' '.join(bad)})")
    print(f"check-16k: {len(libs)} libraries, {segs} LOAD segments checked")
    sys.exit(1 if fails else 0)


if __name__ == "__main__":
    main()
