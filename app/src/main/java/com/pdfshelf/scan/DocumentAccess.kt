package com.pdfshelf.scan

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract

/**
 * The folders the user has handed to the app.
 *
 * Google Play does not allow `MANAGE_EXTERNAL_STORAGE` for document apps, and `READ_MEDIA_*`
 * does not cover PDFs, so the library is built from Storage Access Framework tree grants: the
 * user picks a folder once and the app keeps a persisted, revocable read permission for it.
 *
 * This replaces the old all-files approach and is what makes the app publishable.
 */
object DocumentAccess {

    private const val READ = Intent.FLAG_GRANT_READ_URI_PERMISSION

    /** A folder the user granted, with the name they will recognise from the picker. */
    data class Folder(val uri: Uri, val name: String)

    /** Persisted folder grants. Single-document grants are not folders. */
    fun folders(context: Context): List<Uri> =
        context.contentResolver.persistedUriPermissions
            .asSequence()
            .filter { it.isReadPermission && DocumentsContract.isTreeUri(it.uri) }
            .map { it.uri }
            .distinct()
            .toList()

    fun foldersDetailed(context: Context): List<Folder> =
        folders(context).map { Folder(it, label(context, it)) }

    fun hasFolders(context: Context): Boolean = folders(context).isNotEmpty()

    fun add(context: Context, uri: Uri) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(uri, READ)
        }
    }

    fun remove(context: Context, uri: Uri) {
        runCatching {
            context.contentResolver.releasePersistableUriPermission(uri, READ)
        }
    }

    /** Display name of the granted folder, as shown in the system picker. */
    fun label(context: Context, tree: Uri): String = runCatching {
        val document = DocumentsContract.buildDocumentUriUsingTree(
            tree,
            DocumentsContract.getTreeDocumentId(tree),
        )
        context.contentResolver.query(
            document,
            arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null,
            null,
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull()?.takeIf { it.isNotBlank() } ?: "Folder"

    /**
     * Where the system picker should open. Download itself cannot be granted (Android 11+
     * blocks it), and opening there just shows a red "can't use this folder" banner, so the
     * picker starts in Documents and the copy tells people Download needs a subfolder.
     */
    fun suggestedStart(): Uri? = runCatching {
        DocumentsContract.buildDocumentUri(
            "com.android.externalstorage.documents",
            "primary:Documents",
        )
    }.getOrNull()
}
