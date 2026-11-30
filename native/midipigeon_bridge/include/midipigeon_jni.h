// Copyright (C) 2026 GeekPigeon
// Public C boundary of libmidipigeon.so — contract C (docs/CONTRACTS.md).
//
// Kotlin binding (owned by W-playback, :core:synth): declare a class
// `io.geekpigeon.midiplayer.core.synth.NativeEngine` with static external
// methods named exactly like the functions below (mp_engine_init, ...).
// JNI_OnLoad in jni_bridge.cpp registers the implementations on that class.
// Method signatures (JNI):
//   mp_engine_init()Z
//   mp_fluid_version()Ljava/lang/String;
//   mp_load_sf(Ljava/lang/String;)Z
//   mp_submit_events([J)V          // 2 int64 per event, contract A2 packing
//   mp_submit_live([J)V            // P4: live injection, same packing, immediate
//   mp_play()V
//   mp_pause()V
//   mp_seek_ms(J)V
//   mp_set_tempo_scale(F)V
//   mp_all_notes_off()V
//   mp_cc(III)V
//   mp_read_pcm([F)I               // capacity = 2 * maxFrames interleaved stereo
//   mp_get_position_ms()J
//   mp_render_offline(Ljava/lang/String;I)I   // format: 0 = WAV, 1 = OGG
//   mp_shutdown()V
#pragma once

#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

// Returns 1 on success. Idempotent (contract C).
int mp_engine_init(void);

// FluidSynth version string, e.g. "2.4.3". Static storage, do not free.
const char* mp_fluid_version_cstr(void);

// Loads a soundfont (SF2/SF3) from an absolute filesystem path. 1 = OK.
int mp_load_sf(const char* path);

// Submits a flattened event stream in contract-A2 packing
// (2 x int64 per event: absMs|type<<48|ch<<56, p1<<32|p2), sorted by absMs.
// Replaces the previous stream and rewinds the sequencer to 0 ms.
void mp_submit_events(const int64_t* packed, int count);

// Real-time injection (P4): same contract-A2 packing, but events are
// dispatched to the synthesizer immediately in submission order, bypassing
// the sequencer clock and ignoring absMs. Thread-safe (engine mutex).
void mp_submit_live(const int64_t* packed, int count);

void mp_play(void);
void mp_pause(void);
void mp_seek_ms(int64_t ms);
void mp_set_tempo_scale(float x);
void mp_all_notes_off(void);

// Real-time mixer / FX parameter (contract C extended CC number space).
void mp_cc(int ch, int ctl, int val);
void mp_set_master_gain(float gain);  // 【P6 新增】主输出增益 0..2（PCM 链上乘算）

// Reads up to maxFrames of interleaved stereo float PCM from the
// visualizer ring buffer; returns the number of frames actually read.
int mp_read_pcm(float* out, int maxFrames);

// Current playback position in milliseconds (song time, tempo-scaled).
int64_t mp_get_position_ms(void);

// Offline render of the submitted event stream. format: 0 = WAV, 1 = OGG.
// Returns 0 on success.
int mp_render_offline(const char* outPath, int format);
// Snapshot-isolated offline render: renders the given packed event stream
// without disturbing the live one; live playback resumes where it paused.
int mp_render_offline_isolated(const int64_t* packed, int count, const char* outPath, int format);

void mp_shutdown(void);

#ifdef __cplusplus
}
#endif
