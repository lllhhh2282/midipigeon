// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.core.data

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import io.geekpigeon.midiplayer.core.data.db.AppDatabase
import io.geekpigeon.midiplayer.core.data.db.MixerPresetEntity
import io.geekpigeon.midiplayer.core.data.db.PlayQueueEntity
import io.geekpigeon.midiplayer.core.data.db.PlaylistEntity
import io.geekpigeon.midiplayer.core.data.db.PlaylistItemEntity
import io.geekpigeon.midiplayer.core.data.db.SoundFontFileEntity
import io.geekpigeon.midiplayer.core.data.db.SongEntity
import io.geekpigeon.midiplayer.core.data.db.TrackEntity
import io.geekpigeon.midiplayer.core.data.db.toDetail
import io.geekpigeon.midiplayer.core.data.db.toDomain
import io.geekpigeon.midiplayer.core.data.meta.SongMetadataImporter
import io.geekpigeon.midiplayer.core.data.saf.SafTreePermission
import io.geekpigeon.midiplayer.core.data.scan.MidiTreeScanner
import io.geekpigeon.midiplayer.core.model.ChannelMixerState
import io.geekpigeon.midiplayer.core.model.PlayQueueEntry
import io.geekpigeon.midiplayer.core.model.Playlist
import io.geekpigeon.midiplayer.core.model.Song
import io.geekpigeon.midiplayer.core.model.SongDetail
import io.geekpigeon.midiplayer.core.model.SoundFontInfo
import io.geekpigeon.midiplayer.core.model.TrackInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Library facade for the UI / playback layers (plan §7).
 *
 * Construct with [create] at the app edge (Hilt provider or Application init);
 * everything inside is plain constructor injection. Exposes domain models from
 * :core:model, never Room entities.
 */
class LibraryRepository(
    private val db: AppDatabase,
    private val scanner: MidiTreeScanner,
    private val importer: SongMetadataImporter,
) {

    data class SyncStats(val added: Int, val updated: Int, val removed: Int, val failed: Int)

    // ---- Library browsing (plan §8: 全部/专辑/艺术家/文件夹/收藏/最近) ----

    fun observeSongs(): Flow<List<Song>> =
        db.songDao().observeAll().map { list -> list.map(SongEntity::toDomain) }

    fun observeSong(uri: String): Flow<Song?> =
        db.songDao().observeByUri(uri).map { it?.toDomain() }

    /** Detail-page view (plan §7.3): song + lyrics / copyright / time & key signature. */
    fun observeSongDetail(songUri: String): Flow<SongDetail?> =
        db.songDao().observeByUri(songUri).map { it?.toDetail() }

    fun observeFavorites(): Flow<List<Song>> =
        db.songDao().observeFavorites().map { list -> list.map(SongEntity::toDomain) }

    fun observeRecent(limit: Int = 20): Flow<List<Song>> =
        db.songDao().observeRecent(limit).map { list -> list.map(SongEntity::toDomain) }

    fun observeAlbums(): Flow<List<String>> = db.songDao().observeAlbumNames()

    fun observeAlbumSongs(album: String): Flow<List<Song>> =
        db.songDao().observeByAlbum(album).map { list -> list.map(SongEntity::toDomain) }

    fun observeArtists(): Flow<List<String>> = db.songDao().observeArtistNames()

    fun observeArtistSongs(artist: String): Flow<List<Song>> =
        db.songDao().observeByArtist(artist).map { list -> list.map(SongEntity::toDomain) }

    fun observeFolders(): Flow<List<String>> = db.songDao().observeFolderUris()

    fun observeFolderSongs(folderUri: String): Flow<List<Song>> =
        db.songDao().observeByFolder(folderUri).map { list -> list.map(SongEntity::toDomain) }

    fun observeTracks(songUri: String): Flow<List<TrackInfo>> =
        db.trackDao().observeForSong(songUri).map { list -> list.map(TrackEntity::toDomain) }

    // ---- User actions ----

    suspend fun setFavorite(uri: String, favorite: Boolean) =
        db.songDao().setFavorite(uri, favorite)

    suspend fun setRating(uri: String, rating: Int) =
        db.songDao().setRating(uri, rating.coerceIn(0, 5))

    suspend fun markPlayed(uri: String, now: Long = System.currentTimeMillis()) =
        db.songDao().markPlayed(uri, now)

    // ---- Import / sync (scan + metadata + incremental update) ----

    /** Imports one document shared by another app (plan §7.1「最近使用的文档/分享」). */
    suspend fun importSingleFile(uri: Uri, displayName: String, sizeBytes: Long): Result<Song> =
        importer.import(
            uri = uri.toString(),
            displayName = displayName,
            folderUri = null,
            sizeBytes = sizeBytes,
            now = System.currentTimeMillis(),
        ).map { imported ->
            upsertSongWithTracks(imported.song, imported.tracks)
            imported.song.toDomain()
        }

    /**
     * Full sync of a granted tree: recursive scan → metadata import → upsert,
     * then prune tree-managed rows that no longer exist (single-file imports
     * are never pruned). Batched to stay inside SQLite's variable limit.
     */
    suspend fun syncLibrary(treeUri: Uri, onProgress: ((scanned: Int) -> Unit)? = null): SyncStats =
        withContext(Dispatchers.IO) {
            val files = scanner.scan(treeUri, onProgress)
            val now = System.currentTimeMillis()
            val existing = db.songDao().getAllUris().toSet()
            var failed = 0
            files.forEach { file ->
                val imported = importer.import(
                    uri = file.uri,
                    displayName = file.displayName,
                    folderUri = file.folderUri,
                    sizeBytes = file.sizeBytes,
                    now = now,
                )
                imported.onSuccess { upsertSongWithTracks(it.song, it.tracks) }
                imported.onFailure { failed++ }
            }
            val found = files.map { it.uri }.toSet()
            var removed = 0
            (existing - found).chunked(SQLITE_VARIABLE_LIMIT).forEach { stale ->
                // Only tree-managed rows are pruned here.
                val gone = stale.filter { db.songDao().getByUri(it)?.folderUri != null }
                if (gone.isNotEmpty()) db.songDao().deleteByUris(gone)
                removed += gone.size
            }
            SyncStats(
                added = (found - existing).size,
                updated = (found intersect existing).size,
                removed = removed,
                failed = failed,
            )
        }

    private suspend fun upsertSongWithTracks(song: SongEntity, tracks: List<TrackEntity>) {
        db.withTransaction {
            db.songDao().upsert(song)
            db.trackDao().deleteForSong(song.uri)
            db.trackDao().insertAll(tracks)
        }
    }

    // ---- Mixer presets (plan §7.2: songUri "" = global default) ----

    fun observeGlobalMixerPresets(): Flow<List<ChannelMixerState>> =
        db.mixerPresetDao().observeGlobal().map { list -> list.map(MixerPresetEntity::toDomain) }

    fun observeSongMixerPresets(songUri: String): Flow<List<ChannelMixerState>> =
        db.mixerPresetDao().observeForSong(songUri).map { list -> list.map(MixerPresetEntity::toDomain) }

    suspend fun upsertMixerPreset(preset: MixerPresetEntity) =
        db.mixerPresetDao().upsert(preset)

    // ---- SoundFont registry ----

    fun observeSoundFonts(): Flow<List<SoundFontInfo>> =
        db.soundFontDao().observeAll().map { list -> list.map(SoundFontFileEntity::toDomain) }

    suspend fun upsertSoundFont(sf: SoundFontFileEntity) = db.soundFontDao().upsert(sf)

    suspend fun setActiveSoundFont(id: Long) {
        db.withTransaction {
            db.soundFontDao().deactivateAll()
            db.soundFontDao().setActive(id, true)
        }
    }

    suspend fun deleteSoundFont(id: Long) = db.soundFontDao().delete(id)

    // ---- Play queue ----

    fun observePlayQueue(): Flow<List<PlayQueueEntry>> =
        db.playQueueDao().observeQueue().map { list -> list.map(PlayQueueEntity::toDomain) }

    suspend fun getPlayQueueSnapshot(): List<PlayQueueEntry> =
        db.playQueueDao().getQueueSnapshot().map(PlayQueueEntity::toDomain)

    suspend fun replacePlayQueue(songUris: List<String>) {
        db.withTransaction {
            db.playQueueDao().clear()
            if (songUris.isNotEmpty()) {
                db.playQueueDao().insertAll(
                    songUris.mapIndexed { index, uri -> PlayQueueEntity(orderIndex = index, songUri = uri) },
                )
            }
        }
    }

    suspend fun clearPlayQueue() = db.playQueueDao().clear()

    // ---- Custom playlists ----

    fun observePlaylists(): Flow<List<Playlist>> = combine(
        db.playlistDao().observePlaylists(),
        db.playlistDao().observeAllItems(),
    ) { playlists, allItems ->
        val grouped = allItems.groupBy { it.playlistId }
        playlists.map { entity ->
            Playlist(
                id = entity.id,
                name = entity.name,
                songUris = grouped[entity.id].orEmpty().map { it.songUri },
                createdAt = entity.createdAt,
                updatedAt = entity.updatedAt,
            )
        }
    }

    suspend fun createPlaylist(name: String, songUris: List<String> = emptyList()): Long {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "Playlist name cannot be blank" }
        val now = System.currentTimeMillis()
        return db.withTransaction {
            val id = db.playlistDao().insertPlaylist(
                PlaylistEntity(name = trimmed, createdAt = now, updatedAt = now),
            )
            if (songUris.isNotEmpty()) {
                db.playlistDao().insertItems(
                    songUris.mapIndexed { index, uri ->
                        PlaylistItemEntity(playlistId = id, orderIndex = index, songUri = uri)
                    },
                )
            }
            id
        }
    }

    suspend fun renamePlaylist(playlistId: Long, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return
        db.playlistDao().renamePlaylist(playlistId, trimmed, System.currentTimeMillis())
    }

    suspend fun deletePlaylist(playlistId: Long) {
        db.playlistDao().deletePlaylist(playlistId)
    }

    suspend fun addSongsToPlaylist(playlistId: Long, songUris: List<String>) {
        if (songUris.isEmpty()) return
        val now = System.currentTimeMillis()
        db.withTransaction {
            val existing = db.playlistDao().getItemsForPlaylist(playlistId).map { it.songUri }
            val merged = existing + songUris
            db.playlistDao().deleteItemsForPlaylist(playlistId)
            db.playlistDao().insertItems(
                merged.mapIndexed { index, uri ->
                    PlaylistItemEntity(playlistId = playlistId, orderIndex = index, songUri = uri)
                },
            )
            db.playlistDao().touchPlaylist(playlistId, now)
        }
    }

    suspend fun removeSongFromPlaylist(playlistId: Long, orderIndex: Int) {
        val now = System.currentTimeMillis()
        db.withTransaction {
            val items = db.playlistDao().getItemsForPlaylist(playlistId).map { it.songUri }.toMutableList()
            if (orderIndex !in items.indices) return@withTransaction
            items.removeAt(orderIndex)
            db.playlistDao().deleteItemsForPlaylist(playlistId)
            if (items.isNotEmpty()) {
                db.playlistDao().insertItems(
                    items.mapIndexed { index, uri ->
                        PlaylistItemEntity(playlistId = playlistId, orderIndex = index, songUri = uri)
                    },
                )
            }
            db.playlistDao().touchPlaylist(playlistId, now)
        }
    }

    suspend fun moveSongInPlaylist(playlistId: Long, fromIndex: Int, toIndex: Int) {
        if (fromIndex == toIndex) return
        val now = System.currentTimeMillis()
        db.withTransaction {
            val items = db.playlistDao().getItemsForPlaylist(playlistId).map { it.songUri }.toMutableList()
            if (fromIndex !in items.indices || toIndex !in items.indices) return@withTransaction
            val moved = items.removeAt(fromIndex)
            items.add(toIndex, moved)
            db.playlistDao().deleteItemsForPlaylist(playlistId)
            db.playlistDao().insertItems(
                items.mapIndexed { index, uri ->
                    PlaylistItemEntity(playlistId = playlistId, orderIndex = index, songUri = uri)
                },
            )
            db.playlistDao().touchPlaylist(playlistId, now)
        }
    }

    companion object {
        private const val SQLITE_VARIABLE_LIMIT = 500

        /**
         * 元数据编解码版本：2 = SmfParser GBK/UTF-8 自动检测（修复中文乱码）。
         * 旧版本库（ISO-8859-1 直解）的数据行带乱码标题/歌词/轨道名——用户
         * 不会主动点刷新，这里在进程首次创建仓库时自动全量重扫一次迁移。
         * 版本号先落盘，失败也只尝试一次。
         */
        private const val META_CODEC_VERSION = 2
        private const val PREFS = "midipigeon_data"
        private const val KEY_META_CODEC = "meta_codec_version"

        @Volatile
        private var migrationChecked = false

        private val migrationScope = kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.SupervisorJob() + Dispatchers.IO,
        )

        fun create(context: Context): LibraryRepository {
            val appContext = context.applicationContext
            val db = AppDatabase.get(appContext)
            val contentResolver = appContext.contentResolver
            val repo = LibraryRepository(
                db = db,
                scanner = MidiTreeScanner(contentResolver),
                importer = SongMetadataImporter(contentResolver),
            )
            if (!migrationChecked) {
                migrationChecked = true
                val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                if (prefs.getInt(KEY_META_CODEC, 1) < META_CODEC_VERSION) {
                    prefs.edit().putInt(KEY_META_CODEC, META_CODEC_VERSION).apply()
                    val saf = SafTreePermission(appContext)
                    val tree = saf.rememberedTree
                    if (tree != null && saf.hasGrantedTree()) {
                        migrationScope.launch {
                            runCatching { repo.syncLibrary(tree) }
                        }
                    }
                }
            }
            return repo
        }
    }
}
