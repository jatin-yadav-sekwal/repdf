package com.pdfshelf

import android.content.Context
import com.pdfshelf.data.LibraryPrefs
import com.pdfshelf.data.PdfDao
import com.pdfshelf.data.PdfDatabase
import com.pdfshelf.data.PdfRepository
import com.pdfshelf.scan.MediaStoreScanner
import com.pdfshelf.thumbs.ThumbnailStore

/**
 * Hand-rolled dependency graph. One process, one database, no Hilt for a five-screen app.
 */
object Graph {

    private var initialized = false

    lateinit var dao: PdfDao
        private set
    lateinit var prefs: LibraryPrefs
        private set
    lateinit var repository: PdfRepository
        private set
    lateinit var thumbnails: ThumbnailStore
        private set

    @Synchronized
    fun init(context: Context) {
        if (initialized) return
        val appContext = context.applicationContext
        val database = PdfDatabase.create(appContext)
        dao = database.pdfDao()
        prefs = LibraryPrefs(appContext)
        thumbnails = ThumbnailStore(appContext, dao)
        repository = PdfRepository(
            context = appContext,
            dao = dao,
            prefs = prefs,
            scanner = MediaStoreScanner(appContext),
            database = database,
        )
        initialized = true
    }
}
