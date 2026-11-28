package com.example.pdfwala.domain.usecase

import android.content.Context
import com.example.pdfwala.data.reader.PdfTextSelectionEngine
import com.example.pdfwala.domain.model.PdfPageSelection

open class SelectTextRangeUseCase(
    private val selectionEngine: PdfTextSelectionEngine
) {
    open suspend operator fun invoke(
        context: Context,
        documentUri: String,
        pageIndex: Int,
        startOffset: Int,
        endOffset: Int,
        password: String? = null
    ): PdfPageSelection? {
        if (pageIndex < 0 || startOffset < 0 || endOffset <= startOffset) {
            return null
        }

        return selectionEngine.selectRange(
            context = context,
            documentUri = documentUri,
            pageIndex = pageIndex,
            startOffset = startOffset,
            endOffset = endOffset,
            password = password
        )
    }
}
