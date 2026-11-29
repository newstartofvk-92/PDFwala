package com.example.pdfwala.data.repository

import com.example.pdfwala.data.local.db.PdfBookmarkDao
import com.example.pdfwala.data.local.db.PdfBookmarkEntity
import com.example.pdfwala.domain.model.PdfBookmark
import com.example.pdfwala.domain.repository.BookmarkRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class BookmarkRepositoryImpl(
    private val bookmarkDao: PdfBookmarkDao
) : BookmarkRepository {

    override fun getBookmarksForDocument(documentUri: String): Flow<List<PdfBookmark>> {
        return bookmarkDao.getBookmarksForDocument(documentUri).map { entities ->
            entities.map { it.toDomainModel() }
        }
    }

    override fun isPageBookmarked(documentUri: String, pageNumber: Int): Flow<Boolean> {
        return bookmarkDao.isPageBookmarked(documentUri, pageNumber)
    }

    override suspend fun addBookmark(bookmark: PdfBookmark): Long {
        return bookmarkDao.insertBookmark(bookmark.toEntity())
    }

    override suspend fun removeBookmark(documentUri: String, pageNumber: Int) {
        bookmarkDao.deleteBookmarkByPage(documentUri, pageNumber)
    }

    private fun PdfBookmarkEntity.toDomainModel() = PdfBookmark(
        id = id,
        documentUri = documentUri,
        pageNumber = pageNumber,
        title = title,
        dateAdded = dateAdded
    )

    private fun PdfBookmark.toEntity() = PdfBookmarkEntity(
        id = id,
        documentUri = documentUri,
        pageNumber = pageNumber,
        title = title,
        dateAdded = dateAdded
    )
}
