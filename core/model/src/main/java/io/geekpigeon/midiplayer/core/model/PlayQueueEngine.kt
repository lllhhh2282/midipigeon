// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.core.model

import kotlin.random.Random

/**
 * Pure, thread-external state machine for the active playback queue.
 *
 * Keeps an [originalOrder] alongside the active [items] list so enabling shuffle anchors the
 * currently playing track at index 0 and shuffles the rest, while disabling shuffle restores
 * the original order centered on the currently playing track.
 */
class PlayQueueEngine {

    private val originalOrder = mutableListOf<String>()
    private val items = mutableListOf<String>()
    private var currentIndex = -1
    private var repeatMode = RepeatMode.OFF
    private var shuffleEnabled = false

    data class RemoveResult(
        val state: PlayQueueState,
        val removedCurrent: Boolean,
        val nextUri: String?,
    )

    fun snapshot(): PlayQueueState = PlayQueueState(
        items = items.toList(),
        currentIndex = currentIndex,
        repeatMode = repeatMode,
        shuffleEnabled = shuffleEnabled,
    )

    /** Restores persisted queue & preferences without starting playback. */
    fun restore(
        uris: List<String>,
        savedIndex: Int,
        repeatMode: RepeatMode,
        shuffleEnabled: Boolean,
    ): PlayQueueState {
        originalOrder.clear()
        originalOrder.addAll(uris)
        items.clear()
        items.addAll(uris)
        currentIndex = if (uris.isEmpty()) -1 else savedIndex.coerceIn(0, uris.lastIndex)
        this.repeatMode = repeatMode
        this.shuffleEnabled = shuffleEnabled
        return snapshot()
    }

    /**
     * Replaces the entire queue. When [shuffle] is enabled, anchors `uris[startIndex]` at index 0
     * (unless `startIndex < 0`, in which case the whole list is shuffled from scratch) and shuffles
     * the remaining items while keeping [originalOrder] intact.
     */
    fun replace(
        uris: List<String>,
        startIndex: Int = 0,
        shuffle: Boolean = shuffleEnabled,
        random: Random = Random.Default,
    ): PlayQueueState {
        shuffleEnabled = shuffle
        originalOrder.clear()
        originalOrder.addAll(uris)
        items.clear()
        if (uris.isEmpty()) {
            currentIndex = -1
            return snapshot()
        }
        if (shuffle) {
            if (startIndex in uris.indices) {
                val anchor = uris[startIndex]
                val rest = uris.filterIndexed { i, _ -> i != startIndex }.shuffled(random)
                items.add(anchor)
                items.addAll(rest)
                currentIndex = 0
            } else {
                items.addAll(uris.shuffled(random))
                currentIndex = 0
            }
        } else {
            items.addAll(uris)
            currentIndex = startIndex.coerceIn(0, uris.lastIndex)
        }
        return snapshot()
    }

    /**
     * Opens a single song: jumps to it if already present in the queue, otherwise inserts it
     * directly after the current track without wiping the remaining upcoming tracks.
     */
    fun openSingle(uri: String): PlayQueueState {
        if (items.isEmpty()) {
            originalOrder.clear()
            originalOrder.add(uri)
            items.add(uri)
            currentIndex = 0
            return snapshot()
        }
        val existing = items.indexOf(uri)
        if (existing >= 0) {
            currentIndex = existing
            return snapshot()
        }
        val insertAt = (currentIndex + 1).coerceIn(0, items.size)
        items.add(insertAt, uri)
        val origInsertAt = originalOrder.indexOf(items.getOrNull(currentIndex)).let { idx ->
            if (idx >= 0) (idx + 1).coerceIn(0, originalOrder.size) else originalOrder.size
        }
        originalOrder.add(origInsertAt, uri)
        currentIndex = insertAt
        return snapshot()
    }

    /** Inserts [uri] directly after the current track ("下一首播放"). */
    fun enqueueNext(uri: String): PlayQueueState {
        if (items.isEmpty()) {
            originalOrder.add(uri)
            items.add(uri)
            currentIndex = 0
            return snapshot()
        }
        val insertAt = (currentIndex + 1).coerceIn(0, items.size)
        items.add(insertAt, uri)
        val currentUri = items.getOrNull(currentIndex)
        val origIndex = if (currentUri != null) originalOrder.indexOf(currentUri) else -1
        val origInsertAt = if (origIndex >= 0) (origIndex + 1).coerceIn(0, originalOrder.size) else originalOrder.size
        originalOrder.add(origInsertAt, uri)
        return snapshot()
    }

    /** Appends [uris] to the tail of the queue ("加入播放队列"). */
    fun enqueueEnd(uris: List<String>): PlayQueueState {
        if (uris.isEmpty()) return snapshot()
        val wasEmpty = items.isEmpty()
        items.addAll(uris)
        originalOrder.addAll(uris)
        if (wasEmpty) currentIndex = 0
        return snapshot()
    }

    /** Jumps directly to [index] in the active queue. */
    fun jumpTo(index: Int): String? {
        if (index !in items.indices) return null
        currentIndex = index
        return items[currentIndex]
    }

    /** Removes the item at [index] and adjusts [currentIndex]. */
    fun removeAt(index: Int): RemoveResult {
        if (index !in items.indices) {
            return RemoveResult(snapshot(), removedCurrent = false, nextUri = null)
        }
        val removed = items.removeAt(index)
        originalOrder.remove(removed)
        if (items.isEmpty()) {
            currentIndex = -1
            return RemoveResult(snapshot(), removedCurrent = true, nextUri = null)
        }
        return when {
            index < currentIndex -> {
                currentIndex -= 1
                RemoveResult(snapshot(), removedCurrent = false, nextUri = null)
            }
            index == currentIndex -> {
                if (currentIndex > items.lastIndex) {
                    currentIndex = if (repeatMode == RepeatMode.ALL) 0 else items.lastIndex
                }
                RemoveResult(snapshot(), removedCurrent = true, nextUri = items[currentIndex])
            }
            else -> RemoveResult(snapshot(), removedCurrent = false, nextUri = null)
        }
    }

    /** Reorders an item from [fromIndex] to [toIndex], keeping [currentIndex] tracking the same track. */
    fun move(fromIndex: Int, toIndex: Int): PlayQueueState {
        if (fromIndex !in items.indices || toIndex !in items.indices || fromIndex == toIndex) {
            return snapshot()
        }
        val moved = items.removeAt(fromIndex)
        items.add(toIndex, moved)
        currentIndex = when {
            currentIndex == fromIndex -> toIndex
            fromIndex < currentIndex && toIndex >= currentIndex -> currentIndex - 1
            fromIndex > currentIndex && toIndex <= currentIndex -> currentIndex + 1
            else -> currentIndex
        }
        if (!shuffleEnabled) {
            originalOrder.clear()
            originalOrder.addAll(items)
        }
        return snapshot()
    }

    fun clear(): PlayQueueState {
        items.clear()
        originalOrder.clear()
        currentIndex = -1
        return snapshot()
    }

    fun setRepeatMode(mode: RepeatMode): PlayQueueState {
        repeatMode = mode
        return snapshot()
    }

    fun cycleRepeatMode(): PlayQueueState = setRepeatMode(repeatMode.next())

    fun setShuffleEnabled(enabled: Boolean, random: Random = Random.Default): PlayQueueState {
        if (shuffleEnabled == enabled) return snapshot()
        shuffleEnabled = enabled
        if (items.size <= 1) return snapshot()
        val currentUri = items.getOrNull(currentIndex)
        if (enabled) {
            originalOrder.clear()
            originalOrder.addAll(items)
            val rest = items.filterIndexed { i, _ -> i != currentIndex }.shuffled(random)
            items.clear()
            if (currentUri != null) {
                items.add(currentUri)
                items.addAll(rest)
                currentIndex = 0
            } else {
                items.addAll(rest)
                currentIndex = -1
            }
        } else {
            val restored = if (originalOrder.isNotEmpty()) originalOrder.toList() else items.toList()
            items.clear()
            items.addAll(restored)
            currentIndex = if (currentUri != null) {
                items.indexOf(currentUri).takeIf { it >= 0 } ?: 0
            } else {
                -1
            }
        }
        return snapshot()
    }

    /**
     * Resolves the next track to play.
     * - Auto-advance (`userInitiated = false`) with [RepeatMode.ONE] replays the current track.
     * - End of queue with [RepeatMode.ALL] wraps back to index 0.
     * - Returns null when playback should stop at the end of the queue.
     */
    fun advanceNext(userInitiated: Boolean): String? {
        if (items.isEmpty()) return null
        if (!userInitiated && repeatMode == RepeatMode.ONE && currentIndex in items.indices) {
            return items[currentIndex]
        }
        return when {
            currentIndex in 0 until items.lastIndex -> {
                currentIndex += 1
                items[currentIndex]
            }
            repeatMode == RepeatMode.ALL -> {
                currentIndex = 0
                items[0]
            }
            else -> null
        }
    }

    /**
     * Resolves the previous track to play (wraps to tail under [RepeatMode.ALL]).
     * Returns null when already at index 0 with repeat off/one (caller restarts track from 0).
     */
    fun advancePrevious(): String? {
        if (items.isEmpty()) return null
        return when {
            currentIndex > 0 -> {
                currentIndex -= 1
                items[currentIndex]
            }
            repeatMode == RepeatMode.ALL && items.size > 1 -> {
                currentIndex = items.lastIndex
                items[currentIndex]
            }
            else -> null
        }
    }
}
