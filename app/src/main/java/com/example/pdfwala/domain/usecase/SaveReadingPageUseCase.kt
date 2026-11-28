package com.example.pdfwala.domain.usecase

import com.example.pdfwala.domain.repository.PdfRepository

open class SaveReadingPageUseCase(
    private val pdfRepository: PdfRepository
) {
    open suspend operator fun invoke(documentUri: String, pageIndex: Int) {
        if (pageIndex >= 1) {
            pdfRepository.updateReadingPage(documentUri, pageIndex)
        }
    }
}
