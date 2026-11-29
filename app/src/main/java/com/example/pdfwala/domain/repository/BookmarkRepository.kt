package com.example.pdfwala.domain.repository

import com.example.pdfwala.domain.model.PdfBookmark
import kotlinx.coroutines.flow.Flow

interface BookmarkRepository {
    fun getBookmarksForDocument(documentUri: String): Flow<List<PdfBookmark>>
    fun isPageBookmarked(documentUri: String, pageNumber: Int): Flow<Boolean>
    suspend fun addBookmark(bookmark: PdfBookmark): Long
    suspend fun removeBookmark(documentUri: String, pageNumber: Int)
}
