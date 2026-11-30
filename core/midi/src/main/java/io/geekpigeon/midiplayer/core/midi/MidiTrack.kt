// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.core.midi

/** One track of a parsed SMF (contract A). */
data class MidiTrack(
    val index: Int,
    val name: String?,
    /** 已按 absMs 稳定排序 */
    val events: List<MidiEvent>,
    /** 使用到的通道位掩码（bit0..bit15） */
    val channelMask: Int,
)
