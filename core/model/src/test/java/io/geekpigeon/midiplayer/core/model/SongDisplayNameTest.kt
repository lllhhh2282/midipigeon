// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SongDisplayNameTest {

    @Test
    fun extractsCleanFilenameFromSafAndFileUris() {
        assertEquals(
            "Canon in D",
            SongDisplayName.filenameFromUri("content://com.android.externalstorage.documents/tree/primary%3AMusic/document/primary%3AMusic%2FCanon%20in%20D.mid"),
        )
        assertEquals(
            "root_song",
            SongDisplayName.filenameFromUri("content://com.android.externalstorage.documents/document/primary%3Aroot_song.midi"),
        )
        assertEquals(
            "01.序曲+终章",
            SongDisplayName.filenameFromUri("file:///storage/emulated/0/Music/01.%E5%BA%8F%E6%9B%B2+%E7%BB%88%E7%AB%A0.kar"),
        )
        assertNull(SongDisplayName.filenameFromUri("   "))
    }

    @Test
    fun resolveSwitchesBetweenMetadataTitleAndFilename() {
        val uri = "content://demo/primary%3AMusic%2Fmy_file_name.mid"
        assertEquals(
            "Track Title",
            SongDisplayName.resolve(uri = uri, songTitle = "Track Title", showFilename = false),
        )
        assertEquals(
            "my_file_name",
            SongDisplayName.resolve(uri = uri, songTitle = "Track Title", showFilename = true),
        )
        assertEquals(
            "my_file_name",
            SongDisplayName.resolve(uri = uri, songTitle = null, showFilename = false),
        )
    }
}
