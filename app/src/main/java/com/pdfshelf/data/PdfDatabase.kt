package com.pdfshelf.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [PdfEntity::class], version = 1, exportSchema = false)
abstract class PdfDatabase : RoomDatabase() {

    abstract fun pdfDao(): PdfDao

    companion object {
        fun create(context: Context): PdfDatabase =
            Room.databaseBuilder(context, PdfDatabase::class.java, "pdfshelf.db")
                .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                .build()
    }
}
