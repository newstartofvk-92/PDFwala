package com.example.pdfwala.domain.usecase

import com.example.pdfwala.domain.model.PdfFolder
import com.example.pdfwala.domain.repository.PdfRepository
import kotlinx.coroutines.flow.Flow

class GetSavedFoldersUseCase(private val repository: PdfRepository) {
    operator fun invoke(): Flow<List<PdfFolder>> = repository.getSavedFolders()
}
