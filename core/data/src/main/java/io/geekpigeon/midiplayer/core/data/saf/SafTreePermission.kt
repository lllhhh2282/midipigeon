// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.core.data.saf

import android.content.Context
import android.content.Intent
import android.content.UriPermission
import android.net.Uri
import androidx.core.content.edit

/**
 * SAF tree authorization + persistence (plan §7.1).
 *
 * The UI layer launches [treePickerIntent] via ActivityResultContracts
 * StartActivityForResult; on OK it hands the returned URI to [rememberTree],
 * which calls takePersistableUriPermission so the grant survives reboots.
 * "Open single file shared by another app" uses the same flow via
 * [rememberSingleFile]. No MANAGE_EXTERNAL_STORAGE, no legacy storage
 * permissions (plan §7.1).
 */
class SafTreePermission(private val context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** URI of the library root the user granted, or null. */
    val rememberedTree: Uri?
        get() = prefs.getString(KEY_TREE_URI, null)?.let(Uri::parse)

    /** Build the picker intent; UI launches it and feeds the result back. */
    fun treePickerIntent(): Intent {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
        // Intent.EXTRA_INITIAL_URI is not exposed on this compileSdk's stubs;
        // its wire value is stable since API 26.
        rememberedTree?.let { intent.putExtra("android.provider.extra.INITIAL_URI", it) }
        return intent
    }

    fun singleFilePickerIntent(): Intent =
        Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, MIME_TYPES.toTypedArray())
        }

    /** Persist a granted tree URI (call from the picker result callback). */
    fun rememberTree(uri: Uri) {
        context.contentResolver.takePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION,
        )
        prefs.edit { putString(KEY_TREE_URI, uri.toString()) }
    }

    /** Persist a granted single-document URI. */
    fun rememberSingleFile(uri: Uri) {
        context.contentResolver.takePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION,
        )
    }

    /** True while the persisted read grant for [uri] is still held. */
    fun isGranted(uri: Uri): Boolean =
        context.contentResolver.persistedUriPermissions.any { perm ->
            perm.isReadPermission && (perm.uri == uri || isPrefixGrantFor(perm, uri))
        }

    fun hasGrantedTree(): Boolean = rememberedTree?.let(::isGranted) == true

    fun releaseTree() {
        rememberedTree?.let { uri ->
            runCatching {
                context.contentResolver.releasePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            prefs.edit { remove(KEY_TREE_URI) }
        }
    }

    /**
     * A tree grant covers every document inside it. PersistedUriPermission has
     * no prefix API, so compare the documentId path prefix on the same authority.
     */
    private fun isPrefixGrantFor(perm: UriPermission, uri: Uri): Boolean {
        if (perm.uri.scheme != "content" || uri.scheme != "content") return false
        if (perm.uri.authority != uri.authority) return false
        val grantDocId = perm.uri.getQueryParameter("documentId") ?: return false
        val docId = uri.getQueryParameter("documentId") ?: return false
        return docId == grantDocId || docId.startsWith("$grantDocId/")
    }

    companion object {
        private const val PREFS_NAME = "midipigeon_data"
        private const val KEY_TREE_URI = "library_tree_uri"

        /** MIME fallback for providers that report something more specific than extension. */
        val MIME_TYPES = listOf(
            "audio/midi",
            "audio/x-midi",
            "audio/mid",
            "audio/x-mid",
        )
    }
}
