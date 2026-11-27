package com.example.pdfwala.domain.model

data class PdfDocument(
    val uri: String,
    val filename: String,
    val size: Long,
    val lastModified: Long,
    val dateAdded: Long,
    val lastOpenedTimestamp: Long = 0L,
    val lastReadingPage: Int = 1,
    val pageCount: Int? = null,
    val isIndividuallyImported: Boolean = false
)
