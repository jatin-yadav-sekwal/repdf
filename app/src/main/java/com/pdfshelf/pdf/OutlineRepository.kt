package com.pdfshelf.pdf

import android.content.Context
import android.net.Uri
import android.util.LruCache
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Loads a document's outline for the reader's contents panel.
 *
 * The outline lives at the end of the file usually, but object order is up to the producer, so
 * the whole document has to be in memory to parse it. Very large files are skipped rather than
 * risking an OOM: those get no contents button, everything else keeps working.
 */
object OutlineRepository {

    private const val MAX_BYTES = 96L * 1024 * 1024

    private val cache = object : LruCache<String, List<OutlineEntry>>(6) {}

    suspend fun load(context: Context, uri: Uri): List<OutlineEntry> = withContext(Dispatchers.IO) {
        val key = uri.toString()
        cache.get(key)?.let { return@withContext it }

        val entries = runCatching {
            val bytes = context.contentResolver.openInputStream(uri)?.use { stream ->
                val buffer = ByteArrayOutputStream()
                val chunk = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    val read = stream.read(chunk)
                    if (read < 0) break
                    total += read
                    if (total > MAX_BYTES) return@use null
                    buffer.write(chunk, 0, read)
                }
                buffer.toByteArray()
            }
            if (bytes == null) emptyList() else PdfOutlineReader.read(bytes)
        }.getOrDefault(emptyList())

        cache.put(key, entries)
        entries
    }
}
