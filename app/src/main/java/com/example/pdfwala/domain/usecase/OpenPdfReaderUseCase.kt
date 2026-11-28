package com.example.pdfwala.domain.usecase

import android.content.Context
import com.example.pdfwala.data.reader.PdfRenderEngine
import com.example.pdfwala.data.reader.RenderResult
import com.example.pdfwala.domain.model.PdfDocument
import com.example.pdfwala.domain.repository.PdfRepository

sealed interface ReaderOpenResult {
    data class Success(
        val document: PdfDocument,
        val totalPages: Int,
        val initialPage: Int
    ) : ReaderOpenResult

    data class Error(val message: String) : ReaderOpenResult
    object PasswordRequired : ReaderOpenResult
    object UnsupportedPasswordProtected : ReaderOpenResult
}

open class OpenPdfReaderUseCase(
    private val pdfRepository: PdfRepository
) {
    open suspend operator fun invoke(
        context: Context,
        renderEngine: PdfRenderEngine,
        documentUri: String,
        password: String? = null
    ): ReaderOpenResult {
        val document = pdfRepository.getDocumentMetadata(documentUri)
            ?: return ReaderOpenResult.Error("Document metadata not found or file is inaccessible")

        val renderResult = renderEngine.openDocument(context, documentUri, password)
        return when (renderResult) {
            is RenderResult.Success -> {
                val pageCount = renderEngine.pageCount
                if (pageCount <= 0) {
                    renderEngine.closeDocument()
                    ReaderOpenResult.Error("Document contains zero pages")
                } else {
                    val now = System.currentTimeMillis()
                    pdfRepository.markDocumentOpened(documentUri, now)

                    val restoredPage = document.lastReadingPage.coerceIn(1, pageCount)
                    ReaderOpenResult.Success(
                        document = document.copy(lastOpenedTimestamp = now),
                        totalPages = pageCount,
                        initialPage = restoredPage
                    )
                }
            }
            is RenderResult.PasswordRequired -> ReaderOpenResult.PasswordRequired
            is RenderResult.UnsupportedPasswordProtected -> ReaderOpenResult.UnsupportedPasswordProtected
            is RenderResult.Error -> ReaderOpenResult.Error(renderResult.throwable.localizedMessage ?: "Failed to open PDF renderer")
        }
    }
}
