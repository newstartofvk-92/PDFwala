package com.example.pdfwala.domain.usecase

import android.content.Context
import com.example.pdfwala.data.reader.PdfSearchEngine
import com.example.pdfwala.domain.model.PdfSearchResult

open class SearchPdfTextUseCase(
    private val searchEngine: PdfSearchEngine
) {
    open suspend operator fun invoke(
        context: Context,
        documentUri: String,
        query: String,
        password: String? = null
    ): PdfSearchResult {
        val trimmedQuery = query.trim()
        if (trimmedQuery.isBlank()) {
            return PdfSearchResult(
                query = "",
                totalMatches = 0,
                matches = emptyList(),
                currentMatchIndex = 0
            )
        }

        return searchEngine.searchDocument(
            context = context,
            documentUri = documentUri,
            query = trimmedQuery,
            password = password
        )
    }
}
