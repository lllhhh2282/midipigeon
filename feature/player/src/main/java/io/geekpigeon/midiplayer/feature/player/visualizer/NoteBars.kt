// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.feature.player.visualizer

import io.geekpigeon.midiplayer.core.midi.EventType
import io.geekpigeon.midiplayer.core.midi.MidiEvent

/** 打击乐通道（GM channel 10 → 0-based 9）。 */
internal const val DRUM_CHANNEL = 9

/** 打击乐音符在瀑布图上的最短显示长度（ms），鼓点 off 通常紧跟随 on。 */
internal const val DRUM_NOTE_MIN_MS = 150L

/** 瀑布图一根已配对的音符条。 */
internal data class NoteBar(
    val note: Int,          // 0..127
    val channel: Int,       // 0..15
    val velocity: Int,      // 0..127
    val startMs: Long,
    val endMs: Long,
)

/**
 * 把扁平事件序列配成音符条：NOTE_ON 等下一个同 (channel, note) 的 NOTE_OFF。
 * 解析层已把 velocity=0 的 NOTE_ON 归一为 NOTE_OFF（契约 A），故此处只看两个类型。
 *
 * - 重叠同音（上一个未 off 又 on）：栈式配对，先 on 先 off。
 * - 曲目结束仍未 off 的音符丢弃（无确定长度）。
 * - 打击乐通道音符钳一个最短长度，否则鼓点在 60fps 滚动下一闪而过。
 */
internal fun buildNoteBars(events: List<MidiEvent>): List<NoteBar> {
    val pending = HashMap<Long, ArrayDeque<Pair<Long, Int>>>(64)
    val bars = ArrayList<NoteBar>(events.size / 4)
    for (e in events) {
        when (e.type) {
            EventType.NOTE_ON -> {
                val key = (e.channel.toLong() shl 32) or e.p1.toLong()
                pending.getOrPut(key) { ArrayDeque() }.addLast(e.absMs to e.p2)
            }
            EventType.NOTE_OFF -> {
                val key = (e.channel.toLong() shl 32) or e.p1.toLong()
                val stack = pending[key] ?: continue
                val onset = stack.removeFirstOrNull() ?: continue
                if (stack.isEmpty()) pending.remove(key)
                var end = e.absMs
                if (e.channel == DRUM_CHANNEL && end - onset.first < DRUM_NOTE_MIN_MS) {
                    end = onset.first + DRUM_NOTE_MIN_MS
                }
                if (end > onset.first) {
                    bars.add(NoteBar(note = e.p1, channel = e.channel, velocity = onset.second, startMs = onset.first, endMs = end))
                }
            }
            else -> Unit
        }
    }
    bars.sortBy { it.startMs }
    return bars
}
