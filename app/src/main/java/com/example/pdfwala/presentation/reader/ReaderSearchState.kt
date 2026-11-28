package com.example.pdfwala.presentation.reader

import com.example.pdfwala.domain.model.PdfSearchResult

data class ReaderSearchState(
    val isSearchActive: Boolean = false,
    val query: String = "",
    val isSearching: Boolean = false,
    val searchResult: PdfSearchResult? = null
)
