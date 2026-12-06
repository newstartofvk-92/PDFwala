package com.example.pdfwala.presentation.reader

import androidx.pdf.PdfDocument as AndroidXPdfDocument
import com.example.pdfwala.domain.model.PdfDocument

sealed interface ReaderUiState {
    object Idle : ReaderUiState
    object Loading : ReaderUiState
    data class Ready(
        val sessionId: Long,
        val document: PdfDocument,
        val pdfDocument: AndroidXPdfDocument,
        val totalPages: Int,
        val initialPage: Int,
        val currentPage: Int,
        val firstContentLoaded: Boolean = false,
        val initialRestorationCompleted: Boolean = initialPage <= 1
    ) : ReaderUiState
    data class PasswordRequired(
        val documentUri: String,
        val isIncorrectPassword: Boolean = false
    ) : ReaderUiState
    data class Error(
        val message: String,
        val documentUri: String? = null
    ) : ReaderUiState
}
