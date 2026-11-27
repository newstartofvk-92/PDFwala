package com.example.pdfwala.domain.usecase

import com.example.pdfwala.domain.model.PdfDocument
import com.example.pdfwala.domain.repository.PdfRepository

class OpenDocumentUseCase(private val repository: PdfRepository) {
    suspend operator fun invoke(uri: String): PdfDocument? = repository.openDocument(uri)
}
