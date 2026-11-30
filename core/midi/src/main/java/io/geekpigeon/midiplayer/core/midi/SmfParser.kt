// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.core.midi

import kotlin.math.roundToLong

/** Thrown when [SmfParser] meets bytes that violate the SMF spec. */
class SmfParseException(message: String) : IllegalArgumentException(message)

/**
 * Result of [SmfParser.parseWithSysex] (contract A 补充): the parsed file
 * plus the retained SysEx blocks. The v1 engine stream excludes SYSEX.
 */
data class SmfParseResult(
    val file: MidiFile,
    val sysexBlocks: List<SysexBlock>,
)

/**
 * Standard MIDI File parser (format 0/1/2), pure Kotlin with no I/O —
 * feed the raw file bytes (plan §4.1, contract A).
 *
 * - running status is honoured and cancelled by meta/SysEx events, per spec;
 * - Note-On with velocity 0 is normalized to [EventType.NOTE_OFF];
 * - tempo events feed the shared [TempoMap]; all `absMs` values are computed
 *   from it after every track has been scanned (tempo events may live in any
 *   track, and in format 2 each track carries its own);
 * - track events are stable-sorted by `absMs`;
 * - meta text encoding is undeclared by the SMF spec and practice varies:
 *   ASCII/UTF-8 for western files, GBK for legacy Chinese files, and
 *   ISO-8859-1 as the historical default. [decodeText] tries strict UTF-8,
 *   then strict GBK, then falls back to ISO-8859-1 (never fails).
 */
object SmfParser {

    fun parse(bytes: ByteArray): MidiFile = parseWithSysex(bytes).file

    fun parseWithSysex(bytes: ByteArray): SmfParseResult {
        val r = Reader(bytes)
        if (!r.bytes(4).contentEquals(HEADER_MAGIC)) throw SmfParseException("missing MThd header")
        val headerLen = r.u32()
        if (headerLen < 6L) throw SmfParseException("MThd length $headerLen < 6")
        val format = r.u16()
        if (format > 2) throw SmfParseException("unsupported SMF format: $format")
        val trackCount = r.u16()
        val timeDiv = r.u16().toShort().toInt() // signed: negative == SMPTE
        if (headerLen > 6L) r.skip(headerLen.toIntExact() - 6)

        val tempoEvents = mutableListOf<Pair<Long, Int>>()
        val sysex = mutableListOf<Pair<Long, ByteArray>>() // absTick → wire bytes
        val meta = MetaCollector()
        val drafts = mutableListOf<TrackDraft>()

        for (index in 0 until trackCount) {
            if (!r.bytes(4).contentEquals(TRACK_MAGIC)) {
                throw SmfParseException("track $index: missing MTrk header")
            }
            val data = r.bytes(r.u32().toIntExact())
            drafts += parseTrack(index, data, tempoEvents, sysex, meta)
        }

        val tempoMap = TempoMap(timeDiv, tempoEvents)
        val tracks = drafts.map { d ->
            val events = d.events
                .map { (tick, e) -> e.copy(absMs = tempoMap.tickToMs(tick).roundToLong()) }
                .sortedWith(compareBy(MidiEvent::absMs))
            MidiTrack(d.index, d.name, events, d.channelMask)
        }
        val sysexBlocks = sysex.map { (tick, data) ->
            SysexBlock(tempoMap.tickToMs(tick).roundToLong(), data)
        }
        val lastTick = drafts.maxOfOrNull { it.lastTick } ?: 0L
        val file = MidiFile(
            timeDiv = timeDiv,
            durationMs = tempoMap.durationMs(lastTick),
            tracks = tracks,
            meta = meta.build(tracks.size),
        )
        return SmfParseResult(file, sysexBlocks)
    }

    private fun parseTrack(
        index: Int,
        data: ByteArray,
        tempoEvents: MutableList<Pair<Long, Int>>,
        sysex: MutableList<Pair<Long, ByteArray>>,
        meta: MetaCollector,
    ): TrackDraft {
        val r = Reader(data)
        var tick = 0L
        var lastTick = 0L
        var runningStatus = -1
        var name: String? = null
        var channelMask = 0
        val events = mutableListOf<Pair<Long, MidiEvent>>()

        while (r.hasRemaining()) {
            tick += r.vlq()
            lastTick = maxOf(lastTick, tick)
            val status = r.u8()
            when {
                status == 0xFF -> {
                    runningStatus = -1
                    val type = r.u8()
                    val payload = r.bytes(r.vlq().toIntExact())
                    when (type) {
                        META_TRACK_NAME -> {
                            val text = decodeText(payload)
                            if (name == null) name = text
                            meta.onTrackName(index, text)
                        }
                        META_COPYRIGHT -> meta.onCopyright(decodeText(payload))
                        META_LYRIC -> meta.onLyric(decodeText(payload))
                        META_MARKER -> meta.onMarker(decodeText(payload))
                        META_TEMPO -> if (payload.size >= 3) {
                            // Parenthesize each shl operand: shl/or are same-precedence
                            // infix functions and associate left.
                            val us = ((payload[0].toInt() and 0xFF) shl 16) or
                                ((payload[1].toInt() and 0xFF) shl 8) or
                                (payload[2].toInt() and 0xFF)
                            tempoEvents += tick to us
                        }
                        META_TIME_SIG -> if (payload.size >= 2) {
                            meta.onTimeSig(payload[0].toInt() and 0xFF, 1 shl (payload[1].toInt() and 0xFF))
                        }
                        META_KEY_SIG -> if (payload.size >= 2) {
                            meta.onKeySig(payload[0].toInt(), payload[1].toInt() and 0xFF == 0)
                        }
                        META_END_OF_TRACK -> break
                    }
                }
                status == 0xF0 || status == 0xF7 -> {
                    runningStatus = -1
                    val payload = r.bytes(r.vlq().toIntExact())
                    val wire = if (status == 0xF0) byteArrayOf(0xF0.toByte()) + payload else payload
                    sysex += tick to wire
                }
                status >= 0x80 -> {
                    if (status >= 0xF0) {
                        throw SmfParseException(
                            "unsupported system event 0x${status.toString(16)} in track $index"
                        )
                    }
                    runningStatus = status
                    val ch = readChannelEvent(r, status, null, tick, events, meta)
                    channelMask = channelMask or (1 shl ch)
                }
                else -> {
                    if (runningStatus < 0) {
                        throw SmfParseException("running status without a preceding status byte in track $index")
                    }
                    val ch = readChannelEvent(r, runningStatus, status, tick, events, meta)
                    channelMask = channelMask or (1 shl ch)
                }
            }
        }
        return TrackDraft(index, name, events, channelMask, lastTick)
    }

    /** Reads one channel event; [firstData] is set when it came from running status. */
    private fun readChannelEvent(
        r: Reader,
        status: Int,
        firstData: Int?,
        tick: Long,
        events: MutableList<Pair<Long, MidiEvent>>,
        meta: MetaCollector,
    ): Int {
        val channel = status and 0x0F
        fun dataByte(first: Int?): Int = if (first != null) first else r.dataByte()
        when (status shr 4) {
            0x8 -> {
                val note = dataByte(firstData)
                events += tick to MidiEvent(0L, EventType.NOTE_OFF, channel, note, r.dataByte())
            }
            0x9 -> {
                val note = dataByte(firstData)
                val velocity = r.dataByte()
                val type = if (velocity == 0) EventType.NOTE_OFF else EventType.NOTE_ON
                events += tick to MidiEvent(0L, type, channel, note, velocity)
            }
            0xA -> {
                val note = dataByte(firstData)
                events += tick to MidiEvent(0L, EventType.POLY_AFTERTOUCH, channel, note, r.dataByte())
            }
            0xB -> {
                val ctl = dataByte(firstData)
                events += tick to MidiEvent(0L, EventType.CC, channel, ctl, r.dataByte())
            }
            0xC -> {
                val program = dataByte(firstData)
                events += tick to MidiEvent(0L, EventType.PROGRAM_CHANGE, channel, program, 0)
                meta.onProgram(channel, program)
            }
            0xD -> {
                val pressure = dataByte(firstData)
                events += tick to MidiEvent(0L, EventType.CHANNEL_AFTERTOUCH, channel, pressure, 0)
            }
            0xE -> {
                val lsb = dataByte(firstData)
                events += tick to MidiEvent(0L, EventType.PITCH_BEND, channel, lsb, r.dataByte())
            }
            else -> throw SmfParseException("unsupported channel status 0x${status.toString(16)}")
        }
        return channel
    }

    private fun decodeText(payload: ByteArray): String {
        if (payload.isEmpty()) return ""
        decodeStrict(payload, Charsets.UTF_8)?.let { return it }
        decodeStrict(payload, GBK_CHARSET)?.let { return it }
        return String(payload, Charsets.ISO_8859_1)
    }

    /** Decodes only when the bytes are well-formed in [charset]; null otherwise. */
    private fun decodeStrict(bytes: ByteArray, charset: java.nio.charset.Charset): String? =
        runCatching {
            charset
                .newDecoder()
                .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
                .decode(java.nio.ByteBuffer.wrap(bytes))
                .toString()
        }.getOrNull()

    private class TrackDraft(
        val index: Int,
        val name: String?,
        val events: List<Pair<Long, MidiEvent>>,
        val channelMask: Int,
        val lastTick: Long,
    )

    private class MetaCollector {
        private var title: String? = null
        private var copyright: String? = null
        private val trackNames = mutableMapOf<Int, String>()
        private val lyrics = mutableListOf<String>()
        private val markers = mutableListOf<String>()
        private var timeSignature: Pair<Int, Int>? = null
        private var keySignature: Pair<Int, Boolean>? = null
        private val programs = mutableMapOf<Int, Int>()

        fun onTrackName(track: Int, text: String) {
            if (title == null) title = text
            trackNames.putIfAbsent(track, text)
        }

        fun onCopyright(text: String) {
            if (copyright == null) copyright = text
        }

        fun onLyric(text: String) {
            lyrics += text
        }

        fun onMarker(text: String) {
            markers += text
        }

        fun onTimeSig(numerator: Int, denominator: Int) {
            if (timeSignature == null) timeSignature = numerator to denominator
        }

        fun onKeySig(sharpsFlats: Int, major: Boolean) {
            if (keySignature == null) keySignature = sharpsFlats to major
        }

        fun onProgram(channel: Int, program: Int) {
            programs.putIfAbsent(channel, program)
        }

        fun build(trackCount: Int): MidiMeta = MidiMeta(
            title = title,
            copyright = copyright,
            trackNames = (0 until trackCount).map { trackNames[it] },
            lyrics = lyrics.toList(),
            markers = markers.toList(),
            timeSignature = timeSignature,
            keySignature = keySignature,
            programs = programs.toMap(),
        )
    }

    private class Reader(private val data: ByteArray) {
        private var pos = 0

        fun hasRemaining(): Boolean = pos < data.size

        fun u8(): Int {
            if (pos >= data.size) throw SmfParseException("unexpected end of data")
            return data[pos++].toInt() and 0xFF
        }

        fun dataByte(): Int {
            val b = u8()
            if (b >= 0x80) throw SmfParseException("expected data byte, got 0x${b.toString(16)}")
            return b
        }

        fun u16(): Int = (u8() shl 8) or u8()

        fun u32(): Long = (u8().toLong() shl 24) or (u8().toLong() shl 16) or
            (u8().toLong() shl 8) or u8().toLong()

        fun bytes(n: Int): ByteArray {
            if (n < 0 || pos + n > data.size) throw SmfParseException("unexpected end of data")
            val out = data.copyOfRange(pos, pos + n)
            pos += n
            return out
        }

        fun skip(n: Int) {
            if (n < 0 || pos + n > data.size) throw SmfParseException("unexpected end of data")
            pos += n
        }

        fun vlq(): Long {
            var value = 0L
            repeat(5) {
                val b = u8()
                value = (value shl 7) or (b and 0x7F).toLong()
                if (b and 0x80 == 0) return value
            }
            throw SmfParseException("variable-length quantity too long")
        }
    }

    private fun Long.toIntExact(): Int {
        if (this < 0 || this > Int.MAX_VALUE) throw SmfParseException("chunk too large: $this")
        return toInt()
    }

    private val HEADER_MAGIC = "MThd".toByteArray(Charsets.US_ASCII)
    private val TRACK_MAGIC = "MTrk".toByteArray(Charsets.US_ASCII)
    private val GBK_CHARSET = java.nio.charset.Charset.forName("GBK")

    private const val META_COPYRIGHT = 0x02
    private const val META_TRACK_NAME = 0x03
    private const val META_LYRIC = 0x05
    private const val META_MARKER = 0x06
    private const val META_END_OF_TRACK = 0x2F
    private const val META_TEMPO = 0x51
    private const val META_TIME_SIG = 0x58
    private const val META_KEY_SIG = 0x59
}
