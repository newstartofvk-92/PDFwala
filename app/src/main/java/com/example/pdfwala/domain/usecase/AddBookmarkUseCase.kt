package com.example.pdfwala.domain.usecase

import com.example.pdfwala.domain.model.PdfBookmark
import com.example.pdfwala.domain.repository.BookmarkRepository

open class AddBookmarkUseCase(
    private val bookmarkRepository: BookmarkRepository
) {
    open suspend operator fun invoke(bookmark: PdfBookmark): Long {
        if (bookmark.pageNumber <= 0) {
            throw IllegalArgumentException("Page number must be greater than zero")
        }
        return bookmarkRepository.addBookmark(bookmark)
    }
}
