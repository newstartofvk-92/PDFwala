package com.example.pdfwala.data.local.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        PdfDocumentEntity::class,
        PdfFolderEntity::class,
        PdfDocumentFolderCrossRef::class
    ],
    version = 2,
    exportSchema = true
)
abstract class PdfDatabase : RoomDatabase() {

    abstract fun pdfDocumentDao(): PdfDocumentDao
    abstract fun pdfFolderDao(): PdfFolderDao

    companion object {
        @Volatile
        private var INSTANCE: PdfDatabase? = null

        fun getDatabase(context: Context): PdfDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    PdfDatabase::class.java,
                    "pdfwala_database"
                )
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
