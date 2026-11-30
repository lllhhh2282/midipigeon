// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.core.midi

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class EventTransformTest {

    @Test
    fun `transpose shifts note events only`() {
        val events = listOf(
            MidiEvent(0L, EventType.NOTE_ON, 0, 60, 100),
            MidiEvent(500L, EventType.NOTE_OFF, 0, 60, 0),
            MidiEvent(0L, EventType.CC, 0, 7, 100),
            MidiEvent(0L, EventType.PROGRAM_CHANGE, 0, 5, 0),
        )

        val out = EventTransform.transpose(events, semitones = 2)

        assertEquals(
            listOf(
                MidiEvent(0L, EventType.NOTE_ON, 0, 62, 100),
                MidiEvent(500L, EventType.NOTE_OFF, 0, 62, 0),
                MidiEvent(0L, EventType.CC, 0, 7, 100),
                MidiEvent(0L, EventType.PROGRAM_CHANGE, 0, 5, 0),
            ),
            out,
        )
    }

    @Test
    fun `transpose exempts drum channel by default`() {
        val events = listOf(
            MidiEvent(0L, EventType.NOTE_ON, 9, 38, 100),
            MidiEvent(0L, EventType.NOTE_ON, 0, 60, 100),
        )

        val out = EventTransform.transpose(events, semitones = 5)

        assertEquals(38, out[0].p1) // channel 9 untouched
        assertEquals(65, out[1].p1)
    }

    @Test
    fun `transpose applies to drums when overridden`() {
        val events = listOf(MidiEvent(0L, EventType.NOTE_ON, 9, 38, 100))

        val out = EventTransform.transpose(events, semitones = 5, applyToDrums = true)

        assertEquals(43, out[0].p1)
    }

    @Test
    fun `transpose clamps to the midi note range`() {
        val high = listOf(MidiEvent(0L, EventType.NOTE_ON, 0, 126, 100))
        val low = listOf(MidiEvent(0L, EventType.NOTE_ON, 0, 3, 100))

        assertEquals(127, EventTransform.transpose(high, semitones = 5)[0].p1)
        assertEquals(0, EventTransform.transpose(low, semitones = -5)[0].p1)
    }

    @Test
    fun `scale tempo recomputes absolute times`() {
        // 2 ms/tick until tick 500, then 1 ms/tick; scale 2 → 1 ms/tick, then 0.5 ms/tick
        val tempoMap = TempoMap(500, listOf(0L to 1_000_000, 500L to 500_000))
        val events = listOf(
            MidiEvent(0L, EventType.NOTE_ON, 0, 60, 100),
            MidiEvent(1000L, EventType.PROGRAM_CHANGE, 0, 5, 0), // tick 500
            MidiEvent(1250L, EventType.NOTE_ON, 0, 64, 100), // tick 750
            MidiEvent(1500L, EventType.NOTE_OFF, 0, 60, 0), // tick 1000
        )

        val out = EventTransform.scaleTempo(events, tempoMap, scale = 2f)

        assertEquals(
            listOf(
                MidiEvent(0L, EventType.NOTE_ON, 0, 60, 100),
                MidiEvent(500L, EventType.PROGRAM_CHANGE, 0, 5, 0),
                MidiEvent(625L, EventType.NOTE_ON, 0, 64, 100),
                MidiEvent(750L, EventType.NOTE_OFF, 0, 60, 0),
            ),
            out,
        )
    }
}
