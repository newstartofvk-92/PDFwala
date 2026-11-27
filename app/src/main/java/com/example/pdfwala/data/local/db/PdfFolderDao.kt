package com.example.pdfwala.data.local.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PdfFolderDao {

    @Query("SELECT * FROM pdf_folders ORDER BY dateAdded DESC")
    fun getAllFolders(): Flow<List<PdfFolderEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFolder(folder: PdfFolderEntity)

    @Query("DELETE FROM pdf_folders WHERE uri = :uri")
    suspend fun deleteFolder(uri: String)
}
