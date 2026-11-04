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

    /** Persisted folder grants, newest last. Single-document grants are not folders. */
    fun folders(context: Context): List<Uri> =
        context.contentResolver.persistedUriPermissions
            .asSequence()
            .filter { it.isReadPermission && DocumentsContract.isTreeUri(it.uri) }
            .map { it.uri }
            .distinct()
            .toList()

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
}
