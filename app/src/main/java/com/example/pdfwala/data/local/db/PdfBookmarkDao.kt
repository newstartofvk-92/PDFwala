package com.example.pdfwala.data.local.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PdfBookmarkDao {

    @Query("SELECT * FROM pdf_bookmarks WHERE documentUri = :documentUri ORDER BY pageNumber ASC")
    fun getBookmarksForDocument(documentUri: String): Flow<List<PdfBookmarkEntity>>

    @Query("SELECT EXISTS(SELECT 1 FROM pdf_bookmarks WHERE documentUri = :documentUri AND pageNumber = :pageNumber)")
    fun isPageBookmarked(documentUri: String, pageNumber: Int): Flow<Boolean>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertBookmark(bookmark: PdfBookmarkEntity): Long

    @Query("DELETE FROM pdf_bookmarks WHERE documentUri = :documentUri AND pageNumber = :pageNumber")
    suspend fun deleteBookmarkByPage(documentUri: String, pageNumber: Int)

    @Query("DELETE FROM pdf_bookmarks WHERE id = :bookmarkId")
    suspend fun deleteBookmarkById(bookmarkId: Long)
}
