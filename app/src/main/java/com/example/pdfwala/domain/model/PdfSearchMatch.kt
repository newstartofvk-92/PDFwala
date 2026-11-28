package com.example.pdfwala.domain.model

data class PdfSearchMatch(
    val pageIndex: Int,
    val matchIndexInPage: Int,
    val globalMatchIndex: Int,
    val startOffset: Int,
    val endOffset: Int,
    val bounds: List<NormalizedRect> = emptyList()
)
