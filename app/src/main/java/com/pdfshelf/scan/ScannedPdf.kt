package com.pdfshelf.scan

/** A PDF as it exists on disk, before it is merged into Room. */
data class ScannedPdf(
    val uri: String,
    val path: String?,
    val displayName: String,
    val folderHint: String,
    val sizeBytes: Long,
    val dateModified: Long,
    val dateAdded: Long,
)
