package com.example.pdfwala.domain.usecase

import com.example.pdfwala.domain.model.PdfDocument
import com.example.pdfwala.domain.repository.PdfRepository
import kotlinx.coroutines.flow.Flow

class GetRecentDocumentsUseCase(private val repository: PdfRepository) {
    operator fun invoke(limit: Int = 10): Flow<List<PdfDocument>> = repository.getRecentDocuments(limit)
}
