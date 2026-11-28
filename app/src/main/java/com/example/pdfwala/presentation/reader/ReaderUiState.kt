package com.example.pdfwala.presentation.reader

import com.example.pdfwala.domain.model.PdfDocument

sealed interface ReaderUiState {
    object Idle : ReaderUiState
    object Loading : ReaderUiState
    data class Ready(
        val document: PdfDocument,
        val totalPages: Int,
        val initialPage: Int,
        val currentPage: Int
    ) : ReaderUiState
    data class PasswordRequired(val documentUri: String) : ReaderUiState
    data class Error(val message: String) : ReaderUiState
}
