package com.example.pdfwala.data.reader

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.pdf.PdfDocument
import androidx.pdf.SandboxedPdfLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

interface PdfDocumentLoader {
    suspend fun openDocument(
        context: Context,
        documentUri: String,
        password: String? = null
    ): PdfDocument
}

class SandboxedPdfDocumentLoader : PdfDocumentLoader {
    override suspend fun openDocument(
        context: Context,
        documentUri: String,
        password: String?
    ): PdfDocument {
        val uri = Uri.parse(documentUri)
        withContext(Dispatchers.IO) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: SecurityException) {
                // Persistable read permission may already exist or the provider only granted transient access.
            }
        }
        return SandboxedPdfLoader(context.applicationContext, Dispatchers.IO)
            .openDocument(uri, password?.ifBlank { null })
    }
}
