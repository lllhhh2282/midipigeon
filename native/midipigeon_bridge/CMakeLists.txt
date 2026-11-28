# libmidipigeon.so — JNI bridge + engine (contract C / E).
# Cross-compiled per ABI by native/build_all.sh using the NDK toolchain.
# Required defines: MP_PREFIX (per-ABI install prefix of the dependency chain).
cmake_minimum_required(VERSION 3.22)
project(midipigeon LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

if(NOT MP_PREFIX)
    message(FATAL_ERROR "MP_PREFIX is required (per-ABI dependency prefix)")
endif()

find_library(FLUIDSYNTH_LIBRARY NAMES fluidsynth PATHS "${MP_PREFIX}/lib" NO_DEFAULT_PATH REQUIRED)
find_library(OBOE_LIBRARY NAMES oboe PATHS "${MP_PREFIX}/lib" NO_DEFAULT_PATH REQUIRED)
find_library(VORBISENC_LIBRARY NAMES vorbisenc PATHS "${MP_PREFIX}/lib" NO_DEFAULT_PATH REQUIRED)
find_library(VORBIS_LIBRARY NAMES vorbis PATHS "${MP_PREFIX}/lib" NO_DEFAULT_PATH REQUIRED)
find_library(OGG_LIBRARY NAMES ogg PATHS "${MP_PREFIX}/lib" NO_DEFAULT_PATH REQUIRED)

find_library(LOG_LIBRARY log)
find_library(OPENSLES_LIBRARY OpenSLES)
find_library(ANDROID_LIBRARY android)
find_library(DL_LIBRARY dl)
find_library(M_LIBRARY m)

# JNI headers come from the NDK sysroot (usr/include/jni.h) via --sysroot;
# a desktop JDK's win32 jni_md.h is unusable for Android targets.
set(JNI_INCLUDE_DIRS "")

add_library(midipigeon SHARED
    jni_bridge.cpp
    engine.cpp
)

target_include_directories(midipigeon PRIVATE
    "${MP_PREFIX}/include"
    "${CMAKE_CURRENT_SOURCE_DIR}/include"
    ${JNI_INCLUDE_DIRS}
)

target_link_libraries(midipigeon PRIVATE
    ${FLUIDSYNTH_LIBRARY}
    ${OBOE_LIBRARY}
    ${VORBISENC_LIBRARY}
    ${VORBIS_LIBRARY}
    ${OGG_LIBRARY}
    ${OPENSLES_LIBRARY}
    ${ANDROID_LIBRARY}
    ${LOG_LIBRARY}
    ${DL_LIBRARY}
    ${M_LIBRARY}
)
