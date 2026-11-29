package com.example.pdfwala.data

import com.example.pdfwala.domain.model.PdfBookmark
import com.example.pdfwala.domain.repository.BookmarkRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

class FakeBookmarkRepository : BookmarkRepository {

    private val bookmarks = MutableStateFlow<List<PdfBookmark>>(emptyList())
    private var idCounter = 0L

    override fun getBookmarksForDocument(documentUri: String): Flow<List<PdfBookmark>> {
        return bookmarks.map { list ->
            list.filter { it.documentUri == documentUri }.sortedBy { it.pageNumber }
        }
    }

    override fun isPageBookmarked(documentUri: String, pageNumber: Int): Flow<Boolean> {
        return bookmarks.map { list ->
            list.any { it.documentUri == documentUri && it.pageNumber == pageNumber }
        }
    }

    override suspend fun addBookmark(bookmark: PdfBookmark): Long {
        val existing = bookmarks.value.find { it.documentUri == bookmark.documentUri && it.pageNumber == bookmark.pageNumber }
        if (existing != null) {
            return -1L
        }
        val id = ++idCounter
        val newBookmark = bookmark.copy(id = id)
        bookmarks.value = bookmarks.value + newBookmark
        return id
    }

    override suspend fun removeBookmark(documentUri: String, pageNumber: Int) {
        bookmarks.value = bookmarks.value.filterNot { it.documentUri == documentUri && it.pageNumber == pageNumber }
    }
}
