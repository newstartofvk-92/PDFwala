package com.example.pdfwala.domain.usecase

import android.content.Context
import com.example.pdfwala.data.reader.PdfTextSelectionEngine
import com.example.pdfwala.domain.model.PdfPageSelection

open class HitTestWordUseCase(
    private val selectionEngine: PdfTextSelectionEngine
) {
    open suspend operator fun invoke(
        context: Context,
        documentUri: String,
        pageIndex: Int,
        xRatio: Float,
        yRatio: Float,
        password: String? = null
    ): PdfPageSelection? {
        if (xRatio !in 0.0f..1.0f || yRatio !in 0.0f..1.0f || pageIndex < 0) {
            return null
        }

        return selectionEngine.hitTestWord(
            context = context,
            documentUri = documentUri,
            pageIndex = pageIndex,
            xRatio = xRatio,
            yRatio = yRatio,
            password = password
        )
    }
}
