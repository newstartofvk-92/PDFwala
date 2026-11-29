package com.example.pdfwala.domain.usecase

import com.example.pdfwala.domain.repository.BookmarkRepository

open class RemoveBookmarkUseCase(
    private val bookmarkRepository: BookmarkRepository
) {
    open suspend operator fun invoke(documentUri: String, pageNumber: Int) {
        if (pageNumber <= 0) {
            throw IllegalArgumentException("Page number must be greater than zero")
        }
        bookmarkRepository.removeBookmark(documentUri, pageNumber)
    }
}
