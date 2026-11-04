package com.pdfshelf.scan

import android.content.ContentUris
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File

/**
 * Reads the device's PDF list from MediaStore.
 *
 * MediaStore is the right primary source: it is already an indexed table, it covers Download,
 * Documents, WhatsApp's `Android/media/.../WhatsApp Documents` and browser caches, and it
 * exposes a generation counter so re-indexing can be skipped entirely when nothing changed.
 *
 * Everything here runs on a background dispatcher and is expected to be called through
 * [com.pdfshelf.data.PdfRepository].
 */
class MediaStoreScanner(private val context: Context) {

    private val collection: android.net.Uri =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Files.getContentUri("external")
        }

    /**
     * Monotonic counter bumped by MediaProvider on every insert / update / delete.
     * Comparing it against the value stored after the last sync is a ~1 ms way to decide
     * "nothing changed, do not scan".
     */
    fun generation(): Long = runCatching {
        val volume = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.VOLUME_EXTERNAL
        } else {
            "external"
        }
        MediaStore.getGeneration(context, volume)
    }.getOrDefault(0L)

    fun scan(): List<ScannedPdf> {
        val projection = buildList {
            add(MediaStore.Files.FileColumns._ID)
            add(MediaStore.Files.FileColumns.DISPLAY_NAME)
            add(MediaStore.Files.FileColumns.SIZE)
            add(MediaStore.Files.FileColumns.DATE_MODIFIED)
            add(MediaStore.Files.FileColumns.DATE_ADDED)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Files.FileColumns.RELATIVE_PATH)
            } else {
                @Suppress("DEPRECATION")
                add(MediaStore.Files.FileColumns.DATA)
            }
        }.toTypedArray()

        val selection =
            "${MediaStore.Files.FileColumns.SIZE} > 0 AND LOWER(${MediaStore.Files.FileColumns.DISPLAY_NAME}) LIKE ?"
        val args = arrayOf("%.pdf")

        val result = ArrayList<ScannedPdf>()
        runCatching {
            context.contentResolver.query(collection, projection, selection, args, null)?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DISPLAY_NAME)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.SIZE)
                val modifiedCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATE_MODIFIED)
                val addedCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATE_ADDED)
                val locationCol = cursor.getColumnIndexOrThrow(
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        MediaStore.Files.FileColumns.RELATIVE_PATH
                    } else {
                        @Suppress("DEPRECATION")
                        MediaStore.Files.FileColumns.DATA
                    },
                )

                while (cursor.moveToNext()) {
                    val name = cursor.getString(nameCol) ?: continue
                    if (!name.endsWith(".pdf", ignoreCase = true)) continue
                    val id = cursor.getLong(idCol)
                    val location = cursor.getString(locationCol)
                    val path = absolutePathOf(location, name)
                    // MediaStore stores DATE_MODIFIED in seconds, the rest of the app uses millis.
                    val modified = cursor.getLong(modifiedCol) * 1000L
                    val added = cursor.getLong(addedCol) * 1000L
                    result += ScannedPdf(
                        uri = ContentUris.withAppendedId(collection, id).toString(),
                        path = path,
                        displayName = name,
                        folderHint = folderHintOf(location, path),
                        sizeBytes = cursor.getLong(sizeCol),
                        dateModified = modified,
                        dateAdded = added,
                    )
                }
            }
        }
        return result
    }

    private fun absolutePathOf(location: String?, name: String): String? {
        if (location.isNullOrBlank()) return null
        return if (location.startsWith("/")) {
            location // API < 29 gives a full path in DATA
        } else {
            File(Environment.getExternalStorageDirectory(), location + name).absolutePath
        }
    }

    private fun folderHintOf(location: String?, path: String?): String {
        val relative = location?.trim('/')?.substringBeforeLast('/', missingDelimiterValue = "")
        if (!relative.isNullOrBlank()) {
            // "Download/Invoices" -> "Download › Invoices"
            return relative.split('/').filter { it.isNotBlank() }.takeLast(2).joinToString(" › ")
        }
        val parent = path?.let { File(it).parentFile?.name }
        return parent ?: "Internal storage"
    }
}
