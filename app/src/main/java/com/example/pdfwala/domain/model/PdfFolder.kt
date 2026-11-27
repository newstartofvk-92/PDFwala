package com.example.pdfwala.domain.model

data class PdfFolder(
    val uri: String,
    val folderName: String,
    val dateAdded: Long,
    val lastScannedTimestamp: Long
)
