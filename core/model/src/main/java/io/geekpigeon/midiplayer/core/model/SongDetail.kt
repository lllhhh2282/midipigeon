// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.core.model

/**
 * Detail-page view of a song (plan §7.3): the base [Song] plus the metadata
 * the importer persisted from the SMF meta events — lyrics lines, copyright,
 * time signature and key signature. Signature shapes mirror contract A's
 * MidiMeta: timeSignature = (分子, 分母), keySignature = (升/降号数, 大调=true).
 */
data class SongDetail(
    val song: Song,
    val lyricsLines: List<String> = emptyList(),
    val copyright: String? = null,
    val timeSignature: Pair<Int, Int>? = null,
    val keySignature: Pair<Int, Boolean>? = null,
)
