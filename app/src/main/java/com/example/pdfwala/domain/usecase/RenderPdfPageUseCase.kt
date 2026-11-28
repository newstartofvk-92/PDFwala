package com.example.pdfwala.domain.usecase

import com.example.pdfwala.data.reader.PdfRenderEngine
import com.example.pdfwala.data.reader.RenderResult

class RenderPdfPageUseCase {
    suspend operator fun invoke(
        renderEngine: PdfRenderEngine,
        documentUri: String,
        pageIndex: Int,
        targetWidth: Int,
        targetHeight: Int
    ): RenderResult {
        return renderEngine.renderPage(documentUri, pageIndex, targetWidth, targetHeight)
    }
}
