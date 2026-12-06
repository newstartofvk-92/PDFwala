package com.example.pdfwala.domain.usecase

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.pdf.PdfDocument as AndroidXPdfDocument
import androidx.pdf.PdfPasswordException
import com.example.pdfwala.data.reader.PdfDocumentLoader
import com.example.pdfwala.data.reader.SandboxedPdfDocumentLoader
import com.example.pdfwala.domain.model.PdfDocument
import com.example.pdfwala.domain.repository.PdfRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.FileNotFoundException
import java.io.IOException

sealed interface ReaderOpenResult {
    data class Success(
        val document: PdfDocument,
        val pdfDocument: AndroidXPdfDocument,
        val totalPages: Int,
        val initialPage: Int
    ) : ReaderOpenResult

    data class Error(val message: String) : ReaderOpenResult
    data class PasswordRequired(val isIncorrectPassword: Boolean = false) : ReaderOpenResult
}

open class OpenPdfReaderUseCase(
    private val pdfRepository: PdfRepository,
    private val pdfDocumentLoader: PdfDocumentLoader = SandboxedPdfDocumentLoader()
) {
    open suspend operator fun invoke(
        context: Context,
        documentUri: String,
        password: String? = null
    ): ReaderOpenResult {
        withContext(Dispatchers.IO) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    Uri.parse(documentUri),
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: SecurityException) {
                // Persistable grant may already be held or unavailable for transient URIs.
            }
        }

        val document = pdfRepository.getDocumentMetadata(documentUri)
            ?: return ReaderOpenResult.Error("Document metadata not found or file is inaccessible")

        val loadedPdf = try {
            pdfDocumentLoader.openDocument(context, documentUri, password)
        } catch (e: CancellationException) {
            throw e
        } catch (_: PdfPasswordException) {
            return ReaderOpenResult.PasswordRequired(isIncorrectPassword = !password.isNullOrBlank())
        } catch (_: SecurityException) {
            return ReaderOpenResult.Error(
                "Permission to read this PDF was revoked or denied. Re-select it using the document picker."
            )
        } catch (_: FileNotFoundException) {
            return ReaderOpenResult.Error(
                "This PDF file is no longer available at its saved location."
            )
        } catch (e: IOException) {
            return ReaderOpenResult.Error(
                e.localizedMessage ?: "Unable to read this PDF file."
            )
        } catch (e: Exception) {
            return ReaderOpenResult.Error(
                e.localizedMessage ?: "Failed to open PDF document."
            )
        }

        val pageCount = loadedPdf.pageCount
        if (pageCount <= 0) {
            closeSafely(loadedPdf)
            return ReaderOpenResult.Error("Document contains zero pages")
        }

        return try {
            val now = System.currentTimeMillis()
            pdfRepository.markDocumentOpened(documentUri, now)
            pdfRepository.updatePageCount(documentUri, pageCount)

            val restoredPage = document.lastReadingPage.coerceIn(1, pageCount)
            ReaderOpenResult.Success(
                document = document.copy(lastOpenedTimestamp = now, pageCount = pageCount),
                pdfDocument = loadedPdf,
                totalPages = pageCount,
                initialPage = restoredPage
            )
        } catch (e: CancellationException) {
            closeSafely(loadedPdf)
            throw e
        } catch (e: Exception) {
            closeSafely(loadedPdf)
            ReaderOpenResult.Error(e.localizedMessage ?: "Failed to record document opening")
        }
    }

    private suspend fun closeSafely(pdfDocument: AndroidXPdfDocument) {
        withContext(NonCancellable + Dispatchers.IO) {
            runCatching { pdfDocument.close() }
        }
    }
}
