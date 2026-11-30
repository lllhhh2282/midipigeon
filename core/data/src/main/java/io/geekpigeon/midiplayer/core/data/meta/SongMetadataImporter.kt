// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.core.data.meta

import android.content.ContentResolver
import android.net.Uri
import java.io.ByteArrayOutputStream
import io.geekpigeon.midiplayer.core.data.db.SongEntity
import io.geekpigeon.midiplayer.core.data.db.TrackEntity
import io.geekpigeon.midiplayer.core.data.scan.MidiTreeScanner
import io.geekpigeon.midiplayer.core.midi.EventType
import io.geekpigeon.midiplayer.core.midi.SmfParser
import io.geekpigeon.midiplayer.core.model.MidiFileFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Metadata importer (plan §7.3): parses a MIDI document through :core:midi's
 * SmfParser on a background dispatcher and maps the result onto Room rows.
 *
 * - title falls back to the display name without its extension;
 * - lyrics / copyright / time & key signature are persisted for the detail page;
 * - SMF format is inferred (contract A's MidiFile carries no format field):
 *   ≤1 track → FORMAT_0, otherwise FORMAT_1 (format 2 is vanishingly rare).
 */
class SongMetadataImporter(private val contentResolver: ContentResolver) {

    data class ImportedSong(
        val song: SongEntity,
        val tracks: List<TrackEntity>,
    )

    suspend fun import(
        uri: String,
        displayName: String,
        folderUri: String?,
        sizeBytes: Long,
        now: Long,
    ): Result<ImportedSong> = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = readDocument(Uri.parse(uri))
            val parsed = SmfParser.parseWithSysex(bytes)
            val file = parsed.file
            val meta = file.meta

            val title = meta.title?.takeIf { it.isNotBlank() }
                ?: displayName.substringBeforeLast('.', displayName)

            val song = SongEntity(
                uri = uri,
                title = title,
                artist = null, // MIDI meta carries no artist; reserved for future tagging
                album = null,
                durationMs = file.durationMs,
                format = if (file.tracks.size <= 1) MidiFileFormat.FORMAT_0.smfType
                else MidiFileFormat.FORMAT_1.smfType,
                trackCount = file.tracks.size,
                timeDiv = file.timeDiv,
                addedAt = now,
                folderUri = folderUri,
                sizeBytes = sizeBytes,
                lyrics = meta.lyrics.takeIf { it.isNotEmpty() }?.joinToString("\n"),
                copyright = meta.copyright,
                timeSignature = meta.timeSignature?.let { (n, d) -> "$n/$d" },
                keySignature = meta.keySignature?.let { (sf, major) -> "$sf:$major" },
            )

            val tracks = file.tracks.map { track ->
                TrackEntity(
                    songUri = uri,
                    index = track.index,
                    name = track.name ?: meta.trackNames.getOrNull(track.index),
                    channelMask = track.channelMask,
                    programNums = track.events
                        .asSequence()
                        .filter { it.type == EventType.PROGRAM_CHANGE }
                        .map { it.p1 }
                        .toSet(),
                )
            }
            ImportedSong(song, tracks)
        }
    }

    private fun readDocument(uri: Uri): ByteArray {
        val input = contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("cannot open $uri")
        return input.use { stream ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(64 * 1024)
            var total = 0L
            while (true) {
                val read = stream.read(buffer)
                if (read < 0) break
                total += read
                if (total > MidiTreeScanner.MAX_FILE_BYTES) {
                    throw IllegalStateException("file too large for metadata import: > $total bytes")
                }
                out.write(buffer, 0, read)
            }
            out.toByteArray()
        }
    }
}
