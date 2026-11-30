// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.core.data.scan

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Recursive SAF scanner (plan §7.1): walks a granted document tree via
 * DocumentsContract (androidx.documentfile is intentionally not used — it is
 * not in the shared catalog) and collects MIDI files by extension, with a
 * MIME-type fallback for providers that misreport names.
 */
class MidiTreeScanner(private val contentResolver: ContentResolver) {

    data class ScannedFile(
        /** Document URI usable with the tree grant. */
        val uri: String,
        val displayName: String,
        val sizeBytes: Long,
        /** URI of the containing folder document (tree root for top-level files). */
        val folderUri: String?,
    )

    suspend fun scan(treeUri: Uri, onProgress: ((found: Int) -> Unit)? = null): List<ScannedFile> =
        withContext(Dispatchers.IO) {
            val rootId = DocumentsContract.getTreeDocumentId(treeUri)
            val rootFolderUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootId).toString()
            val out = mutableListOf<ScannedFile>()
            // BFS with an explicit stack; recursion would risk deep trees.
            val stack = ArrayDeque<Pair<String, String?>>()
            stack.addLast(rootId to null)
            while (stack.isNotEmpty()) {
                val (dirDocId, dirFolderUri) = stack.removeLast()
                val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, dirDocId)
                val dirs = mutableListOf<Pair<String, String>>()
                queryChildren(childrenUri) { docId, name, mime, size ->
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId).toString()
                        dirs += docId to docUri
                    } else if (isMidiFile(name, mime)) {
                        out += ScannedFile(
                            uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId).toString(),
                            displayName = name,
                            sizeBytes = size,
                            folderUri = dirFolderUri,
                        )
                        onProgress?.invoke(out.size)
                    }
                }
                dirs.forEach { (docId, docUri) -> stack.addLast(docId to docUri) }
            }
            out
        }

    private inline fun queryChildren(
        childrenUri: Uri,
        block: (docId: String, name: String, mime: String, size: Long) -> Unit,
    ) {
        contentResolver.query(childrenUri, PROJECTION, null, null, null)?.use { c ->
            val idCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val sizeCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
            while (c.moveToNext()) {
                block(
                    c.getString(idCol) ?: continue,
                    c.getString(nameCol) ?: continue,
                    c.getString(mimeCol) ?: continue,
                    if (sizeCol >= 0 && !c.isNull(sizeCol)) c.getLong(sizeCol) else 0L,
                )
            }
        }
    }

    /** plan §7.1: extension match first, MIME as the fallback. */
    private fun isMidiFile(displayName: String, mime: String): Boolean {
        val ext = displayName.substringAfterLast('.', "").lowercase()
        if (ext in MIDI_EXTENSIONS) return true
        // Some providers suffix parameters, e.g. "audio/midi; charset=binary".
        val subtype = mime.substringAfter('/', "").substringBefore(';').trim().lowercase()
        return subtype in setOf("midi", "x-midi", "mid", "x-mid")
    }

    companion object {
        private val PROJECTION = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
        )

        /** plan §7.1 extension list. */
        val MIDI_EXTENSIONS = setOf("mid", "midi", "kar", "rmi", "xmf")

        /** Hard cap on metadata read size (MIDI files are tiny; guards against provider weirdness). */
        const val MAX_FILE_BYTES: Long = 64L * 1024 * 1024
    }
}
