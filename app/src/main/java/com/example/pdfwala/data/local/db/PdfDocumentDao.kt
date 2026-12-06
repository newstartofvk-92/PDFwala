package com.example.pdfwala.data.local.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface PdfDocumentDao {

    @Query("SELECT * FROM pdf_documents ORDER BY filename ASC")
    fun getAllDocuments(): Flow<List<PdfDocumentEntity>>

    @Query("SELECT * FROM pdf_documents WHERE lastOpenedTimestamp > 0 ORDER BY lastOpenedTimestamp DESC LIMIT :limit")
    fun getRecentDocuments(limit: Int = 10): Flow<List<PdfDocumentEntity>>

    @Query("SELECT * FROM pdf_documents WHERE filename LIKE '%' || :query || '%' ORDER BY filename ASC")
    fun searchDocuments(query: String): Flow<List<PdfDocumentEntity>>

    @Query("SELECT * FROM pdf_documents WHERE uri = :uri LIMIT 1")
    suspend fun getDocumentByUri(uri: String): PdfDocumentEntity?

    @Query("SELECT d.* FROM pdf_documents d INNER JOIN pdf_document_folder_cross_ref ref ON d.uri = ref.documentUri WHERE ref.folderUri = :folderUri")
    suspend fun getDocumentsForFolder(folderUri: String): List<PdfDocumentEntity>

    @Query("SELECT ref.folderUri FROM pdf_document_folder_cross_ref ref WHERE ref.documentUri = :documentUri")
    suspend fun getFolderUrisForDocument(documentUri: String): List<String>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(document: PdfDocumentEntity): Long

    @Query("UPDATE pdf_documents SET filename = :filename, size = :size, lastModified = :lastModified, pageCount = COALESCE(:pageCount, pageCount), isIndividuallyImported = CASE WHEN :isIndividuallyImported = 1 THEN 1 ELSE isIndividuallyImported END WHERE uri = :uri")
    suspend fun updateMetadata(uri: String, filename: String, size: Long, lastModified: Long, pageCount: Int?, isIndividuallyImported: Boolean)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCrossRef(crossRef: PdfDocumentFolderCrossRef)

    @Query("DELETE FROM pdf_document_folder_cross_ref WHERE folderUri = :folderUri")
    suspend fun deleteCrossRefsForFolder(folderUri: String)

    @Query("DELETE FROM pdf_documents WHERE isIndividuallyImported = 0 AND uri NOT IN (SELECT DISTINCT documentUri FROM pdf_document_folder_cross_ref)")
    suspend fun deleteOrphanDocuments()

    @Transaction
    suspend fun upsertPreservingProgress(documents: List<PdfDocumentEntity>, folderUri: String? = null) {
        for (doc in documents) {
            val insertedRowId = insertIgnore(doc)
            if (insertedRowId == -1L) {
                updateMetadata(
                    uri = doc.uri,
                    filename = doc.filename,
                    size = doc.size,
                    lastModified = doc.lastModified,
                    pageCount = doc.pageCount,
                    isIndividuallyImported = doc.isIndividuallyImported
                )
            }
            if (folderUri != null) {
                insertCrossRef(PdfDocumentFolderCrossRef(documentUri = doc.uri, folderUri = folderUri))
            }
        }
    }

    @Transaction
    suspend fun safeRemoveFolder(folderUri: String, folderDao: PdfFolderDao) {
        deleteCrossRefsForFolder(folderUri)
        folderDao.deleteFolder(folderUri)
        deleteOrphanDocuments()
    }

    @Query("UPDATE pdf_documents SET lastOpenedTimestamp = :timestamp, lastReadingPage = :page WHERE uri = :uri")
    suspend fun updateOpenedProgress(uri: String, page: Int, timestamp: Long)

    @Query("UPDATE pdf_documents SET lastOpenedTimestamp = :timestamp WHERE uri = :uri")
    suspend fun updateLastOpenedTimestamp(uri: String, timestamp: Long)

    @Query("UPDATE pdf_documents SET lastReadingPage = :page WHERE uri = :uri")
    suspend fun updateReadingPage(uri: String, page: Int)

    @Query("UPDATE pdf_documents SET pageCount = :pageCount WHERE uri = :uri")
    suspend fun updatePageCount(uri: String, pageCount: Int)

    @Query("DELETE FROM pdf_documents WHERE uri = :uri")
    suspend fun deleteByUri(uri: String)
}
