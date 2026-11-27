package com.example.pdfwala.domain.usecase

import android.net.Uri
import com.example.pdfwala.domain.model.PdfDocument
import com.example.pdfwala.domain.repository.PdfRepository

class ImportSinglePdfUseCase(private val repository: PdfRepository) {
    suspend operator fun invoke(uri: Uri): PdfDocument? = repository.importSinglePdf(uri)
}
