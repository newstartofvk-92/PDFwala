package com.example.pdfwala.data.local.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

@Entity(
    tableName = "pdf_document_folder_cross_ref",
    primaryKeys = ["documentUri", "folderUri"],
    foreignKeys = [
        ForeignKey(
            entity = PdfDocumentEntity::class,
            parentColumns = ["uri"],
            childColumns = ["documentUri"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = PdfFolderEntity::class,
            parentColumns = ["uri"],
            childColumns = ["folderUri"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["documentUri"]),
        Index(value = ["folderUri"])
    ]
)
data class PdfDocumentFolderCrossRef(
    val documentUri: String,
    val folderUri: String
)
