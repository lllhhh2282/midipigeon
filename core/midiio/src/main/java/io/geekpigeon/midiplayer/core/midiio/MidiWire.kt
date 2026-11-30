// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.core.midiio

import io.geekpigeon.midiplayer.core.midi.EventType
import io.geekpigeon.midiplayer.core.midi.MidiEvent

/**
 * MIDI 线格式 ⇄ [MidiEvent] 编解码（T4.1 输入 / T4.3 输出 / T4.2 虚拟口共用）。
 *
 * - [decode]：解析外部设备（USB/BLE/虚拟口）送入 `MidiReceiver` 的字节流，
 *   支持 running status 与系统实时消息（0xF8..0xFF 直接跳过、不破坏 running
 *   status）；NOTE_ON(velocity=0) 归一为 NOTE_OFF（契约 A 语义）；
 *   SYSEX（F0..F7）整体丢弃——v1 引擎不消费（契约 A 补充）。
 * - [encode]：把（已按 absMs 调度过的）文件播放事件编码回线格式，写到外部
 *   音源输入端口。
 */
object MidiWire {

    /**
     * 把 [data] 中 [offset, offset+count) 的字节流解码追加到 [out]。
     * 单条消息跨多次 onSend 分包的情况不做跨包拼接（外部键盘极少拆分包；
     * 拆包时按字节丢弃处理，不影响后续消息）。
     */
    fun decode(data: ByteArray, offset: Int, count: Int, out: MutableList<MidiEvent>) {
        var running = -1  // 上一个通道状态字节（<0 = 无）
        var i = offset
        val end = (offset + count).coerceAtMost(data.size)
        while (i < end) {
            var status = data[i].toInt() and 0xFF
            if (status and 0xF8 == 0xF8 || status == 0xF7) {
                // 系统实时消息与 EOX：无数据字节，不破坏 running status
                ++i
                continue
            }
            if (status and 0x80 != 0) {
                ++i
                if (status < 0xF0) {
                    running = status
                } else {
                    // 系统公共消息（F0..F6）：本实现全部跳过
                    if (status == 0xF0) {  // SYSEX：跳到 F7（EOX）或缓冲区尾
                        while (i < end && data[i].toInt() != 0xF7) ++i
                        if (i < end) ++i  // 消费 F7 本身
                    } else if (status == 0xF2) {
                        i = (i + 2).coerceAtMost(end)  // Song Position Pointer：2 数据字节
                    } else if (status == 0xF1 || status == 0xF3) {
                        i = (i + 1).coerceAtMost(end)
                    }
                    running = -1
                    continue
                }
            } else if (running < 0) {
                ++i  // 裸数据字节且无 running status：丢弃
                continue
            } else {
                status = running
            }

            val ch = status and 0x0F
            when (status and 0xF0) {
                0x80 -> {
                    if (i + 1 >= end) return
                    out += MidiEvent(0L, EventType.NOTE_OFF, ch, data[i].u(), data[i + 1].u())
                    i += 2
                }
                0x90 -> {
                    if (i + 1 >= end) return
                    val note = data[i].u()
                    val vel = data[i + 1].u()
                    out += if (vel == 0) {
                        MidiEvent(0L, EventType.NOTE_OFF, ch, note, 0)
                    } else {
                        MidiEvent(0L, EventType.NOTE_ON, ch, note, vel)
                    }
                    i += 2
                }
                0xA0 -> {
                    if (i + 1 >= end) return
                    out += MidiEvent(0L, EventType.POLY_AFTERTOUCH, ch, data[i].u(), data[i + 1].u())
                    i += 2
                }
                0xB0 -> {
                    if (i + 1 >= end) return
                    out += MidiEvent(0L, EventType.CC, ch, data[i].u(), data[i + 1].u())
                    i += 2
                }
                0xC0 -> {
                    if (i >= end) return
                    out += MidiEvent(0L, EventType.PROGRAM_CHANGE, ch, data[i].u(), 0)
                    i += 1
                }
                0xD0 -> {
                    if (i >= end) return
                    out += MidiEvent(0L, EventType.CHANNEL_AFTERTOUCH, ch, data[i].u(), 0)
                    i += 1
                }
                0xE0 -> {
                    if (i + 1 >= end) return
                    out += MidiEvent(0L, EventType.PITCH_BEND, ch, data[i].u(), data[i + 1].u())
                    i += 2
                }
                else -> {
                    ++i
                }
            }
        }
    }

    /** 把单个事件编码为线格式字节；SYSEX 返回 null（v1 不消费）。 */
    fun encode(ev: MidiEvent): ByteArray? {
        val ch = ev.channel and 0x0F
        return when (ev.type) {
            EventType.NOTE_OFF ->
                byteArrayOf((0x80 or ch).toByte(), ev.p1.b(), ev.p2.b())
            EventType.NOTE_ON ->
                byteArrayOf((0x90 or ch).toByte(), ev.p1.b(), ev.p2.b())
            EventType.POLY_AFTERTOUCH ->
                byteArrayOf((0xA0 or ch).toByte(), ev.p1.b(), ev.p2.b())
            EventType.CC ->
                byteArrayOf((0xB0 or ch).toByte(), ev.p1.b(), ev.p2.b())
            EventType.PROGRAM_CHANGE ->
                byteArrayOf((0xC0 or ch).toByte(), ev.p1.b())
            EventType.CHANNEL_AFTERTOUCH ->
                byteArrayOf((0xD0 or ch).toByte(), ev.p1.b())
            EventType.PITCH_BEND ->
                byteArrayOf((0xE0 or ch).toByte(), ev.p1.b(), ev.p2.b())
            EventType.SYSEX -> null
        }
    }

    private fun Byte.u(): Int = toInt() and 0x7F

    private fun Int.b(): Byte = (this and 0x7F).toByte()
}
