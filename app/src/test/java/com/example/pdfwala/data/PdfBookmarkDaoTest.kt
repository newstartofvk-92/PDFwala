package com.example.pdfwala.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.pdfwala.data.local.db.PdfBookmarkDao
import com.example.pdfwala.data.local.db.PdfBookmarkEntity
import com.example.pdfwala.data.local.db.PdfDatabase
import com.example.pdfwala.data.local.db.PdfDocumentDao
import com.example.pdfwala.data.local.db.PdfDocumentEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PdfBookmarkDaoTest {

    private lateinit var database: PdfDatabase
    private lateinit var documentDao: PdfDocumentDao
    private lateinit var bookmarkDao: PdfBookmarkDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, PdfDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        documentDao = database.pdfDocumentDao()
        bookmarkDao = database.pdfBookmarkDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun insertBookmark_and_retrieveForDocument() = runBlocking {
        val doc = PdfDocumentEntity("content://pdf/doc1", "Doc.pdf", 1024L, 100L, 100L)
        documentDao.insertIgnore(doc)

        val bookmark = PdfBookmarkEntity(documentUri = doc.uri, pageNumber = 5, title = "Chapter 1")
        val insertedId = bookmarkDao.insertBookmark(bookmark)
        assertTrue(insertedId > 0)

        val bookmarks = bookmarkDao.getBookmarksForDocument(doc.uri).first()
        assertEquals(1, bookmarks.size)
        assertEquals(5, bookmarks[0].pageNumber)
        assertEquals("Chapter 1", bookmarks[0].title)

        val isBookmarked = bookmarkDao.isPageBookmarked(doc.uri, 5).first()
        assertTrue(isBookmarked)
    }

    @Test
    fun insertDuplicateBookmark_ignoresSecondInsert() = runBlocking {
        val doc = PdfDocumentEntity("content://pdf/doc1", "Doc.pdf", 1024L, 100L, 100L)
        documentDao.insertIgnore(doc)

        val b1 = PdfBookmarkEntity(documentUri = doc.uri, pageNumber = 5, title = "Initial Title", dateAdded = 1000L)
        val id1 = bookmarkDao.insertBookmark(b1)
        assertTrue(id1 > 0)

        val b2 = PdfBookmarkEntity(documentUri = doc.uri, pageNumber = 5, title = "Duplicate Title", dateAdded = 2000L)
        val id2 = bookmarkDao.insertBookmark(b2)
        assertEquals(-1L, id2) // IGNORE conflict strategy returns -1

        val bookmarks = bookmarkDao.getBookmarksForDocument(doc.uri).first()
        assertEquals(1, bookmarks.size)
        assertEquals("Initial Title", bookmarks[0].title)
        assertEquals(1000L, bookmarks[0].dateAdded)
    }

    @Test
    fun differentDocuments_canBookmarkSamePageNumber() = runBlocking {
        val doc1 = PdfDocumentEntity("content://pdf/doc1", "Doc1.pdf", 1024L, 100L, 100L)
        val doc2 = PdfDocumentEntity("content://pdf/doc2", "Doc2.pdf", 2048L, 200L, 200L)
        documentDao.insertIgnore(doc1)
        documentDao.insertIgnore(doc2)

        val b1 = PdfBookmarkEntity(documentUri = doc1.uri, pageNumber = 10)
        val b2 = PdfBookmarkEntity(documentUri = doc2.uri, pageNumber = 10)

        val id1 = bookmarkDao.insertBookmark(b1)
        val id2 = bookmarkDao.insertBookmark(b2)

        assertTrue(id1 > 0)
        assertTrue(id2 > 0)

        val list1 = bookmarkDao.getBookmarksForDocument(doc1.uri).first()
        val list2 = bookmarkDao.getBookmarksForDocument(doc2.uri).first()
        assertEquals(1, list1.size)
        assertEquals(1, list2.size)
    }

    @Test
    fun deleteBookmarkByPage_removesBookmark() = runBlocking {
        val doc = PdfDocumentEntity("content://pdf/doc1", "Doc.pdf", 1024L, 100L, 100L)
        documentDao.insertIgnore(doc)

        bookmarkDao.insertBookmark(PdfBookmarkEntity(documentUri = doc.uri, pageNumber = 3))
        assertTrue(bookmarkDao.isPageBookmarked(doc.uri, 3).first())

        bookmarkDao.deleteBookmarkByPage(doc.uri, 3)
        assertFalse(bookmarkDao.isPageBookmarked(doc.uri, 3).first())
    }

    @Test
    fun deleteBookmarkById_removesBookmark() = runBlocking {
        val doc = PdfDocumentEntity("content://pdf/doc1", "Doc.pdf", 1024L, 100L, 100L)
        documentDao.insertIgnore(doc)

        val insertedId = bookmarkDao.insertBookmark(PdfBookmarkEntity(documentUri = doc.uri, pageNumber = 7))
        assertTrue(insertedId > 0)

        bookmarkDao.deleteBookmarkById(insertedId)
        val bookmarks = bookmarkDao.getBookmarksForDocument(doc.uri).first()
        assertTrue(bookmarks.isEmpty())
    }

    @Test
    fun deleteDocument_cascadeDeletesBookmarks() = runBlocking {
        val doc = PdfDocumentEntity("content://pdf/doc1", "Doc.pdf", 1024L, 100L, 100L)
        documentDao.insertIgnore(doc)

        bookmarkDao.insertBookmark(PdfBookmarkEntity(documentUri = doc.uri, pageNumber = 1))
        bookmarkDao.insertBookmark(PdfBookmarkEntity(documentUri = doc.uri, pageNumber = 2))

        val initial = bookmarkDao.getBookmarksForDocument(doc.uri).first()
        assertEquals(2, initial.size)

        documentDao.deleteByUri(doc.uri)

        val afterDelete = bookmarkDao.getBookmarksForDocument(doc.uri).first()
        assertTrue(afterDelete.isEmpty())
    }
}
