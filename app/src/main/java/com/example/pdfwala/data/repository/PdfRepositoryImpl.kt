package com.example.pdfwala.data.repository

import android.net.Uri
import com.example.pdfwala.data.local.db.PdfDocumentDao
import com.example.pdfwala.data.local.db.PdfDocumentEntity
import com.example.pdfwala.data.local.db.PdfFolderDao
import com.example.pdfwala.data.local.db.PdfFolderEntity
import com.example.pdfwala.data.storage.SafDocumentScanner
import com.example.pdfwala.domain.model.PdfDocument
import com.example.pdfwala.domain.model.PdfFolder
import com.example.pdfwala.domain.repository.PdfRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

class PdfRepositoryImpl(
    private val documentDao: PdfDocumentDao,
    private val folderDao: PdfFolderDao,
    private val safScanner: SafDocumentScanner
) : PdfRepository {

    override fun getAllDocuments(): Flow<List<PdfDocument>> {
        return documentDao.getAllDocuments().map { entities ->
            entities.map { it.toDomainModel() }
        }
    }

    override fun getRecentDocuments(limit: Int): Flow<List<PdfDocument>> {
        return documentDao.getRecentDocuments(limit).map { entities ->
            entities.map { it.toDomainModel() }
        }
    }

    override fun getSavedFolders(): Flow<List<PdfFolder>> {
        return folderDao.getAllFolders().map { entities ->
            entities.map { it.toDomainModel() }
        }
    }

    override fun searchDocuments(query: String): Flow<List<PdfDocument>> {
        return documentDao.searchDocuments(query).map { entities ->
            entities.map { it.toDomainModel() }
        }
    }

    override suspend fun importSinglePdf(uri: Uri): PdfDocument? = withContext(Dispatchers.IO) {
        safScanner.takePersistablePermission(uri)
        val metadata = safScanner.querySinglePdfMetadata(uri) ?: return@withContext null
        val importedDoc = metadata.copy(isIndividuallyImported = true)
        documentDao.upsertPreservingProgress(
            documents = listOf(importedDoc.toEntity()),
            folderUri = null
        )
        importedDoc
    }

    override suspend fun registerDocument(document: PdfDocument): PdfDocument = withContext(Dispatchers.IO) {
        val registeredDoc = document.copy(isIndividuallyImported = true)
        documentDao.upsertPreservingProgress(
            documents = listOf(registeredDoc.toEntity()),
            folderUri = null
        )
        registeredDoc
    }

    override fun scanFolder(treeUri: Uri): Flow<Pair<Int, String>> = flow {
        safScanner.takePersistablePermission(treeUri)
        val folderName = safScanner.getDisplayName(treeUri)
        val now = System.currentTimeMillis()
        val folderEntity = PdfFolderEntity(
            uri = treeUri.toString(),
            folderName = folderName,
            dateAdded = now,
            lastScannedTimestamp = now
        )
        folderDao.insertFolder(folderEntity)

        var totalScanned = 0
        safScanner.scanFolderTree(treeUri).collect { batch ->
            val entities = batch.map { it.toEntity() }
            documentDao.upsertPreservingProgress(
                documents = entities,
                folderUri = treeUri.toString()
            )
            totalScanned += batch.size
            emit(Pair(totalScanned, folderName))
        }
        folderDao.insertFolder(folderEntity.copy(lastScannedTimestamp = System.currentTimeMillis()))
    }.flowOn(Dispatchers.IO)

    override suspend fun rescanSavedFolder(folderUri: Uri): Int = withContext(Dispatchers.IO) {
        safScanner.takePersistablePermission(folderUri)
        val folderName = safScanner.getDisplayName(folderUri)
        var totalScanned = 0
        safScanner.scanFolderTree(folderUri).collect { batch ->
            val entities = batch.map { it.toEntity() }
            documentDao.upsertPreservingProgress(
                documents = entities,
                folderUri = folderUri.toString()
            )
            totalScanned += batch.size
        }
        folderDao.insertFolder(
            PdfFolderEntity(
                uri = folderUri.toString(),
                folderName = folderName,
                dateAdded = System.currentTimeMillis(),
                lastScannedTimestamp = System.currentTimeMillis()
            )
        )
        totalScanned
    }

    override suspend fun getDocumentMetadata(uri: String): PdfDocument? = withContext(Dispatchers.IO) {
        val existing = documentDao.getDocumentByUri(uri)
        if (existing != null) {
            existing.toDomainModel()
        } else {
            val parsedUri = Uri.parse(uri)
            val metadata = safScanner.querySinglePdfMetadata(parsedUri)
            if (metadata != null) {
                documentDao.upsertPreservingProgress(listOf(metadata.toEntity()))
                metadata
            } else null
        }
    }

    override suspend fun markDocumentOpened(uri: String, timestamp: Long) = withContext(Dispatchers.IO) {
        documentDao.updateLastOpenedTimestamp(uri, timestamp)
    }

    override suspend fun openDocument(uri: String): PdfDocument? = withContext(Dispatchers.IO) {
        val doc = getDocumentMetadata(uri)
        if (doc != null) {
            val now = System.currentTimeMillis()
            markDocumentOpened(uri, now)
            doc.copy(lastOpenedTimestamp = now)
        } else null
    }

    override suspend fun updateReadingPage(uri: String, page: Int) = withContext(Dispatchers.IO) {
        documentDao.updateReadingPage(uri, page)
    }

    override suspend fun updatePageCount(uri: String, pageCount: Int) = withContext(Dispatchers.IO) {
        documentDao.updatePageCount(uri, pageCount)
    }

    override suspend fun removeFolder(folderUri: String) = withContext(Dispatchers.IO) {
        documentDao.safeRemoveFolder(folderUri, folderDao)
    }

    private fun PdfDocumentEntity.toDomainModel() = PdfDocument(
        uri = uri,
        filename = filename,
        size = size,
        lastModified = lastModified,
        dateAdded = dateAdded,
        lastOpenedTimestamp = lastOpenedTimestamp,
        lastReadingPage = lastReadingPage,
        pageCount = pageCount,
        isIndividuallyImported = isIndividuallyImported
    )

    private fun PdfDocument.toEntity() = PdfDocumentEntity(
        uri = uri,
        filename = filename,
        size = size,
        lastModified = lastModified,
        dateAdded = dateAdded,
        lastOpenedTimestamp = lastOpenedTimestamp,
        lastReadingPage = lastReadingPage,
        pageCount = pageCount,
        isIndividuallyImported = isIndividuallyImported
    )

    private fun PdfFolderEntity.toDomainModel() = PdfFolder(
        uri = uri,
        folderName = folderName,
        dateAdded = dateAdded,
        lastScannedTimestamp = lastScannedTimestamp
    )
}
