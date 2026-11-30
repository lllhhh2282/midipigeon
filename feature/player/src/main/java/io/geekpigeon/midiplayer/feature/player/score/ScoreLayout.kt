package io.geekpigeon.midiplayer.feature.player.score

import io.geekpigeon.midiplayer.core.midi.MidiEvent
import io.geekpigeon.midiplayer.feature.player.visualizer.DRUM_CHANNEL
import io.geekpigeon.midiplayer.feature.player.visualizer.NoteBar
import io.geekpigeon.midiplayer.feature.player.visualizer.buildNoteBars
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * 乐谱排版核心（T5.1，DP-2 路线 A 精神的 Kotlin 重写）：
 * 把扁平 MIDI 事件整理成「钢琴大谱表（高音+低音两行谱表）」绘制指令。
 *
 * v1 约定：拍号默认 4/4、调号按 C 大调（无临时记号）、不画休止符与附点；
 * 事件流只有绝对毫秒（契约 A），拍长由起始间隔中位数估计并吸附到 0.5 BPM 网格，
 * 音符起点/时值量化到 1/16 拍网格。
 */

enum class StaffKind { TREBLE, BASS }

/** 布局用音符：已配对、量化时值、指派谱表。 */
data class ScoreNote(
    val pitch: Int,            // 0..127
    val startMs: Long,
    val endMs: Long,
    val velocity: Int,         // 0..127
    val staff: StaffKind,
    /** 相对本谱表底线的线步数（每步=线距/2；0=底线，8=顶线，越界=加线）。 */
    val steps: Double,
    /** 小节内拍位（0..4）。 */
    val beatInMeasure: Double,
    /** 量化时值（拍）：4=全 2=二分 1=四分 0.5=八分 0.25=十六分。 */
    val beats: Double,
)

/** 同拍位音符聚合（可跨谱表共享一个水平槽位）。 */
class ScoreChord(
    /** 小节内 1/16 槽位（0..SLOTS_PER_MEASURE-1）；水平定位按槽位而非序号。 */
    val slot: Int,
    val startBeat: Double,
    val notes: List<ScoreNote>,
) {
    /** 该谱表声部的最长音符时值；该谱表无音符时为 null。 */
    fun durationBeats(staff: StaffKind): Double? =
        notes.filter { it.staff == staff }.maxOfOrNull { it.beats }

    /** 符干方向：声部平均位置高于中线（第 3 线=4 步）向下，否则向上。 */
    fun stemDown(staff: StaffKind): Boolean =
        notes.filter { it.staff == staff }.map { it.steps }.average() > 4.0
}

/** 简化符杠：连续短音符（≤八分，拍位紧密相接）连成一段梁。 */
class ScoreBeam(
    val startSlot: Int,
    val endSlot: Int,
    val staff: StaffKind,
    val sixteenth: Boolean,
)

class ScoreMeasure(
    val index: Int,
    val chords: List<ScoreChord>,
    val beams: List<ScoreBeam>,
)

/** 当前位置 ±radius 小节的可见窗口。 */
class ScoreWindow(
    val measures: List<ScoreMeasure>,
    val posMeasureIndex: Int,
    /** 播放位置在当前小节内的比例（0..1），供播放线插值用。 */
    val posInMeasure: Double,
)

class ScorePiece private constructor(
    val beatMs: Long,
    val notes: List<ScoreNote>,
    val lastMs: Long,
) {
    val measureMs: Long = beatMs * BEATS_PER_MEASURE
    val measureCount: Int = (lastMs / measureMs).toInt() + 1

    fun window(posMs: Long, radius: Int): ScoreWindow {
        val cur = (posMs / measureMs).toInt().coerceIn(0, measureCount - 1)
        val first = (cur - radius).coerceAtLeast(0)
        val last = (cur + radius).coerceAtLeast(first).coerceAtMost(measureCount - 1)
        val fromMs = first * measureMs
        val toMs = (last + 1) * measureMs

        val bySlot = LinkedHashMap<Long, MutableList<ScoreNote>>()
        for (n in notes) {
            if (n.startMs < fromMs || n.startMs >= toMs) continue
            val mIdx = (n.startMs / measureMs).toInt()
            val slot = (n.beatInMeasure * SLOTS_PER_BEAT).roundToInt().coerceIn(0, SLOTS_PER_MEASURE - 1)
            bySlot.getOrPut(mIdx.toLong() * SLOTS_PER_MEASURE + slot) { ArrayList() }.add(n)
        }

        val measures = ArrayList<ScoreMeasure>(last - first + 1)
        for (m in first..last) {
            val chords = (0 until SLOTS_PER_MEASURE).mapNotNull { slot ->
                bySlot[m.toLong() * SLOTS_PER_MEASURE + slot]
                    ?.let { ScoreChord(slot, slot / SLOTS_PER_BEAT.toDouble(), it) }
            }
            // 密度过高时符杠会熔成黑带，宁可不画（符头/符干保留）。
            val beams = if (chords.size > MAX_BEAMED_CHORDS) emptyList() else buildBeams(chords)
            measures.add(ScoreMeasure(m, chords, beams))
        }

        val posInMeasure = ((posMs - cur * measureMs).toDouble() / measureMs).coerceIn(0.0, 1.0)
        return ScoreWindow(measures, cur, posInMeasure)
    }

    companion object {
        const val BEATS_PER_MEASURE = 4
        const val SLOTS_PER_BEAT = 4
        const val SLOTS_PER_MEASURE = BEATS_PER_MEASURE * SLOTS_PER_BEAT

        fun build(events: List<MidiEvent>): ScorePiece? {
            if (events.isEmpty()) return null
            // 打击乐通道不上谱表（鼓点音高无五线谱含义，只会糊成噪点）。
            val bars = buildNoteBars(events).filter { it.channel != DRUM_CHANNEL }
            if (bars.isEmpty()) return null
            val beatMs = estimateBeatMs(bars)
            val measureMs = beatMs * BEATS_PER_MEASURE
            val notes = bars.mapTo(ArrayList(bars.size)) { bar ->
                val staff = if (bar.note >= STAFF_SPLIT_PITCH) StaffKind.TREBLE else StaffKind.BASS
                ScoreNote(
                    pitch = bar.note,
                    startMs = bar.startMs,
                    endMs = bar.endMs,
                    velocity = bar.velocity,
                    staff = staff,
                    steps = pitchToSteps(bar.note, staff),
                    beatInMeasure = (bar.startMs % measureMs).toDouble() / measureMs * BEATS_PER_MEASURE,
                    beats = quantizeDuration((bar.endMs - bar.startMs).toDouble() / beatMs),
                )
            }
            notes.sortBy { it.startMs }
            return ScorePiece(beatMs, notes, notes.last().endMs)
        }
    }
}

/** C 大调自然音阶：每个八度内各音级相对 C 的线步偏移（变化音共享白键线步，v1 不画临时记号）。 */
private val DIATONIC_IN_OCTAVE = intArrayOf(0, 0, 1, 1, 2, 3, 3, 4, 4, 5, 5, 6)

private const val TREBLE_BOTTOM_E4 = 30  // E4 的全局线步（diatonic）
private const val BASS_BOTTOM_G2 = 18    // G2 的全局线步（diatonic）
private const val STAFF_SPLIT_PITCH = 57 // A3：>= 进高音谱表，< 进低音谱表

fun pitchToSteps(pitch: Int, staff: StaffKind): Double {
    val diatonic = (pitch / 12) * 7 + DIATONIC_IN_OCTAVE[pitch % 12]
    return (diatonic - if (staff == StaffKind.TREBLE) TREBLE_BOTTOM_E4 else BASS_BOTTOM_G2).toDouble()
}

/**
 * 拍长估计：去重音符起点 → 相邻起始间隔的中位数 → 吸附 0.5 BPM 网格（40..240）。
 * 打击乐通道密度偏高会拉偏中位数，估计时剔除（无旋律通道时退回全部音符）。
 */
private fun estimateBeatMs(bars: List<NoteBar>): Long {
    val melodic = bars.filter { it.channel != DRUM_CHANNEL }.ifEmpty { bars }
    val starts = melodic.mapTo(HashSet(melodic.size)) { it.startMs }.toList().sorted()
    if (starts.size < 4) return DEFAULT_BEAT_MS
    val deltas = starts.zipWithNext()
        .map { (a, b) -> b - a }
        .filter { it in MIN_ONSET_DELTA_MS..MAX_ONSET_DELTA_MS }
    if (deltas.size < 3) return DEFAULT_BEAT_MS
    val median = deltas.sorted()[deltas.size / 2]
    val bpm = (60_000.0 / median).coerceIn(MIN_BPM, MAX_BPM)
    val snapped = (bpm * 2).roundToInt() / 2.0
    return (60_000.0 / snapped).roundToLong().coerceAtLeast(1L)
}

private val DURATION_CANDIDATES = doubleArrayOf(0.25, 0.5, 1.0, 2.0, 4.0)

/** 时值量化到最近的标准音符（并列时取较短者）；超出 [0.25, 4] 拍钳位。 */
private fun quantizeDuration(beats: Double): Double {
    val c = beats.coerceIn(0.25, 4.0)
    var best = DURATION_CANDIDATES[0]
    var bestErr = Double.MAX_VALUE
    for (d in DURATION_CANDIDATES) {
        val err = abs(d - c)
        if (err < bestErr) {
            bestErr = err
            best = d
        }
    }
    return best
}

/**
 * 简化符杠分组：每谱表独立扫描小节内和弦槽，连续 ≤八分音符且拍位紧密
 * 相接（间隔 ≈ 前一和弦时值）的段落连成一段梁；含十六分则加第二道梁。
 */
private fun buildBeams(chords: List<ScoreChord>): List<ScoreBeam> {
    val beams = ArrayList<ScoreBeam>()
    for (staff in StaffKind.entries) {
        var i = 0
        while (i < chords.size) {
            val durI = chords[i].durationBeats(staff)
            if (durI == null || durI > 0.5) {
                i++
                continue
            }
            var j = i
            var sixteenth = chords[i].notes.any { it.staff == staff && it.beats <= 0.25 }
            while (j + 1 < chords.size) {
                val durJ = chords[j].durationBeats(staff) ?: break
                val next = chords[j + 1]
                val durNext = next.durationBeats(staff) ?: break
                if (durJ > 0.5 || durNext > 0.5) break
                val gap = next.startBeat - chords[j].startBeat
                if (abs(gap - durJ) > BEAM_GAP_TOLERANCE) break
                if (next.notes.any { it.staff == staff && it.beats <= 0.25 }) sixteenth = true
                j++
            }
            if (j > i) beams.add(ScoreBeam(i, j, staff, sixteenth))
            i = j + 1
        }
    }
    return beams
}

private const val DEFAULT_BEAT_MS = 500L
private const val MAX_BEAMED_CHORDS = 14
private const val MIN_ONSET_DELTA_MS = 80L
private const val MAX_ONSET_DELTA_MS = 2_500L
private const val MIN_BPM = 40.0
private const val MAX_BPM = 240.0
private const val BEAM_GAP_TOLERANCE = 0.02
