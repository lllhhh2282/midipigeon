// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.core.midi

import kotlin.math.roundToLong

/**
 * Event-list transforms applied before the engine stream is packed
 * (contract A 补充).
 */
object EventTransform {

    /**
     * 变调：semitone shift of NOTE_ON/NOTE_OFF events, clamped to 0..127.
     * The GM drum channel (9) is exempt by default — 设置项「移调作用打击乐」
     * 默认 false; pass [applyToDrums] = true to override.
     */
    fun transpose(
        events: List<MidiEvent>,
        semitones: Int,
        applyToDrums: Boolean = false,
    ): List<MidiEvent> = events.map { e ->
        val isNote = e.type == EventType.NOTE_ON || e.type == EventType.NOTE_OFF
        if (isNote && (applyToDrums || e.channel != DRUM_CHANNEL)) {
            e.copy(p1 = (e.p1 + semitones).coerceIn(0, 127))
        } else {
            e
        }
    }

    /**
     * 变速：只缩 tempo 比例，天然不变调。Returns the same events with
     * `absMs` recomputed through `tempoMap.scaled(scale)`. Order is preserved
     * (the transform is monotonic in time).
     */
    fun scaleTempo(
        events: List<MidiEvent>,
        tempoMap: TempoMap,
        scale: Float,
    ): List<MidiEvent> {
        require(scale > 0f) { "scale must be positive, got $scale" }
        val scaled = tempoMap.scaled(scale)
        return events.map { e ->
            val tick = tempoMap.msToTick(e.absMs)
            e.copy(absMs = scaled.tickToMs(tick).roundToLong())
        }
    }

    private const val DRUM_CHANNEL = 9
}
