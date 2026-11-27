package com.example.pdfwala.data.local.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "pdf_folders")
data class PdfFolderEntity(
    @PrimaryKey val uri: String,
    val folderName: String,
    val dateAdded: Long,
    val lastScannedTimestamp: Long
)
