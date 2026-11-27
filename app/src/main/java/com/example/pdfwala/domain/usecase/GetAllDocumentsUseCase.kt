package com.example.pdfwala.domain.usecase

import com.example.pdfwala.domain.model.PdfDocument
import com.example.pdfwala.domain.repository.PdfRepository
import kotlinx.coroutines.flow.Flow

class GetAllDocumentsUseCase(private val repository: PdfRepository) {
    operator fun invoke(): Flow<List<PdfDocument>> = repository.getAllDocuments()
}
