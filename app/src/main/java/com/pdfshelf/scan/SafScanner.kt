package com.pdfshelf.scan

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Walks every folder the user granted and lists the PDFs inside it.
 *
 * The old indexer read MediaStore with all-files access; this one only ever sees what the
 * user explicitly picked, which is both the Play-compliant behaviour and a smaller promise
 * to make in the privacy policy ("we only read the folders you choose").
 *
 * Runs on [Dispatchers.IO]; callers go through [com.pdfshelf.data.PdfRepository].
 */
class SafScanner(private val context: Context) {

    suspend fun scan(): List<ScannedPdf> = withContext(Dispatchers.IO) {
        val found = ArrayList<ScannedPdf>()
        for (tree in DocumentAccess.folders(context)) {
            val label = treeLabel(tree)
            val root = DocumentsContract.buildChildDocumentsUriUsingTree(
                tree,
                DocumentsContract.getTreeDocumentId(tree),
            )
            collect(tree, root, label, found, depth = 0)
        }
        found.distinctBy { it.uri }
    }

    private fun collect(
        tree: Uri,
        children: Uri,
        label: String,
        out: MutableList<ScannedPdf>,
        depth: Int,
    ) {
        // Deep trees exist (WhatsApp backups); the cap keeps a pathological folder from
        // turning a refresh into a long walk.
        if (depth > MAX_DEPTH) return

        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )

        runCatching {
            context.contentResolver.query(children, projection, null, null, null)?.use { cursor ->
                while (cursor.moveToNext()) {
                    val documentId = cursor.getString(0) ?: continue
                    val name = cursor.getString(1) ?: continue
                    val mime = cursor.getString(2).orEmpty()

                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        collect(
                            tree,
                            DocumentsContract.buildChildDocumentsUriUsingTree(tree, documentId),
                            label,
                            out,
                            depth + 1,
                        )
                        continue
                    }
                    if (mime != PDF_MIME && !name.endsWith(".pdf", ignoreCase = true)) continue

                    val modified = cursor.getLong(4).takeIf { it > 0 } ?: 0L
                    out += ScannedPdf(
                        uri = DocumentsContract.buildDocumentUriUsingTree(tree, documentId).toString(),
                        path = null,
                        displayName = name,
                        folderHint = label,
                        sizeBytes = cursor.getLong(3).coerceAtLeast(0L),
                        dateModified = modified,
                        dateAdded = modified,
                    )
                }
            }
        }
    }

    /** Last path segment of the granted folder, as the user sees it in the picker. */
    private fun treeLabel(tree: Uri): String = runCatching {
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

    private companion object {
        const val PDF_MIME = "application/pdf"
        const val MAX_DEPTH = 8
    }
}
