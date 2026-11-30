// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.core.synth

import io.geekpigeon.midiplayer.core.midi.EventType
import io.geekpigeon.midiplayer.core.midi.MidiEvent

/**
 * 契约 A2 打包器：把扁平 [MidiEvent] 流编码为 native `mp_submit_events`
 * 消费的 `long[]`（每事件 2 x int64，位定义见 docs/CONTRACTS.md）：
 *
 * ```
 * word0 = absMs(0..47) | type.ordinal(48..55) << 48 | channel(56..63) << 56
 * word1 = p1(32..63) << 32 | p2(0..31)
 * ```
 *
 * - SYSEX 占位事件被剔除（v1 引擎不消费，契约 A 补充）；
 * - 输出按 `absMs` 稳定非降序排序（native sequencer 的提交前提）。
 */
object EventPacker {

    fun pack(events: List<MidiEvent>): LongArray {
        val sorted = events
            .asSequence()
            .filter { it.type != EventType.SYSEX }
            .sortedWith(compareBy(MidiEvent::absMs))
            .toList()
        val out = LongArray(sorted.size * 2)
        var i = 0
        for (e in sorted) {
            out[i++] = (e.absMs and ABS_MS_MASK) or
                ((e.type.ordinal.toLong() and BYTE_MASK) shl 48) or
                ((e.channel.toLong() and BYTE_MASK) shl 56)
            out[i++] = ((e.p1.toLong() and INT_MASK) shl 32) or
                (e.p2.toLong() and INT_MASK)
        }
        return out
    }

    private const val ABS_MS_MASK = 0xFFFFFFFFFFFFL // bits 0..47
    private const val BYTE_MASK = 0xFFL
    private const val INT_MASK = 0xFFFFFFFFL
}
