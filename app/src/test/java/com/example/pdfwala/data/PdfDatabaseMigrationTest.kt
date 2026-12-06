package com.example.pdfwala.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.pdfwala.data.local.db.MIGRATION_2_3
import com.example.pdfwala.data.local.db.PdfBookmarkEntity
import com.example.pdfwala.data.local.db.PdfDatabase
import com.example.pdfwala.data.local.db.PdfDocumentEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PdfDatabaseMigrationTest {

    @Test
    fun migrate2To3_preservesDocumentsFoldersCrossRefsAndReadingProgress() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "migration_2_to_3_test.db"
        context.deleteDatabase(dbName)
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()

        // Create an actual v2 SQLite database matching schemas/.../2.json
        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { sqliteDb ->
            sqliteDb.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `pdf_documents` (
                    `uri` TEXT NOT NULL,
                    `filename` TEXT NOT NULL,
                    `size` INTEGER NOT NULL,
                    `lastModified` INTEGER NOT NULL,
                    `dateAdded` INTEGER NOT NULL,
                    `lastOpenedTimestamp` INTEGER NOT NULL,
                    `lastReadingPage` INTEGER NOT NULL,
                    `pageCount` INTEGER,
                    `isIndividuallyImported` INTEGER NOT NULL,
                    PRIMARY KEY(`uri`)
                )
                """.trimIndent()
            )
            sqliteDb.execSQL("CREATE INDEX IF NOT EXISTS `index_pdf_documents_filename` ON `pdf_documents` (`filename`)")
            sqliteDb.execSQL("CREATE INDEX IF NOT EXISTS `index_pdf_documents_lastOpenedTimestamp` ON `pdf_documents` (`lastOpenedTimestamp`)")

            sqliteDb.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `pdf_folders` (
                    `uri` TEXT NOT NULL,
                    `folderName` TEXT NOT NULL,
                    `dateAdded` INTEGER NOT NULL,
                    `lastScannedTimestamp` INTEGER NOT NULL,
                    PRIMARY KEY(`uri`)
                )
                """.trimIndent()
            )

            sqliteDb.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `pdf_document_folder_cross_ref` (
                    `documentUri` TEXT NOT NULL,
                    `folderUri` TEXT NOT NULL,
                    PRIMARY KEY(`documentUri`, `folderUri`),
                    FOREIGN KEY(`documentUri`) REFERENCES `pdf_documents`(`uri`) ON UPDATE NO ACTION ON DELETE CASCADE,
                    FOREIGN KEY(`folderUri`) REFERENCES `pdf_folders`(`uri`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent()
            )
            sqliteDb.execSQL("CREATE INDEX IF NOT EXISTS `index_pdf_document_folder_cross_ref_documentUri` ON `pdf_document_folder_cross_ref` (`documentUri`)")
            sqliteDb.execSQL("CREATE INDEX IF NOT EXISTS `index_pdf_document_folder_cross_ref_folderUri` ON `pdf_document_folder_cross_ref` (`folderUri`)")

            sqliteDb.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)")
            sqliteDb.execSQL("INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '561a475684c1e860e327994e03ffe5b4')")
            sqliteDb.execSQL("PRAGMA user_version = 2")

            sqliteDb.execSQL(
                """
                INSERT INTO `pdf_folders` (`uri`, `folderName`, `dateAdded`, `lastScannedTimestamp`)
                VALUES ('content://tree/docs', 'Docs', 1000, 2000)
                """.trimIndent()
            )
            sqliteDb.execSQL(
                """
                INSERT INTO `pdf_documents`
                (`uri`, `filename`, `size`, `lastModified`, `dateAdded`, `lastOpenedTimestamp`, `lastReadingPage`, `pageCount`, `isIndividuallyImported`)
                VALUES ('content://pdf/migrated', 'Magazine.pdf', 4096, 1500, 1200, 9999, 45, 120, 1)
                """.trimIndent()
            )
            sqliteDb.execSQL(
                """
                INSERT INTO `pdf_document_folder_cross_ref` (`documentUri`, `folderUri`)
                VALUES ('content://pdf/migrated', 'content://tree/docs')
                """.trimIndent()
            )
        }

        val db = Room.databaseBuilder(context, PdfDatabase::class.java, dbName)
            .addMigrations(MIGRATION_2_3)
            .allowMainThreadQueries()
            .build()

        try {
            val documentDao = db.pdfDocumentDao()
            val folderDao = db.pdfFolderDao()
            val bookmarkDao = db.pdfBookmarkDao()

            val retrievedDoc = documentDao.getDocumentByUri("content://pdf/migrated")
            assertNotNull(retrievedDoc)
            assertEquals("Magazine.pdf", retrievedDoc?.filename)
            assertEquals(4096L, retrievedDoc?.size)
            assertEquals(1200L, retrievedDoc?.dateAdded)
            assertEquals(9999L, retrievedDoc?.lastOpenedTimestamp)
            assertEquals(45, retrievedDoc?.lastReadingPage)
            assertEquals(120, retrievedDoc?.pageCount)
            assertTrue(retrievedDoc?.isIndividuallyImported == true)

            val folders = folderDao.getAllFolders().first()
            assertEquals(1, folders.size)
            assertEquals("Docs", folders[0].folderName)

            val folderDocs = documentDao.getDocumentsForFolder("content://tree/docs")
            assertEquals(1, folderDocs.size)
            assertEquals("content://pdf/migrated", folderDocs[0].uri)

            val bookmark = PdfBookmarkEntity(documentUri = "content://pdf/migrated", pageNumber = 45)
            val insertedId = bookmarkDao.insertBookmark(bookmark)
            assertTrue(insertedId > 0)

            val bookmarks = bookmarkDao.getBookmarksForDocument("content://pdf/migrated").first()
            assertEquals(1, bookmarks.size)
            assertEquals(45, bookmarks[0].pageNumber)
        } finally {
            db.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun rescanningDocument_preservesExistingPageCountAndProgress() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, PdfDatabase::class.java)
            .addMigrations(MIGRATION_2_3)
            .allowMainThreadQueries()
            .build()

        try {
            val documentDao = db.pdfDocumentDao()
            val original = PdfDocumentEntity(
                uri = "content://pdf/book",
                filename = "Book.pdf",
                size = 2048L,
                lastModified = 100L,
                dateAdded = 100L,
                lastOpenedTimestamp = 5000L,
                lastReadingPage = 32,
                pageCount = 321,
                isIndividuallyImported = true
            )
            documentDao.upsertPreservingProgress(listOf(original))

            val rescannedWithNullPageCount = PdfDocumentEntity(
                uri = "content://pdf/book",
                filename = "Book.pdf",
                size = 2048L,
                lastModified = 200L,
                dateAdded = 300L,
                lastOpenedTimestamp = 0L,
                lastReadingPage = 1,
                pageCount = null,
                isIndividuallyImported = false
            )
            documentDao.upsertPreservingProgress(listOf(rescannedWithNullPageCount))

            val retrieved = documentDao.getDocumentByUri("content://pdf/book")
            assertNotNull(retrieved)
            assertEquals(321, retrieved?.pageCount)
            assertEquals(32, retrieved?.lastReadingPage)
            assertEquals(5000L, retrieved?.lastOpenedTimestamp)
            assertEquals(100L, retrieved?.dateAdded)
            assertTrue(retrieved?.isIndividuallyImported == true)
        } finally {
            db.close()
        }
    }
}
