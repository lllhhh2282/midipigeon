// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.core.model

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlayQueueEngineTest {

    @Test
    fun replaceAndAdvanceRespectsRepeatModes() {
        val engine = PlayQueueEngine()
        val state = engine.replace(listOf("a", "b", "c"), startIndex = 0, shuffle = false)
        assertEquals(listOf("a", "b", "c"), state.items)
        assertEquals(0, state.currentIndex)

        // OFF: advances to end then returns null
        assertEquals("b", engine.advanceNext(userInitiated = false))
        assertEquals("c", engine.advanceNext(userInitiated = false))
        assertNull(engine.advanceNext(userInitiated = false))
        assertEquals(2, engine.snapshot().currentIndex)

        // ONE: auto-advance repeats current, manual next stops at end
        engine.setRepeatMode(RepeatMode.ONE)
        assertEquals("c", engine.advanceNext(userInitiated = false))
        assertEquals(2, engine.snapshot().currentIndex)
        assertNull(engine.advanceNext(userInitiated = true))

        // ALL: wraps forward and backward
        engine.setRepeatMode(RepeatMode.ALL)
        assertEquals("a", engine.advanceNext(userInitiated = false))
        assertEquals(0, engine.snapshot().currentIndex)
        assertEquals("c", engine.advancePrevious())
        assertEquals(2, engine.snapshot().currentIndex)
    }

    @Test
    fun openSinglePreservesUpcomingQueueAndJumpsIfPresent() {
        val engine = PlayQueueEngine()
        engine.replace(listOf("a", "b", "c"), startIndex = 0, shuffle = false)

        // Opening new song inserts right after current without wiping b/c
        val afterNew = engine.openSingle("x")
        assertEquals(listOf("a", "x", "b", "c"), afterNew.items)
        assertEquals(1, afterNew.currentIndex)

        // Opening existing song jumps to it
        val afterJump = engine.openSingle("c")
        assertEquals(listOf("a", "x", "b", "c"), afterJump.items)
        assertEquals(3, afterJump.currentIndex)
    }

    @Test
    fun enqueueNextAndEnqueueEndMaintainCurrentIndex() {
        val engine = PlayQueueEngine()
        engine.replace(listOf("a", "b"), startIndex = 0, shuffle = false)

        val afterNext = engine.enqueueNext("n")
        assertEquals(listOf("a", "n", "b"), afterNext.items)
        assertEquals(0, afterNext.currentIndex)

        val afterEnd = engine.enqueueEnd(listOf("z1", "z2"))
        assertEquals(listOf("a", "n", "b", "z1", "z2"), afterEnd.items)
        assertEquals(0, afterEnd.currentIndex)
    }

    @Test
    fun removeAtHandlesBeforeCurrentAndEmpty() {
        val engine = PlayQueueEngine()
        engine.replace(listOf("a", "b", "c"), startIndex = 1, shuffle = false)

        // Removing item before current shifts index down
        val r1 = engine.removeAt(0)
        assertFalse(r1.removedCurrent)
        assertEquals(listOf("b", "c"), r1.state.items)
        assertEquals(0, r1.state.currentIndex)

        // Removing current moves to next item
        val r2 = engine.removeAt(0)
        assertTrue(r2.removedCurrent)
        assertEquals("c", r2.nextUri)
        assertEquals(listOf("c"), r2.state.items)
        assertEquals(0, r2.state.currentIndex)

        // Removing last item empties queue
        val r3 = engine.removeAt(0)
        assertTrue(r3.removedCurrent)
        assertNull(r3.nextUri)
        assertTrue(r3.state.items.isEmpty())
        assertEquals(-1, r3.state.currentIndex)
    }

    @Test
    fun moveTracksCurrentIndexAcrossSwaps() {
        val engine = PlayQueueEngine()
        engine.replace(listOf("a", "b", "c", "d"), startIndex = 1, shuffle = false)

        // Move current item down
        val m1 = engine.move(1, 3)
        assertEquals(listOf("a", "c", "d", "b"), m1.items)
        assertEquals(3, m1.currentIndex)
        assertEquals("b", m1.currentUri)

        // Move item from before current to after current (impossible when at tail, so move 0 -> 2)
        val m2 = engine.move(3, 1) // b back to index 1
        assertEquals(1, m2.currentIndex)
        val m3 = engine.move(0, 2) // a moves across b (index 1)
        assertEquals(listOf("b", "c", "a", "d"), m3.items)
        assertEquals(0, m3.currentIndex)
        assertEquals("b", m3.currentUri)
    }

    @Test
    fun shuffleAnchorsCurrentAndRestoresOriginalOrder() {
        val engine = PlayQueueEngine()
        val original = listOf("a", "b", "c", "d", "e")
        engine.replace(original, startIndex = 2, shuffle = false)

        val shuffled = engine.setShuffleEnabled(true, Random(42))
        assertTrue(shuffled.shuffleEnabled)
        assertEquals("c", shuffled.items.first())
        assertEquals(0, shuffled.currentIndex)
        assertEquals(original.toSet(), shuffled.items.toSet())

        val unshuffled = engine.setShuffleEnabled(false)
        assertFalse(unshuffled.shuffleEnabled)
        assertEquals(original, unshuffled.items)
        assertEquals(2, unshuffled.currentIndex)
        assertEquals("c", unshuffled.currentUri)
    }
}
