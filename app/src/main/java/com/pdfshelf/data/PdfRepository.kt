package com.pdfshelf.data

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import androidx.sqlite.db.SimpleSQLiteQuery
import com.pdfshelf.scan.DocumentAccess
import com.pdfshelf.scan.SafScanner
import com.pdfshelf.util.thumbnailKey
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

sealed interface SyncOutcome {
    /** The user has not granted any folder yet, so there is nothing to index. */
    data object NoAccess : SyncOutcome

    /** Last sync is recent enough; nothing was touched. */
    data object UpToDate : SyncOutcome

    data class Synced(val added: Int, val total: Int) : SyncOutcome
}

data class DeleteResult(val deleted: Int, val failed: Int)

/**
 * Room is the single source of truth. The UI only ever observes Room; indexing is a
 * write-behind job that upserts rows and tombstones whatever disappeared.
 */
class PdfRepository(
    private val context: Context,
    private val dao: PdfDao,
    private val prefs: LibraryPrefs,
    private val scanner: SafScanner,
    private val database: PdfDatabase,
) {

    private val syncMutex = Mutex()

    fun library(sortKey: SortKey, search: String, folder: String? = null): Flow<List<PdfEntity>> {
        val term = search.trim()
        val sql = buildString {
            append("SELECT * FROM pdfs WHERE isDeleted = 0")
            if (term.isNotEmpty()) append(" AND displayName LIKE ? ESCAPE '\\'")
            if (folder != null) append(" AND folderHint = ?")
            append(" ORDER BY ").append(sortKey.orderBy)
        }
        val args = ArrayList<Any?>(2)
        if (term.isNotEmpty()) args += "%${escapeLike(term)}%"
        if (folder != null) args += folder
        return dao.observe(SimpleSQLiteQuery(sql, args.toTypedArray()))
    }

    fun folders(): Flow<List<String>> = dao.observeFolders()

    suspend fun activeCount(): Int = dao.activeCount()

    /**
     * @param force skip the generation check (pull-to-refresh / refresh menu item).
     */
    suspend fun refresh(force: Boolean = false): SyncOutcome = withContext(Dispatchers.IO) {
        if (!DocumentAccess.hasFolders(context)) {
            // Rows indexed through the removed all-files permission point at files this
            // build can no longer read. Retire them instead of showing dead entries.
            retireLegacyRows()
            return@withContext SyncOutcome.NoAccess
        }

        syncMutex.withLock {
            if (!force && dao.activeCount() > 0 &&
                System.currentTimeMillis() - prefs.lastSyncAt() < REINDEX_COOLDOWN_MS
            ) {
                return@withLock SyncOutcome.UpToDate
            }

            val scanned = scanner.scan()
            var added = 0

            database.withTransaction {
                val existing = dao.all().associateBy { it.uri }
                val merged = ArrayList<PdfEntity>(scanned.size)

                for (row in scanned) {
                    val previous = existing[row.uri]
                    if (previous == null) {
                        added++
                        merged += PdfEntity(
                            uri = row.uri,
                            path = row.path,
                            sourceId = SOURCE_TREE,
                            displayName = row.displayName,
                            folderHint = row.folderHint,
                            sizeBytes = row.sizeBytes,
                            dateModified = row.dateModified,
                            dateAdded = row.dateAdded,
                        )
                    } else {
                        // Keep favourite / last opened intact. A cover only matches the exact
                        // bytes it was rendered from, so anything that was edited, replaced or
                        // evicted from the cache goes back to the renderer.
                        val coverValid = previous.thumbPath?.let { path ->
                            File(path).exists() &&
                                File(path).nameWithoutExtension ==
                                thumbnailKey(row.uri, row.sizeBytes, row.dateModified)
                        } ?: true
                        val base = if (coverValid) previous else dropStaleCover(previous)
                        merged += base.copy(
                            path = row.path,
                            displayName = row.displayName,
                            folderHint = row.folderHint,
                            sizeBytes = row.sizeBytes,
                            dateModified = row.dateModified,
                            dateAdded = row.dateAdded,
                            isDeleted = false,
                        )
                    }
                }

                dao.upsertAll(merged)

                val present = scanned.mapTo(HashSet(scanned.size)) { it.uri }
                val vanished = existing.values
                    .asSequence()
                    .filter { it.sourceId == SOURCE_TREE && !it.isDeleted && it.uri !in present }
                    .map { it.uri }
                    .toList()
                // Chunked so we never exceed SQLite's bind-variable limit.
                vanished.chunked(400).forEach { dao.tombstone(it) }
            }

            prefs.markSynced()
            SyncOutcome.Synced(added = added, total = scanned.size)
        }
    }

    suspend fun toggleFavorite(uri: String) = withContext(Dispatchers.IO) {
        dao.toggleFavorite(uri)
    }

    suspend fun setFavorite(uris: Collection<String>, favorite: Boolean) = withContext(Dispatchers.IO) {
        if (uris.isNotEmpty()) dao.setFavorite(uris.toList(), favorite)
    }

    /**
     * Removes documents from the device *and* from the shelf.
     *
     * The document provider owns the row, so it is asked first; if it refuses (a read-only or
     * stale grant) the file itself is unlinked when a local path is known. Either way the row is
     * tombstoned immediately, so the grid does not wait for the observer round-trip.
     */
    suspend fun delete(uris: Collection<String>): DeleteResult = withContext(Dispatchers.IO) {
        if (uris.isEmpty()) return@withContext DeleteResult(deleted = 0, failed = 0)
        val rows = dao.all().filter { it.uri in uris }

        val removed = ArrayList<String>(rows.size)
        var failed = 0

        for (row in rows) {
            var gone = runCatching {
                context.contentResolver.delete(Uri.parse(row.uri), null, null) > 0
            }.getOrDefault(false)

            if (!gone) {
                gone = row.path?.let { path ->
                    runCatching { File(path).delete() }.getOrDefault(false)
                } ?: false
            }

            if (gone) {
                row.thumbPath?.let { runCatching { File(it).delete() } }
                removed += row.uri
            } else {
                failed++
            }
        }

        removed.chunked(400).forEach { dao.tombstone(it) }
        DeleteResult(deleted = removed.size, failed = failed)
    }

    suspend fun markOpened(uri: String) = withContext(Dispatchers.IO) {
        dao.markOpened(uri, System.currentTimeMillis())
    }

    /**
     * The all-files permission is gone, so anything it indexed is unreadable. Tombstoning
     * keeps the library honest: no row that cannot be opened, no crash on tap.
     */
    private suspend fun retireLegacyRows() {
        runCatching { dao.tombstoneSource(SOURCE_LEGACY_MEDIA) }
    }

    /**
     * A document was edited, renamed in place or replaced: its cached cover no longer
     * matches. Dropping the pointer makes the grid render a fresh one.
     */
    private fun dropStaleCover(previous: PdfEntity): PdfEntity {
        previous.thumbPath?.let { runCatching { File(it).delete() } }
        return previous.copy(thumbPath = null, pageCount = null)
    }

    private fun escapeLike(value: String): String = buildString(value.length) {
        for (char in value) {
            when (char) {
                '\\', '%', '_' -> {
                    append('\\')
                    append(char)
                }
                else -> append(char)
            }
        }
    }

    suspend fun registerExternalDocument(
        uri: String,
        displayName: String,
        sizeBytes: Long,
        folderHint: String = "External",
    ): PdfEntity = withContext(Dispatchers.IO) {
        val existing = dao.find(uri)
        if (existing != null) {
            dao.markOpened(uri, System.currentTimeMillis())
            return@withContext existing
        }
        val entity = PdfEntity(
            uri = uri,
            path = null,
            sourceId = SOURCE_DOCUMENT,
            displayName = displayName,
            folderHint = folderHint,
            sizeBytes = sizeBytes,
            dateModified = System.currentTimeMillis(),
            dateAdded = System.currentTimeMillis(),
            lastOpenedAt = System.currentTimeMillis(),
        )
        dao.upsertAll(listOf(entity))
        entity
    }

    companion object {
        /** A row discovered inside a folder the user granted. */
        const val SOURCE_TREE = "tree"

        /** A single document handed over by another app or picked in the file picker. */
        const val SOURCE_DOCUMENT = "saf"

        /** Written by the removed all-files indexer; only referenced when retiring rows. */
        const val SOURCE_LEGACY_MEDIA = "media"

        /** Cheap guard so a resume does not re-walk a large folder tree. */
        private const val REINDEX_COOLDOWN_MS = 20_000L
    }
}
