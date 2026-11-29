package com.example.pdfwala.domain.usecase

import com.example.pdfwala.domain.model.PdfBookmark
import com.example.pdfwala.domain.repository.BookmarkRepository
import kotlinx.coroutines.flow.Flow

open class GetBookmarksForDocumentUseCase(
    private val bookmarkRepository: BookmarkRepository
) {
    open operator fun invoke(documentUri: String): Flow<List<PdfBookmark>> {
        return bookmarkRepository.getBookmarksForDocument(documentUri)
    }
}
