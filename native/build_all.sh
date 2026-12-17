#!/usr/bin/env bash
# Copyright (C) 2026 GeekPigeon
# MIDIPigeon native build pipeline (T0.2, W-native).
#
# Cross-compiles the full dependency chain for Android (3 ABIs) and produces
# libmidipigeon.so plus its shared-library dependencies:
#
#   libffi, pcre2, GNU libiconv, stub-libintl  (static, folded into glib)
#   glib 2.80            (meson, cross file -> shared)
#   libogg, libvorbis    (autotools, shared)
#   libsndfile           (cmake, shared, ogg/vorbis only)
#   FluidSynth 2.4       (cmake, shared, all desktop backends off)
#   Oboe                 (cmake, static)
#   midipigeon_bridge    (cmake, shared -> libmidipigeon.so)
#
# Products are collected into native/dist/<abi>/ (named by SONAME) and copied
# into app/src/main/jniLibs/<abi>/. 16KB LOAD alignment is enforced via
# -DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON (contract E) and verified by
# check_align.sh.
#
# Usage:
#   native/build_all.sh              # all ABIs (parallel), then install to jniLibs
#   ABIS="arm64-v8a" native/build_all.sh    # subset
#   SKIP_LIBS=1                      # only rebuild bridge + collect
set -euo pipefail

# --------------------------------------------------------------------------
# Config
# --------------------------------------------------------------------------
NATIVE_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT="$(cd "$NATIVE_DIR/.." && pwd)"
SRC="$NATIVE_DIR/src"
TARBALLS="$NATIVE_DIR/tarballs"
BUILD_ROOT="$NATIVE_DIR/build"
PREFIX_ROOT="$NATIVE_DIR/prefix"
DIST_ROOT="$NATIVE_DIR/dist"
JNILIBS="$ROOT/app/src/main/jniLibs"

# Host portability: the pipeline runs on Windows Git Bash (development) and on
# Linux (CI runners, WSL). HOST_EXE is the NDK tool suffix ('' on Linux), and
# the cygpath/MSYS-only machinery is bypassed where absent.
HOST_EXE=""
if [ "$(uname -s)" = "Linux" ]; then
    NDK_PREBUILT="linux-x86_64"
else
    HOST_EXE=".exe"
    NDK_PREBUILT="windows-x86_64"
fi

ANDROID_HOME="${ANDROID_HOME:?ANDROID_HOME not set}"
NDK="$ANDROID_HOME/ndk/27.0.12077973"
NDKBIN="$NDK/toolchains/llvm/prebuilt/$NDK_PREBUILT/bin"
SYSROOT="$NDKBIN/../sysroot"
CMAKE="$ANDROID_HOME/cmake/3.22.1/bin/cmake$HOST_EXE"
[ -x "$CMAKE" ] || CMAKE="$(command -v cmake)"
MESON="$(command -v meson)"
NINJA="$ANDROID_HOME/cmake/3.22.1/bin/ninja$HOST_EXE"
[ -x "$NINJA" ] || NINJA="$(command -v ninja)"
PKG_CONFIG="$(command -v pkg-config)"
[ -x "$PKG_CONFIG" ] || PKG_CONFIG="$(command -v pkg-config)$HOST_EXE"
READELF="$NDKBIN/llvm-readelf$HOST_EXE"
LLVM_STRIP="$NDKBIN/llvm-strip$HOST_EXE"
API=28

# Host C compiler for fluidsynth's gentables (build-machine tool): any native
# gcc/cc (MinGW on Windows, system gcc on Linux).
HOST_CC=""
UCRT64_POSIX=""
if [ -n "$HOST_EXE" ]; then
    for c in /c/msys64/ucrt64/bin/gcc.exe /c/msys64/mingw64/bin/gcc.exe; do
        [ -x "$c" ] && { HOST_CC="$c"; UCRT64_POSIX=/c/msys64/ucrt64/bin; break; }
    done
else
    for c in cc gcc; do
        command -v "$c" >/dev/null 2>&1 && { HOST_CC="$(command -v "$c")"; break; }
    done
fi
[ -n "$HOST_CC" ] || { echo "no host C compiler found (gentables)" >&2; exit 1; }

ABIS="${ABIS:-arm64-v8a armeabi-v7a x86_64}"

if command -v cygpath >/dev/null 2>&1; then
    m() { cygpath -m "$1"; }  # mixed Windows path for cmake/meson
    NDKBIN_POSIX="$(cygpath -u "$NDKBIN")"
else
    m() { printf '%s' "$1"; }
    NDKBIN_POSIX="$NDKBIN"
fi

# Per-ABI triples.
triple() {  # $1 = abi
    case "$1" in
        arm64-v8a)   echo "aarch64-linux-android" ;;
        armeabi-v7a) echo "armv7a-linux-androideabi" ;;
        x86_64)      echo "x86_64-linux-android" ;;
        *) echo "unknown abi: $1" >&2; exit 2 ;;
    esac
}
# Autotools --host (canonical Android triples recognised by configure scripts).
host_triple() {
    case "$1" in
        arm64-v8a)   echo "aarch64-linux-android" ;;
        armeabi-v7a) echo "arm-linux-androideabi" ;;
        x86_64)      echo "x86_64-linux-android" ;;
    esac
}
cpu_family() {
    case "$1" in
        arm64-v8a) echo aarch64 ;;
        armeabi-v7a) echo arm ;;
        x86_64) echo x86_64 ;;
    esac
}
cpu() {
    case "$1" in
        arm64-v8a) echo aarch64 ;;
        armeabi-v7a) echo armv7a ;;
        x86_64) echo x86_64 ;;
    esac
}

# --------------------------------------------------------------------------
# Vendored mini MSYS2 root for the autotools steps
# --------------------------------------------------------------------------
# The host Git Bash ships no GNU make, and MinGW make cannot stat MSYS paths.
# We therefore keep a minimal cygwin-root at native/tools/msys-make (make +
# sh/bash + coreutils + runtime DLLs extracted from MSYS2). If it is missing,
# this function rebuilds it from a local MSYS2 installation or downloads the
# make package directly from the MSYS2 repo.
setup_tools() {
    local T="$NATIVE_DIR/tools/msys-make"
    if [ -x "$T/usr/bin/make.exe" ] && [ -x "$T/usr/bin/sh.exe" ]; then
        return 0
    fi
    echo "setting up vendored msys-make toolchain..."
    local BSDTAR=""
    for c in /c/msys64/usr/bin/bsdtar.exe "$(command -v bsdtar 2>/dev/null || true)"; do
        [ -n "$c" ] && [ -x "$c" ] && { BSDTAR="$c"; break; }
    done
    [ -n "$BSDTAR" ] || { echo "setup_tools: need bsdtar (install MSYS2)" >&2; exit 1; }

    mkdir -p "$T/tmp" "$T/etc" "$T/usr/bin"
    # drive mounts so the cygwin runtime understands /d/... paths
    cat > "$T/etc/fstab" <<'FSTAB'
C: /c native binary,noacl,posix=0 0 0
D: /d native binary,noacl,posix=0 0 0
E: /e native binary,noacl,posix=0 0 0
none /cygdrive cygdrive binary,posix=0,user 0 0
FSTAB

    local PKG=""
    for p in /c/msys64/var/cache/pacman/pkg/make-4.4.1-3-x86_64.pkg.tar.zst; do
        [ -f "$p" ] && { PKG="$p"; break; }
    done
    if [ -z "$PKG" ]; then
        PKG="$BUILD_ROOT/make.pkg.tar.zst"
        mkdir -p "$BUILD_ROOT"
        curl -fL --retry 3 -o "$PKG" \
            https://repo.msys2.org/msys/x86_64/make-4.4.1-3-x86_64.pkg.tar.zst
    fi
    "$BSDTAR" -xf "$PKG" -C "$T" usr/bin/make.exe

    local c
    for c in sh bash env mkdir install sed gawk grep rm cp mv ln cat tr chmod touch \
             ls printf head tail sort basename dirname expr test sleep seq echo; do
        if [ -f "/c/msys64/usr/bin/$c.exe" ]; then
            cp "/c/msys64/usr/bin/$c.exe" "$T/usr/bin/"
        fi
    done
    # runtime DLLs next to the exes that need them (incl. MSYS2-named ones so
    # no Git runtime DLLs get mixed in)
    local f d
    for f in "$T/usr/bin"/*.exe; do
        /c/msys64/usr/bin/ldd.exe "$f" 2>/dev/null | grep -oE '=> [^ ]+\.dll' | cut -d' ' -f2 \
        | while read -r d; do
            case "$d" in
                /c/msys64/*) cp -f "$d" "$(dirname "$f")/" 2>/dev/null || true ;;
                *Git*|*git*)
                    local base; base="$(basename "$d")"
                    [ -f "/c/msys64/usr/bin/$base" ] && cp -f "/c/msys64/usr/bin/$base" "$(dirname "$f")/" ;;
            esac
        done
    done
    for d in msys-2.0.dll msys-intl-8.dll msys-iconv-2.dll; do
        [ -f "/c/msys64/usr/bin/$d" ] && cp -f "/c/msys64/usr/bin/$d" "$T/usr/bin/"
    done
    [ -x "$T/usr/bin/make.exe" ] && [ -x "$T/usr/bin/sh.exe" ] || {
        echo "setup_tools: failed to assemble msys-make toolchain" >&2
        exit 1
    }
}

# --------------------------------------------------------------------------
# Tarballs
# --------------------------------------------------------------------------
declare -A URL=(
    [libffi-3.4.6]="https://github.com/libffi/libffi/releases/download/v3.4.6/libffi-3.4.6.tar.gz"
    [pcre2-10.44]="https://github.com/PCRE2Project/pcre2/releases/download/pcre2-10.44/pcre2-10.44.tar.bz2"
    [libiconv-1.17]="https://ftp.gnu.org/pub/gnu/libiconv/libiconv-1.17.tar.gz"
    [glib-2.80.5]="https://download.gnome.org/sources/glib/2.80/glib-2.80.5.tar.xz"
    [libogg-1.3.5]="https://downloads.xiph.org/releases/ogg/libogg-1.3.5.tar.xz"
    [libvorbis-1.3.7]="https://downloads.xiph.org/releases/vorbis/libvorbis-1.3.7.tar.xz"
    [libsndfile-1.2.2]="https://github.com/libsndfile/libsndfile/releases/download/1.2.2/libsndfile-1.2.2.tar.xz"
    [fluidsynth-2.4.3]="https://github.com/FluidSynth/fluidsynth/archive/refs/tags/v2.4.3.tar.gz"
    [oboe-1.11.2]="https://github.com/google/oboe/archive/refs/tags/1.11.2.tar.gz"
)

fetch() {  # $1 = extracted dir name under src/, tarball stored as $1 with proper ext
    local name="$1"
    local ext=".tar.gz"
    case "$name" in
        pcre2-*) ext=".tar.bz2" ;;
        glib-*|libogg-*|libvorbis-*|libsndfile-*) ext=".tar.xz" ;;
    esac
    local out="$TARBALLS/$name$ext"
    if [ -s "$out" ]; then return 0; fi
    echo "fetching $name$ext"
    curl -fL --retry 3 -o "$out" "${URL[$name]}"
}

ensure_sources() {
    mkdir -p "$TARBALLS" "$SRC"
    local name ext
    for name in "${!URL[@]}"; do
        fetch "$name"
    done
    for name in "${!URL[@]}"; do
        local ext=".tar.gz"
        case "$name" in
            pcre2-*) ext=".tar.bz2" ;;
            glib-*|libogg-*|libvorbis-*|libsndfile-*) ext=".tar.xz" ;;
        esac
        local got="$SRC/$name"
        if [ ! -e "$got/CMakeLists.txt" ] && [ ! -e "$got/meson.build" ] && [ ! -e "$got/configure" ]; then
            echo "extracting $name"
            tar -xf "$TARBALLS/$name$ext" -C "$SRC" 2>/dev/null || true
            if [ ! -e "$got/CMakeLists.txt" ] && [ ! -e "$got/meson.build" ] && [ ! -e "$got/configure" ]; then
                echo "error: extracting $name failed" >&2
                exit 1
            fi
        fi
        # autotools timestamp normalization: make generated files strictly
        # newer than their inputs so `make` never tries to re-run
        # autoconf/automake (which are not part of this toolchain).
        if [ -e "$got/configure" ]; then
            normalize_autotools "$got"
        fi
    done
    patch_sndfile
}

normalize_autotools() {  # $1 = source dir of an autotools project
    (
        cd "$1"
        find . -exec touch -d '2019-01-01 00:00:00' {} + 2>/dev/null
        [ -f aclocal.m4 ] && touch -d '2020-01-01 00:00:00' aclocal.m4
        find . \( -name configure -o -name 'config.h.in' -o -name 'Makefile.in' -o -name 'stamp-h*' \) \
            -exec touch {} + 2>/dev/null
    )
}

# libsndfile 1.2.x hard-links FLAC::FLAC / Opus::opus whenever external codec
# support is on; MIDIPigeon ships vorbis-only. Relax the gate to
# Vorbis_FOUND and guard the two links with TARGET_EXISTS. Applied once per
# extraction; idempotent via grep.
patch_sndfile() {
    local SF="$SRC/libsndfile-1.2.2"
    [ -d "$SF" ] || return 0
    if ! grep -q 'TARGET_EXISTS' "$SF/CMakeLists.txt" 2>/dev/null; then
        sed -i 's/if (Vorbis_FOUND AND FLAC_FOUND AND Opus_FOUND)/if (Vorbis_FOUND)/' \
            "$SF/cmake/SndFileChecks.cmake"
        sed -i 's|\$<\$<BOOL:\${HAVE_EXTERNAL_XIPH_LIBS}>:FLAC::FLAC>|\$<\$<AND:\$<BOOL:\${HAVE_EXTERNAL_XIPH_LIBS}>,\$<TARGET_EXISTS:FLAC::FLAC>>:FLAC::FLAC>|' \
            "$SF/CMakeLists.txt"
        sed -i 's|\$<\$<BOOL:\${HAVE_EXTERNAL_XIPH_LIBS}>:Opus::opus>|\$<\$<AND:\$<BOOL:\${HAVE_EXTERNAL_XIPH_LIBS}>,\$<TARGET_EXISTS:Opus::opus>>:Opus::opus>|' \
            "$SF/CMakeLists.txt"
    fi
    # ogg_opus.c / flac.c include <opus/...> / <FLAC/...> under the blanket
    # HAVE_EXTERNAL_XIPH_LIBS guard; tighten to the per-codec macros (both
    # unset here) so the #else stubs compile instead.
    if ! grep -q 'HAVE_EXTERNAL_XIPH_LIBS && HAVE_OPUS' "$SF/src/ogg_opus.c" 2>/dev/null; then
        sed -i '0,/#if HAVE_EXTERNAL_XIPH_LIBS/s//#if HAVE_EXTERNAL_XIPH_LIBS \&\& HAVE_OPUS/' "$SF/src/ogg_opus.c"
        sed -i '0,/#if HAVE_EXTERNAL_XIPH_LIBS/s//#if HAVE_EXTERNAL_XIPH_LIBS \&\& HAVE_FLAC/' "$SF/src/flac.c"
    fi
}

# --------------------------------------------------------------------------
# Per-ABI environment
# --------------------------------------------------------------------------
setup_abi_env() {  # $1 = abi ; must be called in a subshell
    local abi="$1" triple
    triple="$(triple "$abi")"
    # (UCRT64_POSIX is global; only step_fluidsynth prepends it to PATH so the
    # host gcc's cc1 resolves ucrt64's own runtime DLLs, not the NDK's.)
    # MinGW tools (host gcc/cc1) require a Windows-style TEMP; Linux uses the
    # plain path.
    local TEMP_W
    if command -v cygpath >/dev/null 2>&1; then
        TEMP_W="$(cygpath -w "$BUILD_ROOT/tmp" 2>/dev/null || echo 'C:/Windows/Temp')"
    else
        TEMP_W="$BUILD_ROOT/tmp"
    fi
    mkdir -p "$BUILD_ROOT/tmp"
    # GNU make for the autotools steps. Windows: vendored MSYS make (Git Bash
    # ships none; MinGW make cannot stat MSYS paths). Linux: system make.
    if [ -n "$HOST_EXE" ]; then
        local MAKEDIR="$NATIVE_DIR/tools/msys-make/usr/bin"
        if [ -x "$MAKEDIR/make.exe" ]; then
            export MAKE="$MAKEDIR/make.exe"
        elif [ -x "/c/msys64/ucrt64/bin/mingw32-make.exe" ]; then
            export MAKE="/c/msys64/ucrt64/bin/mingw32-make.exe"
        else
            export MAKE="$(command -v make)"
        fi
    else
        export MAKE="$(command -v make)"
    fi
    export PATH="$NDKBIN_POSIX:$PATH"
    export TMP="$TEMP_W" TEMP="$TEMP_W"
    export PREFIX="$PREFIX_ROOT/$abi"
    export BUILD="$BUILD_ROOT/$abi"
    export DIST="$DIST_ROOT/$abi"
    export CC="$NDKBIN_POSIX/${triple}${API}-clang"
    export CXX="$NDKBIN_POSIX/${triple}${API}-clang++"
    export AR=llvm-ar
    export RANLIB=llvm-ranlib
    export STRIP=llvm-strip
    export CFLAGS="-O2 -fPIC"
    export CXXFLAGS="-O2 -fPIC"
    export LDFLAGS="-Wl,-z,max-page-size=16384"
    export PKG_CONFIG_PATH="$(m "$PREFIX/lib/pkgconfig")"
    export PKG_CONFIG_LIBDIR="$(m "$PREFIX/lib/pkgconfig")"
    export LIBRARY_PATH="$(m "$PREFIX/lib")"
    export CPATH="$(m "$PREFIX/include")"
    mkdir -p "$PREFIX" "$BUILD" "$DIST"
}

# --------------------------------------------------------------------------
# Build steps (run inside the per-ABI subshell with env set)
# --------------------------------------------------------------------------
step_libffi() {
    local d="$BUILD/libffi"
    rm -rf "$d"; mkdir -p "$d"
    # Build first (`install` does not imply `all`), then a keep-going install:
    # libffi's man-page alias install misfires under this toolchain; man pages
    # are irrelevant, the real artifacts are asserted below.
    (cd "$d" && "$SRC/libffi-3.4.6/configure" \
        --host="$(host_triple "$ABI")" --prefix="$(m "$PREFIX")" \
        --enable-static --disable-shared --disable-docs >/dev/null \
        && "$MAKE" -j"$(nproc)" >/dev/null \
        && { "$MAKE" -k -j"$(nproc)" install >/dev/null || true; })
    [ -f "$PREFIX/lib/libffi.a" ] && [ -f "$PREFIX/lib/pkgconfig/libffi.pc" ] \
        && [ -f "$PREFIX/include/ffi.h" ] && [ -f "$PREFIX/include/ffitarget.h" ]
}

step_pcre2() {
    local d="$BUILD/pcre2"
    rm -rf "$d"
    "$CMAKE" -S "$SRC/pcre2-10.44" -B "$d" -G Ninja \
        -DCMAKE_TOOLCHAIN_FILE="$(m "$NDK/build/cmake/android.toolchain.cmake")" \
        -DANDROID_ABI="$ABI" -DANDROID_PLATFORM="android-$API" \
        -DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON \
        -DCMAKE_SHARED_LINKER_FLAGS="-Wl,-z,max-page-size=16384" \
        -DCMAKE_INSTALL_PREFIX="$(m "$PREFIX")" -DCMAKE_INSTALL_LIBDIR=lib \
        -DCMAKE_BUILD_TYPE=Release -DCMAKE_MAKE_PROGRAM="$NINJA" -DCMAKE_POLICY_DEFAULT_CMP0057=NEW \
        -DBUILD_SHARED_LIBS=OFF -DCMAKE_POSITION_INDEPENDENT_CODE=ON \
        -DPCRE2_BUILD_PCRE2_8=ON -DPCRE2_BUILD_PCRE2_16=OFF -DPCRE2_BUILD_PCRE2_32=OFF \
        -DPCRE2_BUILD_TESTS=OFF -DPCRE2_BUILD_PCRE2GREP=OFF \
        -DPCRE2_SUPPORT_JIT=OFF -DPCRE2_SHOW_REPORT=OFF >/dev/null
    "$CMAKE" --build "$d" --parallel >/dev/null
    "$CMAKE" --install "$d" >/dev/null
}

step_libiconv() {
    local d="$BUILD/libiconv"
    rm -rf "$d"; mkdir -p "$d"
    (cd "$d" && "$SRC/libiconv-1.17/configure" \
        --host="$(host_triple "$ABI")" --prefix="$(m "$PREFIX")" \
        --enable-static --disable-shared --disable-nls >/dev/null \
        && "$MAKE" -j"$(nproc)" >/dev/null \
        && { "$MAKE" -k -j"$(nproc)" install >/dev/null || true; })
    [ -f "$PREFIX/lib/libiconv.a" ] && [ -f "$PREFIX/include/iconv.h" ]
}

step_stub_intl() {
    mkdir -p "$PREFIX/include" "$PREFIX/lib"
    local d="$BUILD/stub-intl"
    rm -rf "$d"; mkdir -p "$d"
    "$CC" $CFLAGS -c "$NATIVE_DIR/stub-libintl/intl_dummy.c" -o "$d/intl_dummy.o"
    "$AR" rcs "$PREFIX/lib/libintl.a" "$d/intl_dummy.o"
    cp "$NATIVE_DIR/stub-libintl/libintl.h" "$PREFIX/include/libintl.h"
}

step_glib() {
    local d="$BUILD/glib"
    rm -rf "$d"
    local cross="$BUILD/android.cross"
    sed -e "s|@CLANG@|$(m "$NDKBIN/clang$HOST_EXE")|g" \
        -e "s|@CLANGXX@|$(m "$NDKBIN/clang++$HOST_EXE")|g" \
        -e "s|@AR@|$(m "$NDKBIN/llvm-ar$HOST_EXE")|g" \
        -e "s|@RANLIB@|$(m "$NDKBIN/llvm-ranlib$HOST_EXE")|g" \
        -e "s|@STRIP@|$(m "$NDKBIN/llvm-strip$HOST_EXE")|g" \
        -e "s|@PKGCONFIG@|$(m "$PKG_CONFIG")|g" \
        -e "s|@TRIPLE@|$(triple "$ABI")${API}|g" \
        -e "s|@SYSROOT@|$(m "$SYSROOT")|g" \
        -e "s|@CPUFAMILY@|$(cpu_family "$ABI")|g" \
        -e "s|@CPU@|$(cpu "$ABI")|g" \
        -e "s|@PREFIX_INC@|$(m "$PREFIX/include")|g" \
        -e "s|@PREFIX_LIB@|$(m "$PREFIX/lib")|g" \
        "$NATIVE_DIR/meson_android.cross.in" > "$cross"
    # Meson on a Windows host rejects every usable --prefix for a posix-style
    # host machine (platform quirk), so we never run `meson install`: compile
    # in the build tree, then collect artifacts manually (see install_glib_manual).
    "$MESON" setup "$d" "$SRC/glib-2.80.5" \
        --cross-file "$cross" \
        --buildtype=release --wrap-mode=nofallback \
        -Dtests=false -Dinstalled_tests=false \
        -Dintrospection=disabled -Dnls=disabled \
        -Dlibmount=disabled -Dselinux=disabled -Dlibelf=disabled \
        -Ddocumentation=false -Dman-pages=disabled >"$BUILD/glib-setup.log" 2>&1 \
        || { tail -30 "$BUILD/glib-setup.log"; exit 1; }
    "$MESON" compile -C "$d" >"$BUILD/glib-compile.log" 2>&1 \
        || { tail -30 "$BUILD/glib-compile.log"; exit 1; }
    install_glib_manual "$d"
}

# Collect glib artifacts from the meson build tree into the per-ABI prefix and
# generate pkg-config files (see step_glib for why `meson install` is not used).
install_glib_manual() {
    local d="$1" S="$SRC/glib-2.80.5"
    local lib inc="$PREFIX/include/glib-2.0"
    mkdir -p "$PREFIX/lib" "$inc" "$PREFIX/lib/pkgconfig"

    for lib in glib gobject gmodule gio gthread; do
        local built
        # meson on Windows emits a single real file named libX-2.0.so (no
        # versioned copies); never pick up the accompanying *-gdb.py script.
        built="$(find "$d/$lib" -maxdepth 1 -type f \( -name "lib$lib-2.0.so" -o -name "lib$lib-2.0.so.[0-9]*" \) \
                 ! -name "*-gdb.py" | sort -r | head -1)"
        [ -n "$built" ] || { echo "glib: lib$lib-2.0.so not found in build tree" >&2; exit 1; }
        cp "$built" "$PREFIX/lib/lib$lib-2.0.so.0"
        # dev-name copy (find_library/DT_NEEDED resolution at link time)
        cp "$built" "$PREFIX/lib/lib$lib-2.0.so"
    done

    # public headers, canonical layout:
    #   include/glib-2.0/glib.h, glib/*.h, glibconfig.h
    #   include/glib-2.0/gobject/glib-object.h, gobject/*.h
    #   include/glib-2.0/gio/gio.h, gio/*.h
    #   include/glib-2.0/gmodule.h
    #   lib/glib-2.0/include/glibconfig.h (FindGLib2/pkg-config second -I)
    mkdir -p "$inc/glib" "$inc/gobject" "$inc/gio" "$PREFIX/lib/glib-2.0/include"
    rm -rf "$inc"   # drop any stale layout from earlier runs
    mkdir -p "$inc/glib" "$inc/gobject" "$inc/gio"
    cp "$S/glib/"*.h "$inc/glib/"
    cp "$d/glib/gversionmacros.h" "$d/glib/glib-visibility.h" "$inc/glib/"
    mkdir -p "$inc/glib/deprecated"
    cp "$S/glib/deprecated/"*.h "$inc/glib/deprecated/"
    cp "$S/glib/glib.h" "$inc/glib.h"
    cp "$d/glib/glibconfig.h" "$inc/glibconfig.h"
    cp "$d/glib/glibconfig.h" "$PREFIX/lib/glib-2.0/include/"
    cp "$S/gmodule/gmodule.h" "$inc/gmodule.h"
    cp "$S/gobject/"*.h "$inc/gobject/"
    cp "$d/gobject/gobject-visibility.h" "$inc/gobject/"
    cp "$S/glib/glib-object.h" "$inc/glib-object.h"
    cp "$d/gobject/glib-enumtypes.h" "$inc/gobject/"
    cp "$S/gio/"*.h "$inc/gio/"
    cp "$d/gio/gio-visibility.h" "$inc/gio/"
    cp "$S/gio/gio.h" "$inc/gio.h"
    cp "$d/gio/gioenumtypes.h" "$inc/gio/"
    [ -f "$inc/glib.h" ] && [ -f "$inc/glib/gliballoca.h" -o -f "$inc/glib/galloca.h" ] && [ -f "$inc/gio/gio.h" ]

    # pkg-config files consumed by the FluidSynth build
    local PRIV_GIO=""
    cat > "$PREFIX/lib/pkgconfig/glib-2.0.pc" <<EOF
prefix=$(m "$PREFIX")
libdir=\${prefix}/lib
includedir=\${prefix}/include
Name: GLib
Description: C utility library
Version: 2.80.5
Libs: -L\${libdir} -lglib-2.0
Cflags: -I\${includedir}/glib-2.0
EOF
    cat > "$PREFIX/lib/pkgconfig/gobject-2.0.pc" <<EOF
prefix=$(m "$PREFIX")
libdir=\${prefix}/lib
includedir=\${prefix}/include
Name: GObject
Description: Object/type system for GLib
Version: 2.80.5
Requires: glib-2.0
Libs: -L\${libdir} -lgobject-2.0
Cflags: -I\${includedir}/glib-2.0
EOF
    cat > "$PREFIX/lib/pkgconfig/gmodule-2.0.pc" <<EOF
prefix=$(m "$PREFIX")
libdir=\${prefix}/lib
includedir=\${prefix}/include
Name: GModule
Description: Dynamic module loader for GLib
Version: 2.80.5
Requires: glib-2.0
Libs: -L\${libdir} -lgmodule-2.0
Libs.private: -ldl
Cflags: -I\${includedir}/glib-2.0
EOF
    cat > "$PREFIX/lib/pkgconfig/gthread-2.0.pc" <<EOF
prefix=$(m "$PREFIX")
libdir=\${prefix}/lib
includedir=\${prefix}/include
Name: GThread
Description: Thread support for GLib
Version: 2.80.5
Requires: glib-2.0
Libs: -L\${libdir} -lgthread-2.0
Libs.private: -pthread
Cflags: -I\${includedir}/glib-2.0
EOF
    cat > "$PREFIX/lib/pkgconfig/gio-2.0.pc" <<EOF
prefix=$(m "$PREFIX")
libdir=\${prefix}/lib
includedir=\${prefix}/include
Name: GIO
Description: VFS library for GLib
Version: 2.80.5
Requires: glib-2.0 gobject-2.0
Libs: -L\${libdir} -lgio-2.0
Libs.private: -lz
Cflags: -I\${includedir}/glib-2.0
EOF
}

step_ogg() {
    local d="$BUILD/ogg"
    rm -rf "$d"; mkdir -p "$d"
    (cd "$d" && "$SRC/libogg-1.3.5/configure" \
        --host="$(host_triple "$ABI")" --prefix="$(m "$PREFIX")" \
        --enable-shared --disable-static >/dev/null \
        && "$MAKE" -j"$(nproc)" >/dev/null \
        && "$MAKE" -j"$(nproc)" install >/dev/null)
}

step_vorbis() {
    local d="$BUILD/vorbis"
    rm -rf "$d"; mkdir -p "$d"
    # OGG_CFLAGS/OGG_LIBS as explicit overrides: configure.ac honours env
    # values over its (flaky, here) pkg-config probe.
    (cd "$d" && OGG_CFLAGS="-I$(m "$PREFIX/include")" OGG_LIBS="-L$(m "$PREFIX/lib") -logg" \
        "$SRC/libvorbis-1.3.7/configure" \
        --host="$(host_triple "$ABI")" --prefix="$(m "$PREFIX")" \
        --enable-shared --disable-static >/dev/null \
        && "$MAKE" -j"$(nproc)" >/dev/null \
        && "$MAKE" -j"$(nproc)" install >/dev/null)
}

step_sndfile() {
    local d="$BUILD/sndfile"
    rm -rf "$d"
    "$CMAKE" -S "$SRC/libsndfile-1.2.2" -B "$d" -G Ninja \
        -DCMAKE_TOOLCHAIN_FILE="$(m "$NDK/build/cmake/android.toolchain.cmake")" \
        -DANDROID_ABI="$ABI" -DANDROID_PLATFORM="android-$API" \
        -DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON \
        -DCMAKE_SHARED_LINKER_FLAGS="-Wl,-z,max-page-size=16384" \
        -DCMAKE_INSTALL_PREFIX="$(m "$PREFIX")" -DCMAKE_INSTALL_LIBDIR=lib \
        -DCMAKE_BUILD_TYPE=Release -DCMAKE_MAKE_PROGRAM="$NINJA" -DCMAKE_POLICY_DEFAULT_CMP0057=NEW \
        -DCMAKE_PREFIX_PATH="$(m "$PREFIX")" \
        -DCMAKE_FIND_ROOT_PATH="$(m "$SYSROOT");$(m "$PREFIX")" \
        -DBUILD_SHARED_LIBS=ON -DBUILD_PROGRAMS=OFF -DBUILD_EXAMPLES=OFF \
        -DBUILD_TESTING=OFF -DENABLE_EXTERNAL_LIBS=ON -DENABLE_MPEG=OFF \
        -DENABLE_EXPERIMENTAL=OFF -DENABLE_CPACK=OFF \
        -DINSTALL_PKGCONFIG_MODULE=ON -DENABLE_PACKAGE_CONFIG=ON >"$BUILD/sndfile-cmake.log" 2>&1 \
        || { tail -30 "$BUILD/sndfile-cmake.log"; exit 1; }
    "$CMAKE" --build "$d" --parallel >"$BUILD/sndfile-build.log" 2>&1 \
        || { tail -30 "$BUILD/sndfile-build.log"; exit 1; }
    "$CMAKE" --install "$d" >/dev/null
}

step_fluidsynth() {
    local d="$BUILD/fluidsynth"
    rm -rf "$d"
    # gentables is a host-side generator: its nested cmake needs the MinGW gcc
    # FIRST on PATH (cc1 must resolve ucrt64's own runtime DLLs, not the NDK's
    # incompatible libwinpthread).
    local saved_path="$PATH"
    export PATH="${UCRT64_POSIX:+$UCRT64_POSIX:}$NDKBIN_POSIX:$PATH"
    [ -n "${MP_DEBUG_ENV:-}" ] && { env | sort > "$BUILD/fluidsynth-env.log"; }
    "$CMAKE" -S "$SRC/fluidsynth-2.4.3" -B "$d" -G Ninja \
        -DCMAKE_TOOLCHAIN_FILE="$(m "$NDK/build/cmake/android.toolchain.cmake")" \
        -DANDROID_ABI="$ABI" -DANDROID_PLATFORM="android-$API" \
        -DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON \
        -DCMAKE_SHARED_LINKER_FLAGS="-Wl,-z,max-page-size=16384" \
        -DCMAKE_INSTALL_PREFIX="$(m "$PREFIX")" -DCMAKE_INSTALL_LIBDIR=lib \
        -DCMAKE_BUILD_TYPE=Release -DCMAKE_MAKE_PROGRAM="$NINJA" -DCMAKE_POLICY_DEFAULT_CMP0057=NEW \
        -DCMAKE_PREFIX_PATH="$(m "$PREFIX")" \
        -DCMAKE_FIND_ROOT_PATH="$(m "$SYSROOT");$(m "$PREFIX")" \
        -DFLUID_HOST_COMPILER="$(m "$HOST_CC")" \
        -DBUILD_SHARED_LIBS=ON \
        -Denable-libsndfile=ON -Denable-threads=ON \
        -Denable-dbus=OFF -Denable-alsa=OFF -Denable-jack=OFF -Denable-ladspa=OFF \
        -Denable-midishare=OFF -Denable-oboe=OFF -Denable-oss=OFF \
        -Denable-pipewire=OFF -Denable-portaudio=OFF -Denable-pulseaudio=OFF \
        -Denable-sdl2=OFF -Denable-openmp=OFF >"$BUILD/fluidsynth-cmake.log" 2>&1 \
        || { tail -30 "$BUILD/fluidsynth-cmake.log"; export PATH="$saved_path"; exit 1; }
    "$CMAKE" --build "$d" --parallel >"$BUILD/fluidsynth-build.log" 2>&1 \
        || { tail -30 "$BUILD/fluidsynth-build.log"; export PATH="$saved_path"; exit 1; }
    export PATH="$saved_path"
    "$CMAKE" --install "$d" >/dev/null
    [ -f "$PREFIX/lib/libfluidsynth.so" ] || ls "$PREFIX/lib/"libfluidsynth.so.* >/dev/null 2>&1
}

step_oboe() {
    local d="$BUILD/oboe"
    rm -rf "$d"
    "$CMAKE" -S "$SRC/oboe-1.11.2" -B "$d" -G Ninja \
        -DCMAKE_TOOLCHAIN_FILE="$(m "$NDK/build/cmake/android.toolchain.cmake")" \
        -DANDROID_ABI="$ABI" -DANDROID_PLATFORM="android-$API" \
        -DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON \
        -DCMAKE_SHARED_LINKER_FLAGS="-Wl,-z,max-page-size=16384" \
        -DCMAKE_INSTALL_PREFIX="$(m "$PREFIX")" \
        -DCMAKE_BUILD_TYPE=Release -DCMAKE_MAKE_PROGRAM="$NINJA" -DCMAKE_POLICY_DEFAULT_CMP0057=NEW \
        -DCMAKE_CXX_STANDARD=17 -DBUILD_SHARED_LIBS=OFF >/dev/null
    "$CMAKE" --build "$d" --parallel >/dev/null
    "$CMAKE" --install "$d" >/dev/null
    # oboe installs its archive under lib/<abi>; normalize to lib/ for the bridge
    cp "$PREFIX/lib/$ABI/liboboe.a" "$PREFIX/lib/liboboe.a"
}

step_bridge() {
    local d="$BUILD/bridge"
    rm -rf "$d"
    "$CMAKE" -S "$NATIVE_DIR/midipigeon_bridge" -B "$d" -G Ninja \
        -DCMAKE_TOOLCHAIN_FILE="$(m "$NDK/build/cmake/android.toolchain.cmake")" \
        -DANDROID_ABI="$ABI" -DANDROID_PLATFORM="android-$API" \
        -DANDROID_STL=c++_static \
        -DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON \
        -DCMAKE_SHARED_LINKER_FLAGS="-Wl,-z,max-page-size=16384" \
        -DCMAKE_INSTALL_PREFIX="$(m "$PREFIX")" \
        -DCMAKE_BUILD_TYPE=Release -DCMAKE_MAKE_PROGRAM="$NINJA" -DCMAKE_POLICY_DEFAULT_CMP0057=NEW \
        -DCMAKE_FIND_ROOT_PATH="$(m "$SYSROOT");$(m "$PREFIX")" \
        -DMP_PREFIX="$(m "$PREFIX")" \
        -DJAVA_HOME="$(m "${JAVA_HOME:-}")" >"$BUILD/bridge-cmake.log" 2>&1 \
        || { tail -30 "$BUILD/bridge-cmake.log"; exit 1; }
    "$CMAKE" --build "$d" --parallel >"$BUILD/bridge-build.log" 2>&1 \
        || { tail -30 "$BUILD/bridge-build.log"; exit 1; }
}

# --------------------------------------------------------------------------
# Product collection: copy each shared lib under its SONAME into dist/
# --------------------------------------------------------------------------
collect_dist() {
    rm -rf "$DIST"; mkdir -p "$DIST"
    local f soname base
    declare -A want=()
    while IFS= read -r f; do
        soname="$("$READELF" -d "$f" 2>/dev/null | sed -n 's/.*SONAME.*\[\(.*\)\].*/\1/p' | head -1)"
        if [ -n "$soname" ]; then
            want["$soname"]=1
        else
            base="$(basename "$f")"
            case "$base" in
                *.so) want["$base"]=1 ;;
            esac
        fi
    done < <(find "$PREFIX/lib" -maxdepth 1 -type f \( -name 'lib*.so' -o -name 'lib*.so.*' \))

    local name src
    for name in "${!want[@]}"; do
        src="$PREFIX/lib/$name"
        if [ -f "$src" ]; then
            cp "$src" "$DIST/$name"
        else
            echo "collect: MISSING $name for $ABI" >&2
            return 1
        fi
    done
    cp "$BUILD/bridge/libmidipigeon.so" "$DIST/libmidipigeon.so"
    echo "collect: $ABI -> $(ls "$DIST" | tr '\n' ' ')"
}

install_jnilibs() {
    local abi="$1"
    mkdir -p "$JNILIBS/$abi"
    rm -f "$JNILIBS/$abi"/*.so
    cp "$DIST_ROOT/$abi"/*.so "$JNILIBS/$abi/"
    # Strip debug/unneeded symbols from packaged copies (native/dist keeps full symbols)
    # so release APKs stay compact even if AGP's default NDK version differs on CI/F-Droid.
    "$LLVM_STRIP" --strip-unneeded "$JNILIBS/$abi"/*.so
}

# --------------------------------------------------------------------------
# Orchestration
# --------------------------------------------------------------------------
build_abi() {  # runs in a subshell
    local abi="$1"
    ABI="$abi"
    setup_abi_env "$abi"

    if [ "${SKIP_LIBS:-0}" != "1" ]; then
        # Steps are idempotent: a finished step leaves a marker, so re-running
        # after an interrupted build only redoes what is missing.
        [ -f "$PREFIX/.done-libffi" ]    || { step_libffi;    touch "$PREFIX/.done-libffi"; }
        echo "  [$abi] libffi OK"
        [ -f "$PREFIX/.done-pcre2" ]     || { step_pcre2;     touch "$PREFIX/.done-pcre2"; }
        echo "  [$abi] pcre2 OK"
        [ -f "$PREFIX/.done-libiconv" ]  || { step_libiconv;  touch "$PREFIX/.done-libiconv"; }
        echo "  [$abi] libiconv OK"
        [ -f "$PREFIX/.done-stub-intl" ] || { step_stub_intl; touch "$PREFIX/.done-stub-intl"; }
        echo "  [$abi] stub-intl OK"
        [ -f "$PREFIX/.done-glib" ]      || { step_glib;      touch "$PREFIX/.done-glib"; }
        echo "  [$abi] glib OK"
        [ -f "$PREFIX/.done-ogg" ]       || { step_ogg;       touch "$PREFIX/.done-ogg"; }
        echo "  [$abi] ogg OK"
        [ -f "$PREFIX/.done-vorbis" ]    || { step_vorbis;    touch "$PREFIX/.done-vorbis"; }
        echo "  [$abi] vorbis OK"
        [ -f "$PREFIX/.done-sndfile" ]   || { step_sndfile;   touch "$PREFIX/.done-sndfile"; }
        echo "  [$abi] sndfile OK"
        [ -f "$PREFIX/.done-fluidsynth" ] || { step_fluidsynth; touch "$PREFIX/.done-fluidsynth"; }
        echo "  [$abi] fluidsynth OK"
        [ -f "$PREFIX/.done-oboe" ]      || { step_oboe;      touch "$PREFIX/.done-oboe"; }
        echo "  [$abi] oboe OK"
    fi
    step_bridge
    echo "  [$abi] bridge OK"
    collect_dist
}

main() {
    mkdir -p "$BUILD_ROOT"
    if [ -n "$HOST_EXE" ]; then
        setup_tools   # vendored MSYS make (Windows only; Linux uses /usr/bin/make)
    fi
    ensure_sources

    local pids=() abi
    for abi in $ABIS; do
        (
            exec >"$BUILD_ROOT/$abi.log" 2>&1
            build_abi "$abi"
            echo "ABI $abi COMPLETE"
        ) &
        pids+=($!)
    done
    wait "${pids[@]}" || {
        echo "build_all: one or more ABI builds failed; see $BUILD_ROOT/<abi>.log" >&2
        for abi in $ABIS; do
            [ -f "$BUILD_ROOT/$abi.log" ] && tail -5 "$BUILD_ROOT/$abi.log" >&2
        done
        exit 1
    }

    for abi in $ABIS; do
        install_jnilibs "$abi"
    done

    echo "build_all: products installed to $JNILIBS"
    bash "$NATIVE_DIR/check_align.sh" || exit 1
}

mkdir -p "$BUILD_ROOT"
main "$@"
