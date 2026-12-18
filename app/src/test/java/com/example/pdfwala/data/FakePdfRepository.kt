package com.example.pdfwala.data

import android.net.Uri
import com.example.pdfwala.domain.model.PdfDocument
import com.example.pdfwala.domain.model.PdfFolder
import com.example.pdfwala.domain.repository.PdfRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

class FakePdfRepository : PdfRepository {

    private val documents = MutableStateFlow<List<PdfDocument>>(emptyList())
    private val folders = MutableStateFlow<List<PdfFolder>>(emptyList())

    override fun getAllDocuments(): Flow<List<PdfDocument>> = documents

    override fun getRecentDocuments(limit: Int): Flow<List<PdfDocument>> {
        return documents.map { list ->
            list.filter { it.lastOpenedTimestamp > 0L }
                .sortedByDescending { it.lastOpenedTimestamp }
                .take(limit)
        }
    }

    override fun getSavedFolders(): Flow<List<PdfFolder>> = folders

    override fun searchDocuments(query: String): Flow<List<PdfDocument>> {
        return documents.map { list ->
            list.filter { it.filename.contains(query, ignoreCase = true) }
        }
    }

    override suspend fun importSinglePdf(uri: Uri): PdfDocument? {
        val newDoc = PdfDocument(
            uri = uri.toString(),
            filename = uri.lastPathSegment ?: "Imported.pdf",
            size = 1024L,
            lastModified = System.currentTimeMillis(),
            dateAdded = System.currentTimeMillis(),
            lastOpenedTimestamp = 0L,
            isIndividuallyImported = true
        )
        documents.value = documents.value + newDoc
        return newDoc
    }

    override suspend fun registerDocument(document: PdfDocument): PdfDocument {
        val registered = document.copy(isIndividuallyImported = true)
        documents.value = documents.value.filterNot { it.uri == registered.uri } + registered
        return registered
    }

    override fun scanFolder(treeUri: Uri): Flow<Pair<Int, String>> = flow {
        val newFolder = PdfFolder(
            uri = treeUri.toString(),
            folderName = treeUri.lastPathSegment ?: "ScannedFolder",
            dateAdded = System.currentTimeMillis(),
            lastScannedTimestamp = System.currentTimeMillis()
        )
        folders.value = folders.value + newFolder

        val scannedDoc = PdfDocument(
            uri = "${treeUri}/sample.pdf",
            filename = "Sample.pdf",
            size = 2048L,
            lastModified = System.currentTimeMillis(),
            dateAdded = System.currentTimeMillis(),
            lastOpenedTimestamp = 0L,
            isIndividuallyImported = false
        )
        documents.value = documents.value + scannedDoc
        emit(Pair(1, newFolder.folderName))
    }

    override suspend fun rescanSavedFolder(folderUri: Uri): Int {
        return 1
    }

    override suspend fun getDocumentMetadata(uri: String): PdfDocument? {
        return documents.value.find { it.uri == uri }
    }

    override suspend fun markDocumentOpened(uri: String, timestamp: Long) {
        val list = documents.value.toMutableList()
        val index = list.indexOfFirst { it.uri == uri }
        if (index >= 0) {
            list[index] = list[index].copy(lastOpenedTimestamp = timestamp)
            documents.value = list
        }
    }

    override suspend fun openDocument(uri: String): PdfDocument? {
        val now = System.currentTimeMillis()
        val list = documents.value.toMutableList()
        val index = list.indexOfFirst { it.uri == uri }
        return if (index >= 0) {
            val updated = list[index].copy(lastOpenedTimestamp = now)
            list[index] = updated
            documents.value = list
            updated
        } else null
    }

    override suspend fun updateReadingPage(uri: String, page: Int) {
        val list = documents.value.toMutableList()
        val index = list.indexOfFirst { it.uri == uri }
        if (index >= 0) {
            list[index] = list[index].copy(lastReadingPage = page)
            documents.value = list
        }
    }

    override suspend fun updatePageCount(uri: String, pageCount: Int) {
        val list = documents.value.toMutableList()
        val index = list.indexOfFirst { it.uri == uri }
        if (index >= 0) {
            list[index] = list[index].copy(pageCount = pageCount)
            documents.value = list
        }
    }

    override suspend fun removeFolder(folderUri: String) {
        folders.value = folders.value.filterNot { it.uri == folderUri }
        documents.value = documents.value.filterNot { !it.isIndividuallyImported }
    }
}
