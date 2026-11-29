package com.example.pdfwala.data.local.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `pdf_bookmarks` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `documentUri` TEXT NOT NULL,
                `pageNumber` INTEGER NOT NULL,
                `title` TEXT,
                `dateAdded` INTEGER NOT NULL,
                FOREIGN KEY(`documentUri`) REFERENCES `pdf_documents`(`uri`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_pdf_bookmarks_documentUri_pageNumber` ON `pdf_bookmarks` (`documentUri`, `pageNumber`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_pdf_bookmarks_documentUri` ON `pdf_bookmarks` (`documentUri`)"
        )
    }
}

@Database(
    entities = [
        PdfDocumentEntity::class,
        PdfFolderEntity::class,
        PdfDocumentFolderCrossRef::class,
        PdfBookmarkEntity::class
    ],
    version = 3,
    exportSchema = true
)
abstract class PdfDatabase : RoomDatabase() {

    abstract fun pdfDocumentDao(): PdfDocumentDao
    abstract fun pdfFolderDao(): PdfFolderDao
    abstract fun pdfBookmarkDao(): PdfBookmarkDao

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
                .addMigrations(MIGRATION_2_3)
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
