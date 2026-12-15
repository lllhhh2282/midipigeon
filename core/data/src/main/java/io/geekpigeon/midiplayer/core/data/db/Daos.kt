// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.core.data.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface SongDao {
    @Upsert
    suspend fun upsertAll(songs: List<SongEntity>)

    @Upsert
    suspend fun upsert(song: SongEntity)

    @Query("SELECT * FROM songs ORDER BY title COLLATE NOCASE")
    fun observeAll(): Flow<List<SongEntity>>

    @Query("SELECT * FROM songs WHERE uri = :uri")
    fun observeByUri(uri: String): Flow<SongEntity?>

    @Query("SELECT * FROM songs WHERE uri = :uri")
    suspend fun getByUri(uri: String): SongEntity?

    @Query("SELECT uri FROM songs")
    suspend fun getAllUris(): List<String>

    @Query("SELECT * FROM songs WHERE isFavorite = 1 ORDER BY title COLLATE NOCASE")
    fun observeFavorites(): Flow<List<SongEntity>>

    @Query("SELECT * FROM songs WHERE lastPlayedAt IS NOT NULL ORDER BY lastPlayedAt DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<SongEntity>>

    @Query("SELECT * FROM songs WHERE album IS NOT NULL AND album = :album ORDER BY title COLLATE NOCASE")
    fun observeByAlbum(album: String): Flow<List<SongEntity>>

    @Query("SELECT DISTINCT album FROM songs WHERE album IS NOT NULL ORDER BY album COLLATE NOCASE")
    fun observeAlbumNames(): Flow<List<String>>

    @Query("SELECT * FROM songs WHERE artist IS NOT NULL AND artist = :artist ORDER BY title COLLATE NOCASE")
    fun observeByArtist(artist: String): Flow<List<SongEntity>>

    @Query("SELECT DISTINCT artist FROM songs WHERE artist IS NOT NULL ORDER BY artist COLLATE NOCASE")
    fun observeArtistNames(): Flow<List<String>>

    @Query("SELECT * FROM songs WHERE folderUri = :folderUri ORDER BY title COLLATE NOCASE")
    fun observeByFolder(folderUri: String): Flow<List<SongEntity>>

    @Query("SELECT DISTINCT folderUri FROM songs WHERE folderUri IS NOT NULL ORDER BY folderUri")
    fun observeFolderUris(): Flow<List<String>>

    @Query("UPDATE songs SET isFavorite = :favorite WHERE uri = :uri")
    suspend fun setFavorite(uri: String, favorite: Boolean)

    @Query("UPDATE songs SET rating = :rating WHERE uri = :uri")
    suspend fun setRating(uri: String, rating: Int)

    @Query("UPDATE songs SET playCount = playCount + 1, lastPlayedAt = :now WHERE uri = :uri")
    suspend fun markPlayed(uri: String, now: Long)

    @Query("DELETE FROM songs WHERE uri IN (:uris)")
    suspend fun deleteByUris(uris: List<String>)

    /** Tree-managed songs only (folderUri NOT NULL) — single-file imports are never pruned. */
    @Query("DELETE FROM songs WHERE folderUri IS NOT NULL AND uri NOT IN (:keepUris)")
    suspend fun deleteTreeSongsNotIn(keepUris: List<String>)
}

@Dao
interface TrackDao {
    @androidx.room.Insert(onConflict = androidx.room.OnConflictStrategy.REPLACE)
    suspend fun insertAll(tracks: List<TrackEntity>)

    @Query("DELETE FROM tracks WHERE songUri = :songUri")
    suspend fun deleteForSong(songUri: String)

    @Query("SELECT * FROM tracks WHERE songUri = :songUri ORDER BY `index`")
    fun observeForSong(songUri: String): Flow<List<TrackEntity>>
}

@Dao
interface MixerPresetDao {
    @Upsert
    suspend fun upsert(preset: MixerPresetEntity)

    /** Global rows use songUri = "" (see Entities.kt). */
    @Query("SELECT * FROM mixer_presets WHERE songUri = '' ORDER BY channel")
    fun observeGlobal(): Flow<List<MixerPresetEntity>>

    @Query("SELECT * FROM mixer_presets WHERE songUri = :songUri ORDER BY channel")
    fun observeForSong(songUri: String): Flow<List<MixerPresetEntity>>

    @Query("DELETE FROM mixer_presets WHERE songUri = :songUri")
    suspend fun deleteForSong(songUri: String)
}

@Dao
interface SoundFontDao {
    @Upsert
    suspend fun upsert(sf: SoundFontFileEntity)

    @Query("SELECT * FROM soundfonts ORDER BY fileName COLLATE NOCASE")
    fun observeAll(): Flow<List<SoundFontFileEntity>>

    @Query("UPDATE soundfonts SET isActive = 0")
    suspend fun deactivateAll()

    @Query("UPDATE soundfonts SET isActive = :active WHERE id = :id")
    suspend fun setActive(id: Long, active: Boolean)

    @Query("DELETE FROM soundfonts WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface PlayQueueDao {
    @androidx.room.Insert(onConflict = androidx.room.OnConflictStrategy.REPLACE)
    suspend fun insertAll(entries: List<PlayQueueEntity>)

    @Query("SELECT * FROM play_queue ORDER BY orderIndex")
    fun observeQueue(): Flow<List<PlayQueueEntity>>

    @Query("SELECT * FROM play_queue ORDER BY orderIndex")
    suspend fun getQueueSnapshot(): List<PlayQueueEntity>

    @Query("DELETE FROM play_queue")
    suspend fun clear()
}

@Dao
interface PlaylistDao {
    @androidx.room.Insert
    suspend fun insertPlaylist(playlist: PlaylistEntity): Long

    @Query("SELECT * FROM playlists ORDER BY updatedAt DESC, id DESC")
    fun observePlaylists(): Flow<List<PlaylistEntity>>

    @Query("SELECT * FROM playlists WHERE id = :playlistId")
    suspend fun getPlaylist(playlistId: Long): PlaylistEntity?

    @Query("UPDATE playlists SET name = :name, updatedAt = :updatedAt WHERE id = :playlistId")
    suspend fun renamePlaylist(playlistId: Long, name: String, updatedAt: Long)

    @Query("UPDATE playlists SET updatedAt = :updatedAt WHERE id = :playlistId")
    suspend fun touchPlaylist(playlistId: Long, updatedAt: Long)

    @Query("DELETE FROM playlists WHERE id = :playlistId")
    suspend fun deletePlaylist(playlistId: Long)

    @Query("SELECT * FROM playlist_items ORDER BY playlistId, orderIndex")
    fun observeAllItems(): Flow<List<PlaylistItemEntity>>

    @Query("SELECT * FROM playlist_items WHERE playlistId = :playlistId ORDER BY orderIndex")
    fun observeItemsForPlaylist(playlistId: Long): Flow<List<PlaylistItemEntity>>

    @Query("SELECT * FROM playlist_items WHERE playlistId = :playlistId ORDER BY orderIndex")
    suspend fun getItemsForPlaylist(playlistId: Long): List<PlaylistItemEntity>

    @androidx.room.Insert(onConflict = androidx.room.OnConflictStrategy.REPLACE)
    suspend fun insertItems(items: List<PlaylistItemEntity>)

    @Query("DELETE FROM playlist_items WHERE playlistId = :playlistId")
    suspend fun deleteItemsForPlaylist(playlistId: Long)
}
