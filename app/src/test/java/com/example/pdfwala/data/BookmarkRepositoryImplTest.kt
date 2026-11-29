package com.example.pdfwala.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.pdfwala.data.local.db.PdfBookmarkDao
import com.example.pdfwala.data.local.db.PdfDatabase
import com.example.pdfwala.data.local.db.PdfDocumentDao
import com.example.pdfwala.data.local.db.PdfDocumentEntity
import com.example.pdfwala.data.repository.BookmarkRepositoryImpl
import com.example.pdfwala.domain.model.PdfBookmark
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
class BookmarkRepositoryImplTest {

    private lateinit var database: PdfDatabase
    private lateinit var documentDao: PdfDocumentDao
    private lateinit var bookmarkDao: PdfBookmarkDao
    private lateinit var repository: BookmarkRepositoryImpl

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, PdfDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        documentDao = database.pdfDocumentDao()
        bookmarkDao = database.pdfBookmarkDao()
        repository = BookmarkRepositoryImpl(bookmarkDao)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun addBookmark_mapsToEntityAndReturnsId() = runBlocking {
        val doc = PdfDocumentEntity("content://pdf/doc1", "Doc.pdf", 1024L, 100L, 100L)
        documentDao.insertIgnore(doc)

        val bookmark = PdfBookmark(documentUri = doc.uri, pageNumber = 3, title = "Section A")
        val id = repository.addBookmark(bookmark)
        assertTrue(id > 0)

        val list = repository.getBookmarksForDocument(doc.uri).first()
        assertEquals(1, list.size)
        assertEquals(3, list[0].pageNumber)
        assertEquals("Section A", list[0].title)

        val isBookmarked = repository.isPageBookmarked(doc.uri, 3).first()
        assertTrue(isBookmarked)
    }

    @Test
    fun duplicateInsert_returnsNegativeOne_andPreservesOriginalIdAndDateAdded() = runBlocking {
        val doc = PdfDocumentEntity("content://pdf/doc1", "Doc.pdf", 1024L, 100L, 100L)
        documentDao.insertIgnore(doc)

        val originalBookmark = PdfBookmark(documentUri = doc.uri, pageNumber = 5, title = "Original Title", dateAdded = 1111L)
        val originalId = repository.addBookmark(originalBookmark)
        assertTrue(originalId > 0)

        val duplicateBookmark = PdfBookmark(documentUri = doc.uri, pageNumber = 5, title = "Duplicate Title", dateAdded = 2222L)
        val duplicateId = repository.addBookmark(duplicateBookmark)
        assertEquals(-1L, duplicateId)

        val bookmarks = repository.getBookmarksForDocument(doc.uri).first()
        assertEquals(1, bookmarks.size)
        assertEquals(originalId, bookmarks[0].id)
        assertEquals("Original Title", bookmarks[0].title)
        assertEquals(1111L, bookmarks[0].dateAdded)
    }

    @Test
    fun removeBookmark_deletesBookmarkByDocumentUriAndPageNumber() = runBlocking {
        val doc = PdfDocumentEntity("content://pdf/doc1", "Doc.pdf", 1024L, 100L, 100L)
        documentDao.insertIgnore(doc)

        repository.addBookmark(PdfBookmark(documentUri = doc.uri, pageNumber = 10))
        assertTrue(repository.isPageBookmarked(doc.uri, 10).first())

        repository.removeBookmark(doc.uri, 10)
        assertFalse(repository.isPageBookmarked(doc.uri, 10).first())
    }
}
