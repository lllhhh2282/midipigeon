// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.core.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Room entities for the five-table library schema (plan §7.2).
 *
 * Song identity == its persisted content URI string (contract A fact, mirrored
 * from :core:model). Columns listed in plan §7.2 are kept verbatim; a small
 * §7.3 metadata extension (lyrics / copyright / time & key signature) is added
 * so the importer can persist everything the detail page needs.
 *
 * MixerPreset uses "" (empty string) instead of NULL for the global-default
 * row because SQLite UNIQUE indexes treat NULLs as distinct — a NULL songUri
 * could not enforce one-row-per-channel. `songUri.isEmpty()` == global.
 */

@Entity(tableName = "songs")
data class SongEntity(
    @PrimaryKey val uri: String,
    val title: String,
    val artist: String? = null,
    val album: String? = null,
    val durationMs: Long,
    /** MidiFileFormat.smfType (0/1/2). */
    val format: Int,
    val trackCount: Int,
    val timeDiv: Int,
    val addedAt: Long,
    val lastPlayedAt: Long? = null,
    val playCount: Int = 0,
    val rating: Int = 0,
    val isFavorite: Boolean = false,
    /** Tree-relative folder document URI, null for single-file imports. */
    val folderUri: String? = null,
    val sizeBytes: Long = 0L,
    // §7.3 metadata extension:
    val lyrics: String? = null,
    val copyright: String? = null,
    /** "numerator/denominator", e.g. "4/4"; null when the file carries none. */
    val timeSignature: String? = null,
    /** "sf:major" with sf = signed sharp/flat count, e.g. "-3:false"; null when absent. */
    val keySignature: String? = null,
)

@Entity(
    tableName = "tracks",
    primaryKeys = ["songUri", "index"],
    foreignKeys = [
        ForeignKey(
            entity = SongEntity::class,
            parentColumns = ["uri"],
            childColumns = ["songUri"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("songUri")],
)
data class TrackEntity(
    val songUri: String,
    val index: Int,
    val name: String? = null,
    /** Bitmask of MIDI channels used by this track (bit0..bit15). */
    val channelMask: Int,
    /** Distinct program numbers used in this track. */
    val programNums: Set<Int> = emptySet(),
)

@Entity(
    tableName = "mixer_presets",
    indices = [Index(value = ["songUri", "channel"], unique = true)],
)
data class MixerPresetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    /** "" = global default preset (plan §7.2「songUri 为空」). */
    val songUri: String,
    val channel: Int,
    val volume: Int = 100,
    val pan: Int = 64,
    val mute: Boolean = false,
    val solo: Boolean = false,
    val programOverride: Int? = null,
)

@Entity(tableName = "soundfonts")
data class SoundFontFileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val fileName: String,
    val path: String,
    val sizeBytes: Long,
    /** SoundFontKind name ("SF2"/"SF3"). */
    val kind: String,
    val isActive: Boolean = false,
)

@Entity(tableName = "play_queue")
data class PlayQueueEntity(
    @PrimaryKey val orderIndex: Int,
    val songUri: String,
)

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(
    tableName = "playlist_items",
    primaryKeys = ["playlistId", "orderIndex"],
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("playlistId")],
)
data class PlaylistItemEntity(
    val playlistId: Long,
    val orderIndex: Int,
    val songUri: String,
)
