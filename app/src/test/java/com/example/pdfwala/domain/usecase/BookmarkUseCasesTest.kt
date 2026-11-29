package com.example.pdfwala.domain.usecase

import com.example.pdfwala.data.FakeBookmarkRepository
import com.example.pdfwala.domain.model.PdfBookmark
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class BookmarkUseCasesTest {

    private lateinit var fakeRepository: FakeBookmarkRepository
    private lateinit var getBookmarksUseCase: GetBookmarksForDocumentUseCase
    private lateinit var isPageBookmarkedUseCase: IsPageBookmarkedUseCase
    private lateinit var addBookmarkUseCase: AddBookmarkUseCase
    private lateinit var removeBookmarkUseCase: RemoveBookmarkUseCase

    @Before
    fun setUp() {
        fakeRepository = FakeBookmarkRepository()
        getBookmarksUseCase = GetBookmarksForDocumentUseCase(fakeRepository)
        isPageBookmarkedUseCase = IsPageBookmarkedUseCase(fakeRepository)
        addBookmarkUseCase = AddBookmarkUseCase(fakeRepository)
        removeBookmarkUseCase = RemoveBookmarkUseCase(fakeRepository)
    }

    @Test
    fun addBookmarkUseCase_validPage_addsBookmarkSuccessfully() = runBlocking {
        val bookmark = PdfBookmark(documentUri = "content://pdf/doc1", pageNumber = 1, title = "Intro")
        val id = addBookmarkUseCase(bookmark)
        assertTrue(id > 0)

        val bookmarks = getBookmarksUseCase("content://pdf/doc1").first()
        assertEquals(1, bookmarks.size)
        assertEquals(1, bookmarks[0].pageNumber)

        val isBookmarked = isPageBookmarkedUseCase("content://pdf/doc1", 1).first()
        assertTrue(isBookmarked)
    }

    @Test(expected = IllegalArgumentException::class)
    fun addBookmarkUseCase_zeroPageNumber_throwsIllegalArgumentException(): Unit = runBlocking {
        val invalidBookmark = PdfBookmark(documentUri = "content://pdf/doc1", pageNumber = 0)
        addBookmarkUseCase(invalidBookmark)
    }

    @Test(expected = IllegalArgumentException::class)
    fun addBookmarkUseCase_negativePageNumber_throwsIllegalArgumentException(): Unit = runBlocking {
        val invalidBookmark = PdfBookmark(documentUri = "content://pdf/doc1", pageNumber = -5)
        addBookmarkUseCase(invalidBookmark)
    }

    @Test(expected = IllegalArgumentException::class)
    fun removeBookmarkUseCase_zeroPageNumber_throwsIllegalArgumentException(): Unit = runBlocking {
        removeBookmarkUseCase("content://pdf/doc1", 0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun removeBookmarkUseCase_negativePageNumber_throwsIllegalArgumentException(): Unit = runBlocking {
        removeBookmarkUseCase("content://pdf/doc1", -1)
    }

    @Test
    fun removeBookmarkUseCase_validPage_removesBookmark() = runBlocking {
        val bookmark = PdfBookmark(documentUri = "content://pdf/doc1", pageNumber = 2)
        addBookmarkUseCase(bookmark)

        assertTrue(isPageBookmarkedUseCase("content://pdf/doc1", 2).first())

        removeBookmarkUseCase("content://pdf/doc1", 2)
        assertFalse(isPageBookmarkedUseCase("content://pdf/doc1", 2).first())
    }
}
