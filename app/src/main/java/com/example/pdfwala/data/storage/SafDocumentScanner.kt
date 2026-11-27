package com.example.pdfwala.data.storage

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import com.example.pdfwala.domain.model.PdfDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

class SafDocumentScanner(private val context: Context) {

    fun takePersistablePermission(uri: Uri) {
        try {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(uri, flags)
        } catch (_: SecurityException) {
            // Permission grant failed or already taken
        }
    }

    fun isUriAccessible(uri: Uri): Boolean {
        return try {
            context.contentResolver.query(
                uri,
                arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID),
                null, null, null
            )?.use { it.moveToFirst() } == true
        } catch (_: Exception) {
            false
        }
    }

    fun querySinglePdfMetadata(uri: Uri): PdfDocument? {
        val contentResolver = context.contentResolver
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )
        return try {
            contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val sizeIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                    val modifiedIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                    val mimeIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)

                    val filename = if (nameIndex >= 0) cursor.getString(nameIndex) ?: "document.pdf" else "document.pdf"
                    val size = if (sizeIndex >= 0) cursor.getLong(sizeIndex) else 0L
                    val lastModified = if (modifiedIndex >= 0) cursor.getLong(modifiedIndex) else System.currentTimeMillis()
                    val mimeType = if (mimeIndex >= 0) cursor.getString(mimeIndex) else null

                    val isPdf = mimeType == "application/pdf" || filename.endsWith(".pdf", ignoreCase = true)
                    if (isPdf) {
                        PdfDocument(
                            uri = uri.toString(),
                            filename = filename,
                            size = size,
                            lastModified = lastModified,
                            dateAdded = System.currentTimeMillis(),
                            lastOpenedTimestamp = 0L,
                            lastReadingPage = 1,
                            isIndividuallyImported = true
                        )
                    } else null
                } else null
            }
        } catch (_: Exception) {
            null
        }
    }

    fun getDisplayName(uri: Uri): String {
        return try {
            context.contentResolver.query(
                uri,
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null, null, null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    cursor.getString(0) ?: uri.lastPathSegment ?: "Folder"
                } else {
                    uri.lastPathSegment ?: "Folder"
                }
            } ?: (uri.lastPathSegment ?: "Folder")
        } catch (_: Exception) {
            uri.lastPathSegment ?: "Folder"
        }
    }

    fun scanFolderTree(treeUri: Uri): Flow<List<PdfDocument>> = flow {
        val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val batch = mutableListOf<PdfDocument>()
        val pendingFolderIds = ArrayDeque<String>()
        pendingFolderIds.add(rootDocId)

        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )

        while (pendingFolderIds.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val currentFolderId = pendingFolderIds.removeFirst()
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, currentFolderId)

            try {
                context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                    val idIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val sizeIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                    val modifiedIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                    val mimeIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)

                    while (cursor.moveToNext()) {
                        currentCoroutineContext().ensureActive()
                        val docId = cursor.getString(idIndex)
                        val mimeType = cursor.getString(mimeIndex)
                        val displayName = cursor.getString(nameIndex) ?: "document.pdf"

                        if (mimeType == DocumentsContract.Document.MIME_TYPE_DIR) {
                            pendingFolderIds.add(docId)
                        } else if (mimeType == "application/pdf" || displayName.endsWith(".pdf", ignoreCase = true)) {
                            val documentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                            val size = if (sizeIndex >= 0) cursor.getLong(sizeIndex) else 0L
                            val lastModified = if (modifiedIndex >= 0) cursor.getLong(modifiedIndex) else System.currentTimeMillis()

                            val pdfDocument = PdfDocument(
                                uri = documentUri.toString(),
                                filename = displayName,
                                size = size,
                                lastModified = lastModified,
                                dateAdded = System.currentTimeMillis(),
                                lastOpenedTimestamp = 0L,
                                lastReadingPage = 1,
                                isIndividuallyImported = false
                            )
                            batch.add(pdfDocument)

                            if (batch.size >= 50) {
                                emit(batch.toList())
                                batch.clear()
                            }
                        }
                    }
                }
            } catch (_: Exception) {
                // Ignore inaccessible child folder and continue scanning
            }
        }

        if (batch.isNotEmpty()) {
            emit(batch.toList())
            batch.clear()
        }
    }.flowOn(Dispatchers.IO)
}
