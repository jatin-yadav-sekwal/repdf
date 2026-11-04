package com.pdfshelf.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * One row per PDF on the device. [uri] is the identity because both MediaStore rows and
 * file-based rows are stable by URI, and it lets [androidx.room.Upsert] preserve the
 * favourite / thumbnail / page-count columns when a re-scan touches the row.
 */
@Entity(tableName = "pdfs")
data class PdfEntity(
    @PrimaryKey val uri: String,
    val path: String?,
    val sourceId: String,
    val displayName: String,
    val folderHint: String,
    val sizeBytes: Long,
    val dateModified: Long,
    val dateAdded: Long,
    val pageCount: Int? = null,
    val thumbPath: String? = null,
    val isFavorite: Boolean = false,
    val isDeleted: Boolean = false,
    val lastOpenedAt: Long? = null,
)
