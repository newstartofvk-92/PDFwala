package com.example.pdfwala.data

import android.content.Context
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
    fun databaseVersion3_supportsBookmarks_andPreservesDocuments() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, PdfDatabase::class.java)
            .addMigrations(MIGRATION_2_3)
            .allowMainThreadQueries()
            .build()

        val documentDao = db.pdfDocumentDao()
        val bookmarkDao = db.pdfBookmarkDao()

        val doc = PdfDocumentEntity("content://pdf/migrated", "Migrated.pdf", 1024L, 100L, 100L)
        documentDao.insertIgnore(doc)

        val retrievedDoc = documentDao.getDocumentByUri("content://pdf/migrated")
        assertNotNull(retrievedDoc)
        assertEquals("Migrated.pdf", retrievedDoc?.filename)

        val bookmark = PdfBookmarkEntity(documentUri = doc.uri, pageNumber = 1)
        val insertedId = bookmarkDao.insertBookmark(bookmark)
        assertTrue(insertedId > 0)

        val bookmarks = bookmarkDao.getBookmarksForDocument(doc.uri).first()
        assertEquals(1, bookmarks.size)
        assertEquals(1, bookmarks[0].pageNumber)

        db.close()
    }
}
