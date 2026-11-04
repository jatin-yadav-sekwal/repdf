package com.pdfshelf.data

import androidx.room.Dao
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.Upsert
import androidx.sqlite.db.SupportSQLiteQuery
import kotlinx.coroutines.flow.Flow

@Dao
interface PdfDao {

    /** The library list: filtering and ordering are pushed into SQLite. */
    @RawQuery(observedEntities = [PdfEntity::class])
    fun observe(query: SupportSQLiteQuery): Flow<List<PdfEntity>>

    @Query("SELECT * FROM pdfs")
    suspend fun all(): List<PdfEntity>

    @Query("SELECT * FROM pdfs WHERE uri = :uri")
    suspend fun find(uri: String): PdfEntity?

    @Query("SELECT COUNT(*) FROM pdfs WHERE isDeleted = 0")
    suspend fun activeCount(): Int

    @Upsert
    suspend fun upsertAll(items: List<PdfEntity>)

    @Query("UPDATE pdfs SET isDeleted = 1 WHERE uri IN (:uris)")
    suspend fun tombstone(uris: List<String>)

    @Query("UPDATE pdfs SET isDeleted = 1 WHERE sourceId = :source")
    suspend fun tombstoneSource(source: String)

    @Query("UPDATE pdfs SET thumbPath = :thumbPath, pageCount = :pageCount WHERE uri = :uri")
    suspend fun setThumbnail(uri: String, thumbPath: String, pageCount: Int)

    @Query(
        "SELECT * FROM pdfs WHERE thumbPath IS NULL AND isDeleted = 0 " +
            "ORDER BY dateModified DESC LIMIT :limit"
    )
    suspend fun missingThumbnails(limit: Int): List<PdfEntity>

    @Query("SELECT DISTINCT folderHint FROM pdfs WHERE isDeleted = 0 ORDER BY folderHint")
    fun observeFolders(): Flow<List<String>>

    @Query("UPDATE pdfs SET isFavorite = :favorite WHERE uri IN (:uris)")
    suspend fun setFavorite(uris: List<String>, favorite: Boolean)

    @Query("UPDATE pdfs SET isFavorite = NOT isFavorite WHERE uri = :uri")
    suspend fun toggleFavorite(uri: String)

    @Query("UPDATE pdfs SET lastOpenedAt = :at WHERE uri = :uri")
    suspend fun markOpened(uri: String, at: Long)
}
