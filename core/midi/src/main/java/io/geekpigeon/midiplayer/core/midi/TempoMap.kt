// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.core.midi

import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * Multi-segment tick ↔ millisecond mapping for a parsed SMF (contract A).
 *
 * - PPQ division (`timeDiv` > 0, ticks per quarter note): time is piecewise
 *   linear; every tempo event `(absTick, µs/quarter)` starts a new segment.
 *   A file with no tempo event at tick 0 uses the SMF default of
 *   500 000 µs per quarter note.
 * - SMPTE division (`timeDiv` < 0): constant ms/tick derived from the encoded
 *   frame rate and ticks-per-frame; tempo events carry no meaning in SMPTE
 *   time and are ignored.
 */
class TempoMap(
    val timeDiv: Int,
    tempoEvents: List<Pair<Long, Int>>,
) {

    private val rawEvents: List<Pair<Long, Int>>
    private val ticks: LongArray
    private val cumMs: DoubleArray
    private val usPerQuarter: IntArray
    private val smpteMsPerTick: Double

    init {
        require(timeDiv != 0) { "timeDiv must be non-zero" }
        val coalesced = LinkedHashMap<Long, Int>()
        for ((tick, us) in tempoEvents) {
            require(tick >= 0L) { "tempo event tick must be >= 0, got $tick" }
            require(us > 0) { "tempo must be positive µs/quarter, got $us" }
            coalesced[tick] = us
        }
        rawEvents = coalesced.toList()

        if (timeDiv < 0) {
            val fps = -(timeDiv shr 8)
            val ticksPerFrame = timeDiv and 0xFF
            require(fps > 0 && ticksPerFrame > 0) { "invalid SMPTE timeDiv: $timeDiv" }
            smpteMsPerTick = 1000.0 / (fps * ticksPerFrame)
            ticks = longArrayOf(0L)
            cumMs = doubleArrayOf(0.0)
            usPerQuarter = intArrayOf(DEFAULT_US_PER_QUARTER)
        } else {
            smpteMsPerTick = 0.0
            val events = if (rawEvents.isEmpty() || rawEvents.first().first != 0L) {
                listOf(0L to DEFAULT_US_PER_QUARTER) + rawEvents
            } else {
                rawEvents
            }
            val n = events.size
            ticks = LongArray(n)
            cumMs = DoubleArray(n)
            usPerQuarter = IntArray(n)
            for (i in events.indices) {
                ticks[i] = events[i].first
                usPerQuarter[i] = events[i].second
                if (i > 0) {
                    cumMs[i] = cumMs[i - 1] + (ticks[i] - ticks[i - 1]) * msPerTick(events[i - 1].second)
                }
            }
        }
    }

    private fun msPerTick(usPerQuarter: Int): Double = usPerQuarter / 1000.0 / timeDiv

    /** Milliseconds at [tick], original tempo. Segment lookup is a binary search. */
    fun tickToMs(tick: Long): Double {
        if (tick <= 0L) return 0.0
        if (timeDiv < 0) return tick * smpteMsPerTick
        val i = floorIndex(ticks, tick)
        return cumMs[i] + (tick - ticks[i]) * msPerTick(usPerQuarter[i])
    }

    /** Tick at [ms], original tempo, rounded to the nearest tick. */
    fun msToTick(ms: Long): Long {
        if (ms <= 0L) return 0L
        if (timeDiv < 0) return (ms / smpteMsPerTick).roundToLong()
        val i = floorIndex(cumMs, ms.toDouble())
        val tick = ticks[i] + (ms - cumMs[i]) / msPerTick(usPerQuarter[i])
        return tick.roundToLong()
    }

    /** Wall-clock length in milliseconds of `lastTick` ticks, original tempo. */
    fun durationMs(lastTick: Long): Long = tickToMs(lastTick).roundToLong()

    /**
     * 变速：只缩 tempo 比例，天然不变调。Every µs/quarter value is divided
     * by [scale]; SMPTE maps have no tempo concept and scale as identity.
     */
    fun scaled(scale: Float): TempoMap {
        require(scale > 0f) { "scale must be positive, got $scale" }
        val scaledEvents = rawEvents.map { (tick, us) -> tick to (us / scale).roundToInt() }
        return TempoMap(timeDiv, scaledEvents)
    }

    /** Index of the last element `<= key`; arrays always contain index 0. */
    private fun floorIndex(arr: LongArray, key: Long): Int {
        var lo = 0
        var hi = arr.size - 1
        while (lo < hi) {
            val mid = (lo + hi + 1) ushr 1
            if (arr[mid] <= key) lo = mid else hi = mid - 1
        }
        return lo
    }

    private fun floorIndex(arr: DoubleArray, key: Double): Int {
        var lo = 0
        var hi = arr.size - 1
        while (lo < hi) {
            val mid = (lo + hi + 1) ushr 1
            if (arr[mid] <= key) lo = mid else hi = mid - 1
        }
        return lo
    }

    private companion object {
        const val DEFAULT_US_PER_QUARTER = 500_000
    }
}
