#!/usr/bin/env bash
# Copyright (C) 2026 GeekPigeon
# 16KB LOAD-segment alignment check for every produced .so (plan §3.2 / contract E):
#   readelf -lW <lib>.so | grep LOAD | awk '{print $NF}'  must be 0x4000 for all.
# Usage: check_align.sh [dir ...]   (defaults to native/dist and app/src/main/jniLibs)
set -euo pipefail

NATIVE_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT="$(cd "$NATIVE_DIR/.." && pwd)"

READELF="${READELF:-}"
if [ -z "$READELF" ]; then
    NDK="${ANDROID_HOME:+$ANDROID_HOME/ndk/27.0.12077973}"
    if [ -n "$NDK" ] && [ -x "$NDK/toolchains/llvm/prebuilt/windows-x86_64/bin/llvm-readelf.exe" ]; then
        READELF="$NDK/toolchains/llvm/prebuilt/windows-x86_64/bin/llvm-readelf.exe"
    elif [ -n "$NDK" ] && [ -x "$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-readelf" ]; then
        READELF="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-readelf"
    elif command -v readelf >/dev/null 2>&1; then
        READELF="readelf"
    else
        echo "check_align: no readelf found (set READELF)" >&2
        exit 2
    fi
fi

dirs=("$@")
if [ ${#dirs[@]} -eq 0 ]; then
    dirs=("$NATIVE_DIR/dist" "$ROOT/app/src/main/jniLibs")
fi

fail=0
lib_count=0
seg_count=0
while IFS= read -r -d '' so; do
    lib_count=$((lib_count + 1))
    bad="$( "$READELF" -lW "$so" | awk '$1 == "LOAD" && $NF != "0x4000" {print $NF}' )"
    n_load="$( "$READELF" -lW "$so" | awk '$1 == "LOAD"' | wc -l )"
    seg_count=$((seg_count + n_load))
    if [ -z "$bad" ] && [ "$n_load" -gt 0 ]; then
        echo "PASS $so ($n_load LOAD segments)"
    else
        if [ "$n_load" -eq 0 ]; then
            echo "FAIL $so (no LOAD segments found)"
        else
            echo "FAIL $so (alignments: $(echo "$bad" | tr '\n' ' '))"
        fi
        fail=1
    fi
done < <(find "${dirs[@]}" -type f -name '*.so' -print0 2>/dev/null | sort -z)

echo "check_align: $lib_count libraries, $seg_count LOAD segments checked"
if [ "$lib_count" -eq 0 ]; then
    echo "check_align: no .so files found" >&2
    exit 2
fi
exit $fail
