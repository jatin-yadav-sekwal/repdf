package com.pdfshelf.thumbs

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import com.pdfshelf.data.PdfDao
import com.pdfshelf.data.PdfEntity
import java.io.File
import java.io.FileOutputStream
import com.pdfshelf.util.thumbnailKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Renders page 1 of a PDF into a small JPEG cache.
 *
 * Keyed on uri + size + mtime, so an edited file regenerates and everything else stays.
 * At most two renders run at a time: PdfRenderer is CPU bound and allocating bitmaps in
 * parallel is the fastest way to an OOM on a low-end phone.
 */
class ThumbnailStore(private val context: Context, private val dao: PdfDao) {

    private val appContext = context.applicationContext
    private val directory = File(appContext.cacheDir, "thumbs").apply { mkdirs() }
    private val gate = Semaphore(permits = 2)

    suspend fun ensure(item: PdfEntity): String? = withContext(Dispatchers.IO) {
        val target = File(directory, cacheKey(item) + ".jpg")

        // Content changed since the last render? Throw the old cover away rather than
        // showing page one of the previous version of the file.
        item.thumbPath
            ?.takeIf { it != target.absolutePath }
            ?.let { runCatching { File(it).delete() } }

        gate.withPermit {
            if (target.length() > 0L) {
                if (item.thumbPath != target.absolutePath) {
                    dao.setThumbnail(item.uri, target.absolutePath, item.pageCount ?: 0)
                }
                return@withPermit target.absolutePath
            }

            val pageCount = runCatching { render(item, target) }.getOrNull()
            if (pageCount == null) {
                target.delete() // never leave a half-written cover behind
                return@withPermit null
            }
            dao.setThumbnail(item.uri, target.absolutePath, pageCount)
            pruneIfNeeded()
            target.absolutePath
        }
    }

    /** Renders the remaining covers in the background; safe to call repeatedly. */
    suspend fun backfill(limit: Int = 40) {
        dao.missingThumbnails(limit).forEach { ensure(it) }
    }

    private fun render(item: PdfEntity, target: File): Int? {
        val descriptor = appContext.contentResolver
            .openFileDescriptor(Uri.parse(item.uri), "r")
            ?: return null

        return descriptor.use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                val pageCount = renderer.pageCount
                if (pageCount <= 0) return@use null
                renderer.openPage(0).use { page ->
                    val width = TARGET_WIDTH_PX
                    val height = (width * page.height.toFloat() / page.width)
                        .roundToInt()
                        .coerceAtLeast(1)
                    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    // PDF pages are transparent; without a white base, dark theme bleeds through.
                    bitmap.eraseColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    FileOutputStream(target).use { out ->
                        bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)
                    }
                    bitmap.recycle()
                }
                pageCount
            }
        }
    }

    private fun cacheKey(item: PdfEntity): String =
        thumbnailKey(item.uri, item.sizeBytes, item.dateModified)

    private fun pruneIfNeeded() {
        val files = directory.listFiles() ?: return
        if (files.size <= MAX_CACHED_THUMBS) return
        files.sortedBy { it.lastModified() }
            .take(files.size - MAX_CACHED_THUMBS)
            .forEach { it.delete() }
    }

    private companion object {
        const val TARGET_WIDTH_PX = 480
        const val MAX_CACHED_THUMBS = 600
    }
}
