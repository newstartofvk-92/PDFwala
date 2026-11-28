package com.example.pdfwala.domain.model

data class PdfPageSelection(
    val pageIndex: Int,
    val startCharacterIndex: Int,
    val endCharacterIndex: Int,
    val selectedText: String,
    val selectionBounds: List<NormalizedRect> = emptyList()
)
