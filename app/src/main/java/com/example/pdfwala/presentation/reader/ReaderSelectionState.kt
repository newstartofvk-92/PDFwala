package com.example.pdfwala.presentation.reader

import com.example.pdfwala.domain.model.PdfPageSelection

data class ReaderSelectionState(
    val activeSelection: PdfPageSelection? = null,
    val showCopyToolbar: Boolean = false,
    val copyFeedbackMessage: String? = null
)
