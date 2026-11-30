// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.core.midi

/** One channel event at an absolute time (contract A). */
data class MidiEvent(
    /** 绝对时间（毫秒，按原速 TempoMap 换算） */
    val absMs: Long,
    val type: EventType,
    /** 0..15（SYSEX/META 无关通道时 = 0） */
    val channel: Int,
    val p1: Int = 0,
    val p2: Int = 0,
)
