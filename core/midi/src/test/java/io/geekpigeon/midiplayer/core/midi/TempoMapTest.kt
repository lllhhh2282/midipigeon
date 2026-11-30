// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.core.midi

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class TempoMapTest {

    /** 2 ms/tick up to tick 500, then 1 ms/tick. */
    private val map = TempoMap(500, listOf(0L to 1_000_000, 500L to 500_000))

    @Test
    fun `tick to ms across tempo segments`() {
        assertEquals(0.0, map.tickToMs(0), EPS)
        assertEquals(500.0, map.tickToMs(250), EPS)
        assertEquals(1000.0, map.tickToMs(500), EPS)
        assertEquals(1250.0, map.tickToMs(750), EPS)
        assertEquals(1500.0, map.tickToMs(1000), EPS)
    }

    @Test
    fun `ms to tick inverts tick to ms`() {
        assertEquals(0L, map.msToTick(0))
        assertEquals(250L, map.msToTick(500))
        assertEquals(500L, map.msToTick(1000))
        assertEquals(750L, map.msToTick(1250))
        assertEquals(1000L, map.msToTick(1500))
    }

    @Test
    fun `ms to tick extrapolates the last segment beyond the last tempo change`() {
        assertEquals(1500L, map.msToTick(2000))
    }

    @Test
    fun `duration uses the last tick`() {
        assertEquals(1500L, map.durationMs(1000))
    }

    @Test
    fun `default tempo applies when no tempo event exists`() {
        val defaultMap = TempoMap(480, emptyList())
        assertEquals(500.0, defaultMap.tickToMs(480), EPS)
        assertEquals(1000L, defaultMap.durationMs(960))
    }

    @Test
    fun `scaled map halves wall clock at scale two`() {
        val fast = map.scaled(2f)
        assertEquals(500.0, fast.tickToMs(500), EPS)
        assertEquals(750.0, fast.tickToMs(1000), EPS)
        assertEquals(750L, fast.durationMs(1000))
    }

    @Test
    fun `smpte division converts at a constant rate`() {
        // timeDiv encodes 24 fps × 40 ticks/frame → 1000/960 ms per tick
        val smpte = TempoMap(SMPTE_24_FPS_40_TPF, emptyList())
        assertEquals(1000.0, smpte.tickToMs(960), EPS)
        assertEquals(2000L, smpte.durationMs(1920))
        assertEquals(960L, smpte.msToTick(1000))
    }

    private companion object {
        const val EPS = 1e-9
        const val SMPTE_24_FPS_40_TPF: Int = (-24 shl 8) or 40
    }
}
