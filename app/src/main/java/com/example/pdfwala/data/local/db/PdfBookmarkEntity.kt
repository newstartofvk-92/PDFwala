package com.example.pdfwala.data.local.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "pdf_bookmarks",
    foreignKeys = [
        ForeignKey(
            entity = PdfDocumentEntity::class,
            parentColumns = ["uri"],
            childColumns = ["documentUri"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["documentUri", "pageNumber"], unique = true),
        Index(value = ["documentUri"])
    ]
)
data class PdfBookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val documentUri: String,
    val pageNumber: Int,
    val title: String? = null,
    val dateAdded: Long = System.currentTimeMillis()
)
