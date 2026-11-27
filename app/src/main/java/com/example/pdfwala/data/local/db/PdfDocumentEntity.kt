package com.example.pdfwala.data.local.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "pdf_documents",
    indices = [
        Index(value = ["filename"]),
        Index(value = ["lastOpenedTimestamp"])
    ]
)
data class PdfDocumentEntity(
    @PrimaryKey val uri: String,
    val filename: String,
    val size: Long,
    val lastModified: Long,
    val dateAdded: Long,
    val lastOpenedTimestamp: Long = 0L,
    val lastReadingPage: Int = 1,
    val pageCount: Int? = null,
    val isIndividuallyImported: Boolean = false
)
