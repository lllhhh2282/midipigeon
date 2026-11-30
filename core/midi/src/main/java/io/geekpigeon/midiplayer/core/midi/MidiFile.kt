// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.core.midi

/** A fully parsed Standard MIDI File (contract A). */
data class MidiFile(
    /** SMPTE 负值编码亦支持；对外暴露 tick/帧信息由 timeDiv 原始值承载 */
    val timeDiv: Int,
    val durationMs: Long,
    val tracks: List<MidiTrack>,
    val meta: MidiMeta,
)
