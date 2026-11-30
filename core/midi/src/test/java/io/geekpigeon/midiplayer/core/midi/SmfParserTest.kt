// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.core.midi

import java.nio.charset.Charset
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SmfParserTest {

    @Test
    fun `format 0 parses channel events and track meta`() {
        // division 1000 tpq + tempo 1_000_000 µs/qn → exactly 1 ms/tick
        val bytes = MidiFixtures.smf(
            format = 0,
            division = 1000,
            MidiFixtures.track {
                tempo(0, 1_000_000)
                trackName(0, "Song Zero")
                noteOn(0, channel = 0, note = 64, velocity = 90)
                noteOff(1000, channel = 0, note = 64)
                endOfTrack()
            },
        )

        val file = SmfParser.parse(bytes)

        assertEquals(1000, file.timeDiv)
        assertEquals(1000L, file.durationMs)
        assertEquals(1, file.tracks.size)

        val track = file.tracks[0]
        assertEquals(0, track.index)
        assertEquals("Song Zero", track.name)
        assertEquals(1, track.channelMask) // bit0 only
        assertEquals(
            listOf(
                MidiEvent(0L, EventType.NOTE_ON, 0, 64, 90),
                MidiEvent(1000L, EventType.NOTE_OFF, 0, 64, 0),
            ),
            track.events,
        )

        assertEquals("Song Zero", file.meta.title)
        assertEquals(listOf("Song Zero"), file.meta.trackNames)
    }

    @Test
    fun `format 1 collects conductor meta and applies tempo map to all tracks`() {
        // division 500 tpq + tempo 1_000_000 µs/qn → 2 ms/tick
        val bytes = MidiFixtures.smf(
            format = 1,
            division = 500,
            MidiFixtures.track {
                tempo(0, 1_000_000)
                trackName(0, "Fmt1 Title")
                copyright(0, "(c) fixtures")
                timeSignature(0, numerator = 4, denominatorPower = 2)
                keySignature(0, sharpsFlats = 2, major = true)
                marker(0, "Verse")
                lyric(0, "la")
                endOfTrack()
            },
            MidiFixtures.track {
                trackName(0, "Melody")
                programChange(0, channel = 2, program = 40)
                lyric(0, "la-la")
                noteOn(0, channel = 2, note = 60, velocity = 100)
                noteOff(500, channel = 2, note = 60)
                endOfTrack()
            },
        )

        val file = SmfParser.parse(bytes)

        assertEquals(2, file.tracks.size)
        assertEquals(1000L, file.durationMs)

        val conductor = file.tracks[0]
        assertEquals("Fmt1 Title", conductor.name)
        assertEquals(0, conductor.channelMask)
        assertTrue(conductor.events.isEmpty())

        val melody = file.tracks[1]
        assertEquals("Melody", melody.name)
        assertEquals(1 shl 2, melody.channelMask)
        assertEquals(
            listOf(
                MidiEvent(0L, EventType.PROGRAM_CHANGE, 2, 40, 0),
                MidiEvent(0L, EventType.NOTE_ON, 2, 60, 100),
                MidiEvent(1000L, EventType.NOTE_OFF, 2, 60, 0),
            ),
            melody.events,
        )

        assertEquals("Fmt1 Title", file.meta.title)
        assertEquals("(c) fixtures", file.meta.copyright)
        assertEquals(listOf("Fmt1 Title", "Melody"), file.meta.trackNames)
        assertEquals(listOf("la", "la-la"), file.meta.lyrics)
        assertEquals(listOf("Verse"), file.meta.markers)
        assertEquals(4 to 4, file.meta.timeSignature)
        assertEquals(2 to true, file.meta.keySignature)
        assertEquals(mapOf(2 to 40), file.meta.programs)
    }

    @Test
    fun `running status applies to following channel events`() {
        val bytes = MidiFixtures.smf(
            format = 0,
            division = 500,
            MidiFixtures.track {
                tempo(0, 1_000_000)
                noteOn(0, channel = 0, note = 60, velocity = 100) // establishes status 0x90
                raw(240, 62, 100) // running note-on, tick 240 → 480 ms
                raw(240, 64, 100) // running note-on, tick 480 → 960 ms
                noteOff(240, channel = 0, note = 60) // status 0x80, tick 720 → 1440 ms
                raw(0, 62, 64) // running note-off, tick 720 → 1440 ms
                raw(240, 64, 0) // running note-off, tick 960 → 1920 ms
                noteOn(0, channel = 1, note = 70, velocity = 0) // vel 0 → normalized NOTE_OFF
                endOfTrack()
            },
        )

        val track = SmfParser.parse(bytes).tracks[0]

        assertEquals(0b11, track.channelMask)
        assertEquals(
            listOf(
                MidiEvent(0L, EventType.NOTE_ON, 0, 60, 100),
                MidiEvent(480L, EventType.NOTE_ON, 0, 62, 100),
                MidiEvent(960L, EventType.NOTE_ON, 0, 64, 100),
                MidiEvent(1440L, EventType.NOTE_OFF, 0, 60, 0),
                MidiEvent(1440L, EventType.NOTE_OFF, 0, 62, 64),
                MidiEvent(1920L, EventType.NOTE_OFF, 0, 64, 0),
                MidiEvent(1920L, EventType.NOTE_OFF, 1, 70, 0),
            ),
            track.events,
        )
    }

    @Test
    fun `sysex blocks are retained with absolute time`() {
        val bytes = MidiFixtures.smf(
            format = 0,
            division = 1000,
            MidiFixtures.track {
                tempo(0, 1_000_000)
                trackName(0, "Sys")
                sysexF0(100, byteArrayOf(0x41, 0x10, 0x42, 0x12, 0x40)) // tick 100 → 100 ms
                sysexF7(100, byteArrayOf(0x43, 0x7E)) // tick 200 → 200 ms
                noteOn(300, channel = 0, note = 60, velocity = 100) // tick 500 → 500 ms
                endOfTrack()
            },
        )

        val result = SmfParser.parseWithSysex(bytes)

        assertEquals(2, result.sysexBlocks.size)
        assertEquals(100L, result.sysexBlocks[0].absMs)
        assertArrayEquals(
            byteArrayOf(0xF0.toByte(), 0x41, 0x10, 0x42, 0x12, 0x40),
            result.sysexBlocks[0].data,
        )
        assertEquals(200L, result.sysexBlocks[1].absMs)
        assertArrayEquals(byteArrayOf(0x43, 0x7E), result.sysexBlocks[1].data)

        // v1 engine stream excludes SYSEX entirely.
        assertEquals(
            listOf(MidiEvent(500L, EventType.NOTE_ON, 0, 60, 100)),
            result.file.tracks[0].events,
        )
    }

    @Test
    fun `meta text detects UTF-8 GBK and plain ASCII`() {
        val gbk = Charset.forName("GBK")
        fun fileWithTitle(titleBytes: ByteArray) = MidiFixtures.smf(
            format = 0,
            division = 1000,
            MidiFixtures.track {
                tempo(0, 1_000_000)
                meta(0, 0x03, titleBytes)
                endOfTrack()
            },
        )

        // GBK-encoded Chinese title (legacy Chinese MIDI files) — must not
        // surface as ISO-8859-1 mojibake like "¡¶À¼Í¤Ðò¡·".
        val gbkTitle = "《兰亭序》".toByteArray(gbk)
        assertEquals("《兰亭序》", SmfParser.parse(fileWithTitle(gbkTitle)).meta.title)

        // UTF-8 Chinese title (modern encoders).
        val utf8Title = "夜曲".toByteArray(Charsets.UTF_8)
        assertEquals("夜曲", SmfParser.parse(fileWithTitle(utf8Title)).meta.title)

        // ASCII stays ASCII.
        assertEquals("Etude", SmfParser.parse(fileWithTitle("Etude".toByteArray(Charsets.US_ASCII))).meta.title)
    }

    @Test
    fun `malformed files are rejected`() {
        assertThrows(SmfParseException::class.java) { SmfParser.parse(ByteArray(0)) }
        assertThrows(SmfParseException::class.java) { SmfParser.parse("MThd".toByteArray(Charsets.US_ASCII)) }

        // Header claims one track, but the chunk is absent.
        val headerOnly = byteArrayOf(
            'M'.code.toByte(), 'T'.code.toByte(), 'h'.code.toByte(), 'd'.code.toByte(),
            0, 0, 0, 6, 0, 1, 0, 1, 0x01, 0xE0.toByte(),
        )
        assertThrows(SmfParseException::class.java) { SmfParser.parse(headerOnly) }
    }
}
