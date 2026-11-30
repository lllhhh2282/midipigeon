// Copyright (C) 2026 GeekPigeon
// JNI boundary of libmidipigeon.so (contract C, docs/CONTRACTS.md).
//
// Two ways to reach the engine, both backed by the same mp::Engine singleton:
//  1. JNI: System.loadLibrary("midipigeon") triggers JNI_OnLoad, which
//     registers the methods below on class
//     io.geekpigeon.midiplayer.core.synth.NativeEngine (static methods,
//     names and semantics identical to the contract-C C functions).
//  2. Plain C symbols (mp_engine_init and friends), exported for bindings
//     that dlsym() the library directly.
#include <midipigeon_jni.h>

#include <mutex>
#include <vector>

#include <android/log.h>
#include <jni.h>

#include "engine.h"

#define LOG_TAG "Midipigeon"
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)

using mp::Engine;
using mp::EngineEvent;

// ---------------------------------------------------------------------------
// Shared helpers
// ---------------------------------------------------------------------------

namespace {

std::vector<EngineEvent> unpackEvents(const int64_t* packed, int count) {
    std::vector<EngineEvent> out;
    out.reserve(static_cast<size_t>(count));
    for (int i = 0; i < count; ++i) {
        const uint64_t w0 = static_cast<uint64_t>(packed[2 * i]);
        const uint64_t w1 = static_cast<uint64_t>(packed[2 * i + 1]);
        EngineEvent e;
        e.absMs = static_cast<int64_t>(w0 & 0xFFFFFFFFFFFFULL);          // bits 0..47
        e.type = static_cast<uint8_t>((w0 >> 48) & 0xFF);                // bits 48..55
        e.channel = static_cast<uint8_t>((w0 >> 56) & 0xFF);             // bits 56..63
        e.p1 = static_cast<int32_t>((w1 >> 32) & 0xFFFFFFFFULL);         // bits 32..63
        e.p2 = static_cast<int32_t>(w1 & 0xFFFFFFFFULL);                 // bits 0..31
        out.push_back(e);
    }
    return out;
}

jboolean toJbool(bool v) { return v ? JNI_TRUE : JNI_FALSE; }

}  // namespace

// ---------------------------------------------------------------------------
// Contract-C C entry points (plain linkage, no JNIEnv)
// ---------------------------------------------------------------------------

extern "C" {

int mp_engine_init() { return toJbool(Engine::instance().init()); }

const char* mp_fluid_version_cstr() {
    static std::string version;
    version = Engine::instance().fluidVersion();
    return version.c_str();
}

int mp_load_sf(const char* path) {
    return toJbool(Engine::instance().loadSoundfont(path != nullptr ? path : ""));
}

void mp_submit_events(const int64_t* packed, int count) {
    if (packed == nullptr || count <= 0) return;
    Engine::instance().submitEvents(unpackEvents(packed, count));
}

void mp_submit_live(const int64_t* packed, int count) {
    if (packed == nullptr || count <= 0) return;
    Engine::instance().submitLive(unpackEvents(packed, count));
}

void mp_play() { Engine::instance().play(); }
void mp_pause() { Engine::instance().pause(); }
void mp_seek_ms(int64_t ms) { Engine::instance().seekMs(ms); }
void mp_set_tempo_scale(float x) { Engine::instance().setTempoScale(x); }
void mp_all_notes_off() { Engine::instance().allNotesOff(); }
void mp_cc(int ch, int ctl, int val) { Engine::instance().cc(ch, ctl, val); }
void mp_set_master_gain(float gain) { Engine::instance().setMasterGain(gain); }
jint mp_read_pcm(jfloat* out, jint maxFrames) {
    if (out == nullptr || maxFrames <= 0) return 0;
    return Engine::instance().readPcm(out, maxFrames);
}
jlong mp_get_position_ms() { return static_cast<jlong>(Engine::instance().positionMs()); }
jint mp_render_offline(const char* outPath, jint format) {
    if (outPath == nullptr) return -1;
    return Engine::instance().renderOffline(outPath, format);
}
jint mp_render_offline_isolated(const int64_t* packed, int count, const char* outPath,
                                jint format) {
    if (packed == nullptr || count <= 0 || outPath == nullptr) return -1;
    return Engine::instance().renderOfflineIsolated(unpackEvents(packed, count), outPath, format);
}
void mp_shutdown() { Engine::instance().shutdown(); }

}  // extern "C"

// ---------------------------------------------------------------------------
// JNI implementations (registered on NativeEngine in JNI_OnLoad)
// ---------------------------------------------------------------------------

extern "C" JNIEXPORT jboolean JNICALL Java_NativeEngine_mp_1engine_1init(JNIEnv*, jclass) {
    return mp_engine_init();
}

extern "C" JNIEXPORT jstring JNICALL Java_NativeEngine_mp_1fluid_1version(JNIEnv* env, jclass) {
    return env->NewStringUTF(Engine::instance().fluidVersion().c_str());
}

extern "C" JNIEXPORT jboolean JNICALL Java_NativeEngine_mp_1load_1sf(JNIEnv* env, jclass,
                                                                     jstring path) {
    if (path == nullptr) return JNI_FALSE;
    const char* p = env->GetStringUTFChars(path, nullptr);
    jboolean r = mp_load_sf(p);
    env->ReleaseStringUTFChars(path, p);
    return r;
}

extern "C" JNIEXPORT void JNICALL Java_NativeEngine_mp_1submit_1events(JNIEnv* env, jclass,
                                                                       jlongArray packed) {
    if (packed == nullptr) return;
    const jsize len = env->GetArrayLength(packed);
    if (len < 2) return;
    std::vector<int64_t> buf(static_cast<size_t>(len));
    env->GetLongArrayRegion(packed, 0, len, buf.data());
    mp_submit_events(buf.data(), static_cast<int>(len / 2));
}

extern "C" JNIEXPORT void JNICALL Java_NativeEngine_mp_1submit_1live(JNIEnv* env, jclass,
                                                                     jlongArray packed) {
    if (packed == nullptr) return;
    const jsize len = env->GetArrayLength(packed);
    if (len < 2) return;
    std::vector<int64_t> buf(static_cast<size_t>(len));
    env->GetLongArrayRegion(packed, 0, len, buf.data());
    mp_submit_live(buf.data(), static_cast<int>(len / 2));
}

extern "C" JNIEXPORT void JNICALL Java_NativeEngine_mp_1play(JNIEnv*, jclass) { mp_play(); }
extern "C" JNIEXPORT void JNICALL Java_NativeEngine_mp_1pause(JNIEnv*, jclass) { mp_pause(); }
extern "C" JNIEXPORT void JNICALL Java_NativeEngine_mp_1seek_1ms(JNIEnv*, jclass, jlong ms) {
    mp_seek_ms(ms);
}
extern "C" JNIEXPORT void JNICALL Java_NativeEngine_mp_1set_1tempo_1scale(JNIEnv*, jclass,
                                                                          jfloat x) {
    mp_set_tempo_scale(x);
}
extern "C" JNIEXPORT void JNICALL Java_NativeEngine_mp_1all_1notes_1off(JNIEnv*, jclass) {
    mp_all_notes_off();
}
extern "C" JNIEXPORT void JNICALL Java_NativeEngine_mp_1cc(JNIEnv*, jclass, jint ch, jint ctl,
                                                           jint val) {
    mp_cc(ch, ctl, val);
}

extern "C" JNIEXPORT void JNICALL Java_NativeEngine_mp_1set_1master_1gain(JNIEnv*, jclass,
                                                                            jfloat gain) {
    mp_set_master_gain(gain);
}

extern "C" JNIEXPORT jint JNICALL Java_NativeEngine_mp_1read_1pcm(JNIEnv* env, jclass,
                                                                  jfloatArray out) {
    if (out == nullptr) return 0;
    const jsize len = env->GetArrayLength(out);
    if (len < 2) return 0;
    float* buf = env->GetFloatArrayElements(out, nullptr);
    const int frames = mp_read_pcm(buf, static_cast<int>(len / 2));
    env->ReleaseFloatArrayElements(out, buf, 0);
    return frames;
}

extern "C" JNIEXPORT jlong JNICALL Java_NativeEngine_mp_1get_1position_1ms(JNIEnv*, jclass) {
    return mp_get_position_ms();
}

extern "C" JNIEXPORT jint JNICALL Java_NativeEngine_mp_1render_1offline(JNIEnv* env, jclass,
                                                                        jstring outPath,
                                                                        jint format) {
    if (outPath == nullptr) return -1;
    const char* p = env->GetStringUTFChars(outPath, nullptr);
    jint r = mp_render_offline(p, format);
    env->ReleaseStringUTFChars(outPath, p);
    return r;
}

extern "C" JNIEXPORT jint JNICALL Java_NativeEngine_mp_1render_1offline_1isolated(
    JNIEnv* env, jclass, jlongArray packed, jstring outPath, jint format) {
    if (packed == nullptr || outPath == nullptr) return -1;
    const jsize len = env->GetArrayLength(packed);
    if (len < 2) return -1;
    std::vector<int64_t> buf(static_cast<size_t>(len));
    env->GetLongArrayRegion(packed, 0, len, buf.data());
    const char* p = env->GetStringUTFChars(outPath, nullptr);
    jint r = mp_render_offline_isolated(buf.data(), static_cast<int>(len / 2), p, format);
    env->ReleaseStringUTFChars(outPath, p);
    return r;
}

extern "C" JNIEXPORT void JNICALL Java_NativeEngine_mp_1shutdown(JNIEnv*, jclass) {
    mp_shutdown();
}

extern "C" JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM* vm, void*) {
    JNIEnv* env = nullptr;
    if (vm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6) != JNI_OK) {
        return JNI_ERR;
    }
    const char* className = "io/geekpigeon/midiplayer/core/synth/NativeEngine";
    jclass clazz = env->FindClass(className);
    if (clazz == nullptr) {
        env->ExceptionClear();
        LOGW("%s not found; skipping RegisterNatives "
             "(expected in :core:synth once W-playback lands it)", className);
        return JNI_VERSION_1_6;
    }

    static const JNINativeMethod methods[] = {
        {"mp_engine_init", "()Z", reinterpret_cast<void*>(&Java_NativeEngine_mp_1engine_1init)},
        {"mp_fluid_version", "()Ljava/lang/String;",
         reinterpret_cast<void*>(&Java_NativeEngine_mp_1fluid_1version)},
        {"mp_load_sf", "(Ljava/lang/String;)Z",
         reinterpret_cast<void*>(&Java_NativeEngine_mp_1load_1sf)},
        {"mp_submit_events", "([J)V",
         reinterpret_cast<void*>(&Java_NativeEngine_mp_1submit_1events)},
        {"mp_submit_live", "([J)V",
         reinterpret_cast<void*>(&Java_NativeEngine_mp_1submit_1live)},
        {"mp_play", "()V", reinterpret_cast<void*>(&Java_NativeEngine_mp_1play)},
        {"mp_pause", "()V", reinterpret_cast<void*>(&Java_NativeEngine_mp_1pause)},
        {"mp_seek_ms", "(J)V", reinterpret_cast<void*>(&Java_NativeEngine_mp_1seek_1ms)},
        {"mp_set_tempo_scale", "(F)V",
         reinterpret_cast<void*>(&Java_NativeEngine_mp_1set_1tempo_1scale)},
        {"mp_all_notes_off", "()V",
         reinterpret_cast<void*>(&Java_NativeEngine_mp_1all_1notes_1off)},
        {"mp_cc", "(III)V", reinterpret_cast<void*>(&Java_NativeEngine_mp_1cc)},
        {"mp_set_master_gain", "(F)V",
         reinterpret_cast<void*>(&Java_NativeEngine_mp_1set_1master_1gain)},
        {"mp_read_pcm", "([F)I", reinterpret_cast<void*>(&Java_NativeEngine_mp_1read_1pcm)},
        {"mp_get_position_ms", "()J",
         reinterpret_cast<void*>(&Java_NativeEngine_mp_1get_1position_1ms)},
        {"mp_render_offline", "(Ljava/lang/String;I)I",
         reinterpret_cast<void*>(&Java_NativeEngine_mp_1render_1offline)},
        {"mp_render_offline_isolated", "([JLjava/lang/String;I)I",
         reinterpret_cast<void*>(&Java_NativeEngine_mp_1render_1offline_1isolated)},
        {"mp_shutdown", "()V", reinterpret_cast<void*>(&Java_NativeEngine_mp_1shutdown)},
    };
    if (env->RegisterNatives(clazz, methods, sizeof(methods) / sizeof(methods[0])) != JNI_OK) {
        env->ExceptionClear();
        LOGW("RegisterNatives failed for %s", className);
    }
    return JNI_VERSION_1_6;
}
