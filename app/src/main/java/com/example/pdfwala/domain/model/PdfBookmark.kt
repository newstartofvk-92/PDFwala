package com.example.pdfwala.domain.model

data class PdfBookmark(
    val id: Long = 0L,
    val documentUri: String,
    val pageNumber: Int,
    val title: String? = null,
    val dateAdded: Long = System.currentTimeMillis()
)
