package com.example.pdfwala.presentation.home

import com.example.pdfwala.domain.model.PdfDocument
import com.example.pdfwala.domain.model.PdfFolder

data class HomeUiState(
    val allDocuments: List<PdfDocument> = emptyList(),
    val recentDocuments: List<PdfDocument> = emptyList(),
    val savedFolders: List<PdfFolder> = emptyList(),
    val searchQuery: String = "",
    val isScanning: Boolean = false,
    val scannedCount: Int = 0,
    val currentFolderName: String = "",
    val errorMessage: String? = null
)
