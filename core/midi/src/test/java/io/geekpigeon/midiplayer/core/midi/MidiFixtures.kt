// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.core.midi

import java.io.ByteArrayOutputStream

/**
 * Programmatic SMF fixture generator — plan §13 forbids binary test assets,
 * so every test MIDI file is synthesized here in test source.
 */
object MidiFixtures {

    fun smf(format: Int, division: Int, vararg tracks: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(HEADER_MAGIC)
        out.write(u32(6))
        out.write(u16(format))
        out.write(u16(tracks.size))
        out.write(u16(division and 0xFFFF))
        for (track in tracks) {
            out.write(TRACK_MAGIC)
            out.write(u32(track.size.toLong()))
            out.write(track)
        }
        return out.toByteArray()
    }

    fun track(block: TrackBuilder.() -> Unit): ByteArray = TrackBuilder().apply(block).build()

    class TrackBuilder {
        private val out = ByteArrayOutputStream()

        private fun emit(deltaTicks: Long, payload: ByteArray) {
            out.write(vlq(deltaTicks))
            out.write(payload)
        }

        fun noteOn(delta: Long, channel: Int, note: Int, velocity: Int) =
            emit(delta, byteArrayOf((0x90 or channel).toByte(), note.toByte(), velocity.toByte()))

        fun noteOff(delta: Long, channel: Int, note: Int, velocity: Int = 0) =
            emit(delta, byteArrayOf((0x80 or channel).toByte(), note.toByte(), velocity.toByte()))

        fun programChange(delta: Long, channel: Int, program: Int) =
            emit(delta, byteArrayOf((0xC0 or channel).toByte(), program.toByte()))

        fun controlChange(delta: Long, channel: Int, controller: Int, value: Int) =
            emit(delta, byteArrayOf((0xB0 or channel).toByte(), controller.toByte(), value.toByte()))

        /** Explicit status byte + one data byte (no running status). */
        fun channelAftertouch(delta: Long, channel: Int, pressure: Int) =
            emit(delta, byteArrayOf((0xD0 or channel).toByte(), pressure.toByte()))

        fun pitchBend(delta: Long, channel: Int, lsb: Int, msb: Int) =
            emit(delta, byteArrayOf((0xE0 or channel).toByte(), lsb.toByte(), msb.toByte()))

        /** Raw event bytes under an explicit delta — for running-status sequences. */
        fun raw(delta: Long, vararg bytes: Int) =
            emit(delta, ByteArray(bytes.size) { bytes[it].toByte() })

        fun tempo(delta: Long, usPerQuarter: Int) = meta(
            delta, 0x51,
            byteArrayOf(
                ((usPerQuarter ushr 16) and 0xFF).toByte(),
                ((usPerQuarter ushr 8) and 0xFF).toByte(),
                (usPerQuarter and 0xFF).toByte(),
            ),
        )

        fun trackName(delta: Long, name: String) = meta(delta, 0x03, name.toByteArray(Charsets.ISO_8859_1))

        fun copyright(delta: Long, text: String) = meta(delta, 0x02, text.toByteArray(Charsets.ISO_8859_1))

        fun lyric(delta: Long, text: String) = meta(delta, 0x05, text.toByteArray(Charsets.ISO_8859_1))

        fun marker(delta: Long, text: String) = meta(delta, 0x06, text.toByteArray(Charsets.ISO_8859_1))

        fun timeSignature(delta: Long, numerator: Int, denominatorPower: Int) =
            meta(delta, 0x58, byteArrayOf(numerator.toByte(), denominatorPower.toByte(), 24, 8))

        /** [sharpsFlats]: >0 sharps, <0 flats; [major] = 大调. */
        fun keySignature(delta: Long, sharpsFlats: Int, major: Boolean) =
            meta(delta, 0x59, byteArrayOf(sharpsFlats.toByte(), (if (major) 0 else 1).toByte()))

        /** SysEx F0: [payload] excludes the leading 0xF0 (the parser restores it). */
        fun sysexF0(delta: Long, payload: ByteArray) =
            emit(delta, byteArrayOf(0xF0.toByte()) + vlq(payload.size.toLong()) + payload)

        /** SysEx F7 escape: [data] is stored verbatim. */
        fun sysexF7(delta: Long, data: ByteArray) =
            emit(delta, byteArrayOf(0xF7.toByte()) + vlq(data.size.toLong()) + data)

        fun endOfTrack(delta: Long = 0) = meta(delta, 0x2F, ByteArray(0))

        fun meta(delta: Long, type: Int, payload: ByteArray) =
            emit(delta, byteArrayOf(0xFF.toByte(), type.toByte()) + vlq(payload.size.toLong()) + payload)

        fun build(): ByteArray = out.toByteArray()
    }

    fun vlq(value: Long): ByteArray {
        require(value >= 0) { "VLQ cannot encode negative values" }
        var v = value
        val groups = ArrayList<Int>(5)
        do {
            groups.add((v and 0x7F).toInt())
            v = v shr 7
        } while (v != 0L)
        return ByteArray(groups.size) { i ->
            val b = groups[groups.size - 1 - i]
            (if (i < groups.size - 1) b or 0x80 else b).toByte()
        }
    }

    private fun u16(v: Int): ByteArray =
        byteArrayOf(((v ushr 8) and 0xFF).toByte(), (v and 0xFF).toByte())

    private fun u32(v: Long): ByteArray = byteArrayOf(
        ((v ushr 24) and 0xFF).toByte(),
        ((v ushr 16) and 0xFF).toByte(),
        ((v ushr 8) and 0xFF).toByte(),
        (v and 0xFF).toByte(),
    )

    private val HEADER_MAGIC = "MThd".toByteArray(Charsets.US_ASCII)
    private val TRACK_MAGIC = "MTrk".toByteArray(Charsets.US_ASCII)
}
