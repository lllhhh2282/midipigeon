// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.core.midi

/** File-level meta information collected while parsing (contract A). */
data class MidiMeta(
    val title: String? = null,
    val copyright: String? = null,
    val trackNames: List<String?> = emptyList(),
    /** 按出现顺序的完整歌词行 */
    val lyrics: List<String> = emptyList(),
    val markers: List<String> = emptyList(),
    /** (分子, 分母) */
    val timeSignature: Pair<Int, Int>? = null,
    /** (升/降号数, 大调=true) */
    val keySignature: Pair<Int, Boolean>? = null,
    /** channel → program（首个 PROGRAM_CHANGE） */
    val programs: Map<Int, Int> = emptyMap(),
)
