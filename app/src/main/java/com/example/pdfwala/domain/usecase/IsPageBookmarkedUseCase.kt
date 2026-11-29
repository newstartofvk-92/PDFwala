package com.example.pdfwala.domain.usecase

import com.example.pdfwala.domain.repository.BookmarkRepository
import kotlinx.coroutines.flow.Flow

open class IsPageBookmarkedUseCase(
    private val bookmarkRepository: BookmarkRepository
) {
    open operator fun invoke(documentUri: String, pageNumber: Int): Flow<Boolean> {
        return bookmarkRepository.isPageBookmarked(documentUri, pageNumber)
    }
}
