// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.core.synth

/**
 * Contract C JNI surface — see docs/CONTRACTS.md and
 * native/midipigeon_bridge/include/midipigeon_jni.h.
 *
 * Method names must match the mp_* functions exactly: JNI_OnLoad in
 * jni_bridge.cpp registers the native implementations on this class via
 * RegisterNatives. The class must exist at library load time.
 *
 * Orchestrator note: this declaration file is the frozen contract-C anchor
 * shared by W-playback (engine implementation) and W-native/Diagnose
 * (device-side checks); implementers must not add non-mp_* externals here —
 * keep changes aligned with docs/CONTRACTS.md instead.
 */
object NativeEngine {
    init {
        System.loadLibrary("midipigeon")
    }

    external fun mp_engine_init(): Boolean
    external fun mp_fluid_version(): String
    external fun mp_load_sf(path: String): Boolean

    /** Packed event stream per contract A2 (2 x int64 per event), absMs-sorted. */
    external fun mp_submit_events(packed: LongArray)

    /** Live injection (contract C, P4): executed immediately, not sequencer-timed. */
    external fun mp_submit_live(packed: LongArray)
    external fun mp_play()
    external fun mp_pause()
    external fun mp_seek_ms(ms: Long)
    external fun mp_set_tempo_scale(x: Float)
    external fun mp_all_notes_off()
    external fun mp_cc(ch: Int, ctl: Int, value: Int)

    /** Master output gain 0..2 (P6 volume slider). */
    external fun mp_set_master_gain(gain: Float)

    /** [out] capacity = 2 * maxFrames interleaved stereo; returns frames read. */
    external fun mp_read_pcm(out: FloatArray): Int
    external fun mp_get_position_ms(): Long

    /** format: 0 = WAV, 1 = OGG; returns 0 on success. */
    external fun mp_render_offline(outPath: String, format: Int): Int

    /** Snapshot-isolated offline render (does not disturb live playback). */
    external fun mp_render_offline_isolated(packed: LongArray, outPath: String, format: Int): Int
    external fun mp_shutdown()
}
