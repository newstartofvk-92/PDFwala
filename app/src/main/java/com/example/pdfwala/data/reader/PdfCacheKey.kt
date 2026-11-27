package com.example.pdfwala.data.reader

data class PdfCacheKey(
    val documentUri: String,
    val pageIndex: Int,
    val width: Int,
    val height: Int
)
