// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.core.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionError
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import io.geekpigeon.midiplayer.core.data.LibraryRepository
import io.geekpigeon.midiplayer.core.model.Song
import io.geekpigeon.midiplayer.core.model.SongDisplayName
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * MediaLibrarySession 的库浏览回调（T6.1，plan §9）：给 Android Auto / 系统媒体浏览器
 * 提供「最近播放 / 收藏 / 全部 / 专辑 / 艺术家」五节点树，叶子为可点播的 [Song]。
 *
 * 节点 mediaId 方案（叶子 songUri 为 content:// 或 file:// URI，与节点 id 无歧义）：
 * - `root`：根，五个分类节点
 * - `recent` / `favorites` / `all`：扁平歌曲列表
 * - `albums` / `artists`：分组列表；依赖 Song.album / Song.artist 字段，
 *   字段全空时 DAO 返回空 → 该节点报空目录（plan §9 要求）
 * - `album/<名称>` / `artist/<名称>`：分组内歌曲列表
 *
 * 数据经 [LibraryRepository] 的 Room Flow 读取（`first()` 取快照）；点播由
 * Media3 把叶子 MediaItem 路由回 [MidiPigeonPlayer.handleSetMediaItems] →
 * [PlaybackController.playQueue]，本类只负责浏览，不触碰传输控制。
 *
 * 回调方法是 ListenableFuture 签名（media3 1.11.1 无 suspend 变体），
 * 内部以 [SettableFuture] 桥接协程；分页按 Auto 传来的 page/pageSize 截断，
 * pageSize<=0 视为不分页（整目录返回），并设 [MAX_PAGE_SIZE] 上限防爆。
 */
class MediaLibraryBrowseCallback(
    private val library: LibraryRepository,
    private val showFilenameProvider: () -> Boolean = { false },
) : MediaLibraryService.MediaLibrarySession.Callback {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** 随 [MidiPigeonMediaSessionService.onDestroy] 调用，取消在途库查询。 */
    fun shutdown() = scope.cancel()

    override fun onGetLibraryRoot(
        session: MediaLibraryService.MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        params: MediaLibraryService.LibraryParams?,
    ): ListenableFuture<LibraryResult<MediaItem>> = asyncResult {
        LibraryResult.ofItem(rootItem(), params)
    }

    override fun onGetItem(
        session: MediaLibraryService.MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        mediaId: String,
    ): ListenableFuture<LibraryResult<MediaItem>> = asyncResult {
        nodeItem(mediaId)?.let { return@asyncResult LibraryResult.ofItem(it, null) }
        val song = library.observeSong(mediaId).first()
        if (song != null) {
            LibraryResult.ofItem(songItem(song), null)
        } else {
            LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
        }
    }

    override fun onGetChildren(
        session: MediaLibraryService.MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        parentId: String,
        page: Int,
        pageSize: Int,
        params: MediaLibraryService.LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = asyncResult {
        val children = when {
            parentId == NODE_ROOT -> rootChildren()
            parentId == NODE_RECENT ->
                library.observeRecent(RECENT_LIMIT).first().map(::songItem)
            parentId == NODE_FAVORITES ->
                library.observeFavorites().first().map(::songItem)
            parentId == NODE_ALL ->
                library.observeSongs().first().map(::songItem)
            parentId == NODE_PLAYLISTS ->
                library.observePlaylists().first().map {
                    groupItem(PLAYLIST_PREFIX + it.id, it.name)
                }
            parentId == NODE_ALBUMS ->
                library.observeAlbums().first().map {
                    groupItem(ALBUM_PREFIX + it, it)
                }
            parentId == NODE_ARTISTS ->
                library.observeArtists().first().map {
                    groupItem(ARTIST_PREFIX + it, it)
                }
            parentId.startsWith(PLAYLIST_PREFIX) -> {
                val id = parentId.removePrefix(PLAYLIST_PREFIX).toLongOrNull()
                if (id == null) {
                    emptyList()
                } else {
                    val pl = library.observePlaylists().first().firstOrNull { it.id == id }
                    val byUri = library.observeSongs().first().associateBy { it.uri }
                    pl?.songUris.orEmpty().mapNotNull { uri -> byUri[uri]?.let(::songItem) }
                }
            }
            parentId.startsWith(ALBUM_PREFIX) ->
                library.observeAlbumSongs(parentId.removePrefix(ALBUM_PREFIX)).first().map(::songItem)
            parentId.startsWith(ARTIST_PREFIX) ->
                library.observeArtistSongs(parentId.removePrefix(ARTIST_PREFIX)).first().map(::songItem)
            else -> emptyList()
        }
        LibraryResult.ofItemList(children.paged(page, pageSize), params)
    }

    // ---- 节点构建 ----

    private fun rootItem(): MediaItem = nodeItem(NODE_ROOT, ROOT_TITLE, MediaMetadata.FOLDER_TYPE_MIXED)

    private fun rootChildren(): List<MediaItem> = listOf(
        nodeItem(NODE_RECENT, RECENT_TITLE, MediaMetadata.FOLDER_TYPE_TITLES),
        nodeItem(NODE_FAVORITES, FAVORITES_TITLE, MediaMetadata.FOLDER_TYPE_TITLES),
        nodeItem(NODE_PLAYLISTS, PLAYLISTS_TITLE, MediaMetadata.FOLDER_TYPE_PLAYLISTS),
        nodeItem(NODE_ALL, ALL_TITLE, MediaMetadata.FOLDER_TYPE_TITLES),
        nodeItem(NODE_ALBUMS, ALBUMS_TITLE, MediaMetadata.FOLDER_TYPE_ALBUMS),
        nodeItem(NODE_ARTISTS, ARTISTS_TITLE, MediaMetadata.FOLDER_TYPE_ARTISTS),
    )

    /** 已知节点 id（含 album/artist/playlist 分组）→ 可浏览 MediaItem；songUri 等返回 null。 */
    private fun nodeItem(mediaId: String): MediaItem? = when (mediaId) {
        NODE_ROOT -> rootItem()
        NODE_RECENT -> nodeItem(NODE_RECENT, RECENT_TITLE, MediaMetadata.FOLDER_TYPE_TITLES)
        NODE_FAVORITES -> nodeItem(NODE_FAVORITES, FAVORITES_TITLE, MediaMetadata.FOLDER_TYPE_TITLES)
        NODE_PLAYLISTS -> nodeItem(NODE_PLAYLISTS, PLAYLISTS_TITLE, MediaMetadata.FOLDER_TYPE_PLAYLISTS)
        NODE_ALL -> nodeItem(NODE_ALL, ALL_TITLE, MediaMetadata.FOLDER_TYPE_TITLES)
        NODE_ALBUMS -> nodeItem(NODE_ALBUMS, ALBUMS_TITLE, MediaMetadata.FOLDER_TYPE_ALBUMS)
        NODE_ARTISTS -> nodeItem(NODE_ARTISTS, ARTISTS_TITLE, MediaMetadata.FOLDER_TYPE_ARTISTS)
        else -> when {
            mediaId.startsWith(PLAYLIST_PREFIX) ->
                groupItem(mediaId, mediaId.removePrefix(PLAYLIST_PREFIX))
            mediaId.startsWith(ALBUM_PREFIX) ->
                groupItem(mediaId, mediaId.removePrefix(ALBUM_PREFIX))
            mediaId.startsWith(ARTIST_PREFIX) ->
                groupItem(mediaId, mediaId.removePrefix(ARTIST_PREFIX))
            else -> null
        }
    }

    private fun nodeItem(id: String, title: String, folderType: Int): MediaItem =
        MediaItem.Builder()
            .setMediaId(id)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setIsBrowsable(true)
                    .setIsPlayable(false)
                    .setFolderType(folderType)
                    .build()
            )
            .build()

    private fun groupItem(id: String, title: String): MediaItem =
        nodeItem(id, title, MediaMetadata.FOLDER_TYPE_TITLES)

    /** 叶子：mediaId = songUri（契约：Song 身份即其 URI 字符串）。 */
    private fun songItem(song: Song): MediaItem =
        MediaItem.Builder()
            .setMediaId(song.uri)
            .setUri(song.uri)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(SongDisplayName.resolve(song.uri, song.title, showFilenameProvider()))
                    .setArtist(song.artist)
                    .setAlbumTitle(song.album)
                    .setIsPlayable(true)
                    .setIsBrowsable(false)
                    .build()
            )
            .build()

    // ---- 工具 ----

    /**
     * ListenableFuture ↔ 协程桥（guava 在 media3-session 传递依赖上，SettableFuture 免新别名）。
     * 异常统一映射为 ERROR_UNKNOWN，保证 future 必然完成（Auto 侧不悬挂）。
     */
    private fun <T : Any> asyncResult(
        block: suspend () -> LibraryResult<T>,
    ): ListenableFuture<LibraryResult<T>> {
        val result = SettableFuture.create<LibraryResult<T>>()
        scope.launch {
            try {
                result.set(block())
            } catch (e: CancellationException) {
                result.set(LibraryResult.ofError<T>(SessionError.ERROR_UNKNOWN))
                throw e
            } catch (e: Exception) {
                result.set(LibraryResult.ofError<T>(SessionError.ERROR_UNKNOWN))
            }
        }
        return result
    }

    /** page/pageSize 截断：pageSize<=0 = 整目录；page 越界返回空页。 */
    private fun <T> List<T>.paged(page: Int, pageSize: Int): List<T> {
        val size = pageSize.coerceIn(0, MAX_PAGE_SIZE)
        if (size == 0) return this
        val from = page.coerceAtLeast(0).toLong() * size
        if (from >= this.size) return emptyList()
        return subList(from.toInt(), minOf(from.toInt() + size, this.size))
    }

    companion object {
        const val NODE_ROOT = "root"
        const val NODE_RECENT = "recent"
        const val NODE_FAVORITES = "favorites"
        const val NODE_PLAYLISTS = "playlists"
        const val NODE_ALL = "all"
        const val NODE_ALBUMS = "albums"
        const val NODE_ARTISTS = "artists"

        private const val PLAYLIST_PREFIX = "playlist/"
        private const val ALBUM_PREFIX = "album/"
        private const val ARTIST_PREFIX = "artist/"

        private const val ROOT_TITLE = "MIDIPigeon"
        private const val RECENT_TITLE = "最近播放"
        private const val FAVORITES_TITLE = "收藏"
        private const val PLAYLISTS_TITLE = "播放列表"
        private const val ALL_TITLE = "全部曲目"
        private const val ALBUMS_TITLE = "专辑"
        private const val ARTISTS_TITLE = "艺术家"

        /** 最近播放节点条数（Auto 首屏量级）。 */
        private const val RECENT_LIMIT = 20
        private const val MAX_PAGE_SIZE = 500
    }
}
