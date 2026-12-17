#!/usr/bin/env python3
# Copyright (C) 2026 GeekPigeon
"""Verify release ABI-split APKs (+ universal APK) for IzzyOnDroid & GitHub Releases.

Checks each expected APK under an output directory:
  1. Expected ABI splits (armeabi-v7a, arm64-v8a, x86_64) + universal APK exist.
  2. Binary manifest metadata (via aapt2): applicationId, versionCode uniqueness
     and ABI ordering (universal < armeabi-v7a < arm64-v8a < x86_64), and native-code.
  3. Embedded lib/<abi>/ directories inside each APK match its target ABI(s).
  4. Per-ABI split APKs stay under IzzyOnDroid's 30 MB limit (default 30,000,000 B).
  5. No Google encrypted DEPENDENCY_INFO_BLOCK (0x504b4453) in APK Signing Block.
  6. Valid APK signature via apksigner (unless --allow-unsigned is passed).

Usage:
  python3 scripts/verify-release-apks.py [apk_dir] [--allow-unsigned] [--max-split-bytes N]
"""
import argparse
import os
import re
import shutil
import struct
import subprocess
import sys
import zipfile

EXPECTED_APP_ID = "io.geekpigeon.midiplayer"
SPLIT_ABIS = ("armeabi-v7a", "arm64-v8a", "x86_64")
ALL_TARGETS = ("universal",) + SPLIT_ABIS
# Strict decimal 30 MB (IzzyOnDroid's per-APK size rule of thumb).
DEFAULT_MAX_SPLIT_BYTES = 30_000_000
DEPENDENCY_INFO_BLOCK_ID = 0x504B4453
APK_SIG_BLOCK_MAGIC = b"APK Sig Block 42"

PKG_RE = re.compile(
    r"^package:\s+name='([^']+)'\s+versionCode='(\d+)'\s+versionName='([^']+)'",
    re.MULTILINE,
)
NATIVE_CODE_RE = re.compile(r"^native-code:\s+(.*)$", re.MULTILINE)


def find_build_tool(name):
    sdk = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT") or ""
    if sdk:
        bt_root = os.path.join(sdk, "build-tools")
        if os.path.isdir(bt_root):
            versions = sorted(os.listdir(bt_root), reverse=True)
            for ver in versions:
                for suffix in ("", ".exe", ".bat", ".cmd"):
                    cand = os.path.join(bt_root, ver, name + suffix)
                    if os.path.isfile(cand):
                        return cand
    found = shutil.which(name)
    if found:
        return found
    sys.stderr.write(f"verify-release-apks: {name} not found (set ANDROID_HOME or PATH)\n")
    sys.exit(2)


def find_apk_for_target(apk_dir, target):
    candidates = [
        f"app-{target}-release.apk",
        f"app-{target}-release-unsigned.apk",
    ]
    for name in candidates:
        p = os.path.join(apk_dir, name)
        if os.path.isfile(p):
            return p
    # Also support staged names like midipigeon-v1.2.0-arm64-v8a.apk
    matches = sorted(
        os.path.join(apk_dir, f)
        for f in os.listdir(apk_dir)
        if f.endswith(f"-{target}.apk")
    )
    if len(matches) == 1:
        return matches[0]
    return None


def inspect_signing_block_ids(apk_path):
    """Parse APK Signing Block v2 IDs; returns [] if unsigned / no v2 block."""
    with open(apk_path, "rb") as f:
        f.seek(0, os.SEEK_END)
        file_size = f.tell()
        # Locate ZIP End of Central Directory (max comment 65535 + 22 bytes).
        search_len = min(file_size, 65557)
        f.seek(file_size - search_len)
        tail = f.read(search_len)
        eocd_pos = tail.rfind(b"PK\x05\x06")
        if eocd_pos < 0 or len(tail) - eocd_pos < 22:
            raise ValueError("ZIP EOCD not found")
        cd_offset = struct.unpack_from("<I", tail, eocd_pos + 16)[0]
        if cd_offset < 24:
            return []
        f.seek(cd_offset - 24)
        footer_size, magic = struct.unpack("<Q16s", f.read(24))
        if magic != APK_SIG_BLOCK_MAGIC:
            return []
        block_start = cd_offset - footer_size - 8
        if block_start < 0:
            return []
        f.seek(block_start)
        header_size = struct.unpack("<Q", f.read(8))[0]
        if header_size != footer_size:
            return []
        pairs_len = footer_size - 24
        data = f.read(pairs_len)
        ids = []
        pos = 0
        while pos + 12 <= len(data):
            pair_len = struct.unpack_from("<Q", data, pos)[0]
            if pair_len < 4 or pos + 8 + pair_len > len(data):
                break
            block_id = struct.unpack_from("<I", data, pos + 8)[0]
            ids.append(block_id)
            pos += 8 + pair_len
        return ids


def inspect_zip_abis(apk_path):
    abis = set()
    midipigeon_abis = set()
    with zipfile.ZipFile(apk_path, "r") as zf:
        for name in zf.namelist():
            parts = name.split("/")
            if len(parts) >= 3 and parts[0] == "lib" and parts[2].endswith(".so"):
                abis.add(parts[1])
                if parts[2] == "libmidipigeon.so":
                    midipigeon_abis.add(parts[1])
    return sorted(abis), sorted(midipigeon_abis)


def dump_badging(aapt2, apk_path):
    res = subprocess.run(
        [aapt2, "dump", "badging", apk_path],
        capture_output=True,
        text=True,
        encoding="utf-8",
        errors="replace",
    )
    if res.returncode != 0:
        raise RuntimeError(f"aapt2 dump badging failed: {res.stderr.strip()}")
    m = PKG_RE.search(res.stdout)
    if not m:
        raise RuntimeError("aapt2 output missing package header")
    app_id, vcode_str, vname = m.group(1), m.group(2), m.group(3)
    nc_match = NATIVE_CODE_RE.search(res.stdout)
    native_codes = re.findall(r"'([^']+)'", nc_match.group(1)) if nc_match else []
    return app_id, int(vcode_str), vname, sorted(native_codes)


def verify_signature(apksigner, apk_path):
    res = subprocess.run(
        [apksigner, "verify", "--print-certs", apk_path],
        capture_output=True,
        text=True,
        encoding="utf-8",
        errors="replace",
    )
    return res.returncode == 0, (res.stdout + res.stderr).strip()


def main():
    parser = argparse.ArgumentParser(description="Verify release ABI-split APKs.")
    parser.add_argument(
        "apk_dir",
        nargs="?",
        default=os.path.join("app", "build", "outputs", "apk", "release"),
        help="Directory containing release APKs",
    )
    parser.add_argument(
        "--allow-unsigned",
        action="store_true",
        help="Do not fail if APKs are unsigned (for local verification without keystore)",
    )
    parser.add_argument(
        "--max-split-bytes",
        type=int,
        default=DEFAULT_MAX_SPLIT_BYTES,
        help="Max allowed size in bytes for each per-ABI split APK (default: 30000000)",
    )
    args = parser.parse_args()

    if not os.path.isdir(args.apk_dir):
        sys.stderr.write(f"verify-release-apks: directory not found: {args.apk_dir}\n")
        sys.exit(2)

    aapt2 = find_build_tool("aapt2")
    apksigner = None if args.allow_unsigned else find_build_tool("apksigner")

    errors = []
    vcodes = {}
    vnames = set()

    print(f"{'TARGET':<13} {'VCODE':<8} {'VNAME':<8} {'SIZE (MB)':>9}  {'ABIS':<32} FILE")
    print("-" * 96)

    for target in ALL_TARGETS:
        apk_path = find_apk_for_target(args.apk_dir, target)
        if not apk_path:
            errors.append(f"Missing APK for target '{target}' in {args.apk_dir}")
            continue

        size_bytes = os.path.getsize(apk_path)
        size_mb = size_bytes / (1024 * 1024)

        try:
            app_id, vcode, vname, manifest_abis = dump_badging(aapt2, apk_path)
        except RuntimeError as e:
            errors.append(f"{target}: {e}")
            continue

        zip_abis, midipigeon_abis = inspect_zip_abis(apk_path)
        vcodes[target] = vcode
        vnames.add(vname)

        print(
            f"{target:<13} {vcode:<8} {vname:<8} {size_mb:>9.2f}  "
            f"{','.join(zip_abis) or '<none>':<32} {os.path.basename(apk_path)}"
        )

        if app_id != EXPECTED_APP_ID:
            errors.append(f"{target}: unexpected applicationId '{app_id}' (expected '{EXPECTED_APP_ID}')")

        expected_abis = sorted(SPLIT_ABIS) if target == "universal" else [target]
        if zip_abis != expected_abis:
            errors.append(f"{target}: zip lib/ ABIs {zip_abis} != expected {expected_abis}")
        if midipigeon_abis != expected_abis:
            errors.append(
                f"{target}: libmidipigeon.so ABIs {midipigeon_abis} != expected {expected_abis}"
            )
        if manifest_abis != expected_abis:
            errors.append(f"{target}: manifest native-code {manifest_abis} != expected {expected_abis}")

        if target != "universal" and size_bytes > args.max_split_bytes:
            errors.append(
                f"{target}: size {size_bytes:,} B ({size_mb:.2f} MiB) exceeds "
                f"limit {args.max_split_bytes:,} B"
            )

        sig_ids = inspect_signing_block_ids(apk_path)
        if DEPENDENCY_INFO_BLOCK_ID in sig_ids:
            errors.append(
                f"{target}: APK contains Google DEPENDENCY_INFO_BLOCK (0x504b4453)"
            )

        if not args.allow_unsigned:
            ok, out = verify_signature(apksigner, apk_path)
            if not ok:
                errors.append(f"{target}: apksigner verify failed: {out}")

    if len(vnames) > 1:
        errors.append(f"Mismatched versionName across outputs: {sorted(vnames)}")

    if len(vcodes) == len(ALL_TARGETS):
        ordered = [vcodes[t] for t in ALL_TARGETS]
        if len(set(ordered)) != len(ALL_TARGETS):
            errors.append(f"Duplicate versionCodes across outputs: {vcodes}")
        elif ordered != sorted(ordered):
            errors.append(
                f"Expected strict ordering universal < armeabi-v7a < arm64-v8a < x86_64, got {vcodes}"
            )

    if errors:
        print("\nFAIL:", file=sys.stderr)
        for err in errors:
            print(f"  - {err}", file=sys.stderr)
        sys.exit(1)

    print("\nverify-release-apks: ALL CHECKS PASSED")


if __name__ == "__main__":
    main()
