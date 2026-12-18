package com.example.pdfwala.domain.repository

import android.net.Uri
import com.example.pdfwala.domain.model.PdfDocument
import com.example.pdfwala.domain.model.PdfFolder
import kotlinx.coroutines.flow.Flow

interface PdfRepository {
    fun getAllDocuments(): Flow<List<PdfDocument>>
    fun getRecentDocuments(limit: Int = 10): Flow<List<PdfDocument>>
    fun getSavedFolders(): Flow<List<PdfFolder>>
    fun searchDocuments(query: String): Flow<List<PdfDocument>>
    suspend fun importSinglePdf(uri: Uri): PdfDocument?
    suspend fun registerDocument(document: PdfDocument): PdfDocument
    fun scanFolder(treeUri: Uri): Flow<Pair<Int, String>>
    suspend fun rescanSavedFolder(folderUri: Uri): Int
    suspend fun getDocumentMetadata(uri: String): PdfDocument?
    suspend fun markDocumentOpened(uri: String, timestamp: Long)
    suspend fun openDocument(uri: String): PdfDocument?
    suspend fun updateReadingPage(uri: String, page: Int)
    suspend fun updatePageCount(uri: String, pageCount: Int)
    suspend fun removeFolder(folderUri: String)
}
