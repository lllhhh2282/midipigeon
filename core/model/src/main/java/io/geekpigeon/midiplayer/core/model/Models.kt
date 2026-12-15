// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.core.model

/**
 * Pure app-domain data models (orchestrator-owned per plan §2).
 * No Android dependencies — URIs are carried as Strings.
 *
 * Frozen model facts:
 * - Song identity == its persisted content URI string.
 * - MIDI channels are 0-based internally (channel 9 == GM drum channel).
 */

enum class MidiFileFormat(val smfType: Int) {
    FORMAT_0(0), FORMAT_1(1), FORMAT_2(2),
}

/** A playable song as surfaced to UI / playback. */
data class Song(
    val uri: String,
    val title: String,
    val artist: String? = null,
    val album: String? = null,
    val durationMs: Long,
    val format: MidiFileFormat,
    val trackCount: Int,
    val timeDiv: Int,
    val folderUri: String? = null,
    val sizeBytes: Long = 0L,
    val addedAt: Long = 0L,
    val lastPlayedAt: Long? = null,
    val playCount: Int = 0,
    val rating: Int = 0,
    val isFavorite: Boolean = false,
)

/** One track of a parsed song, for mixer / piano-roll display. */
data class TrackInfo(
    val songUri: String,
    val index: Int,
    val name: String?,
    /** Bitmask of MIDI channels used by this track. */
    val channelMask: Int,
    val programNums: Set<Int> = emptySet(),
)

/** Mixer state of one MIDI channel (max 16). */
data class ChannelMixerState(
    val channel: Int,
    val mute: Boolean = false,
    val solo: Boolean = false,
    val volume: Int = 100,
    val pan: Int = 64,
    val programOverride: Int? = null,
    /** Echoed by the engine after program/bank resolution. */
    val instrumentName: String? = null,
    val isDrumChannel: Boolean = channel == 9,
)

/** A SoundFont known to the app. */
data class SoundFontInfo(
    val id: Long = 0L,
    val fileName: String,
    val path: String,
    val sizeBytes: Long,
    val kind: SoundFontKind,
    val isActive: Boolean = false,
    val embeddedName: String? = null,
)

enum class SoundFontKind(val extensions: List<String>) {
    SF2(listOf("sf2")),
    SF3(listOf("sf3")),
    ;
}

/** Entry in the persisted play queue. */
data class PlayQueueEntry(
    val orderIndex: Int,
    val songUri: String,
)

/** Loop policy for the active play queue. */
enum class RepeatMode {
    OFF,
    ALL,
    ONE,
    ;

    fun next(): RepeatMode = when (this) {
        OFF -> ALL
        ALL -> ONE
        ONE -> OFF
    }
}

/** Reactive snapshot of the active playback queue and ordering modes. */
data class PlayQueueState(
    val items: List<String> = emptyList(),
    val currentIndex: Int = -1,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val shuffleEnabled: Boolean = false,
) {
    val currentUri: String?
        get() = items.getOrNull(currentIndex)
}

/** A user-created named playlist persisted in Room. */
data class Playlist(
    val id: Long = 0L,
    val name: String,
    val songUris: List<String> = emptyList(),
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
) {
    val songCount: Int
        get() = songUris.size
}

/** Library browse node kinds for folder/album/artist/playlist trees. */
enum class LibraryNodeType { ALL, FOLDER, ALBUM, ARTIST, FAVORITES, RECENT, PLAYLIST }

data class LibraryNode(
    val type: LibraryNodeType,
    val id: String,
    val title: String,
    val subtitle: String? = null,
    val children: List<LibraryNode> = emptyList(),
    val songs: List<Song> = emptyList(),
)

/** Playback status mirroring what the UI needs. */
enum class PlaybackStatus { IDLE, LOADING, PLAYING, PAUSED, ERROR }

/** User-facing playback state snapshot (flow payload). */
data class PlaybackState(
    val status: PlaybackStatus = PlaybackStatus.IDLE,
    val currentSongUri: String? = null,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val tempoScale: Float = 1f,
    val transpose: Int = 0,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val shuffleEnabled: Boolean = false,
    val mixer: List<ChannelMixerState> = (0..15).map { ChannelMixerState(it) },
    val error: String? = null,
)
