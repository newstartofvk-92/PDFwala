package com.example.pdfwala.domain.model

data class PdfSearchResult(
    val query: String,
    val totalMatches: Int,
    val matches: List<PdfSearchMatch>,
    val currentMatchIndex: Int = 0
)
