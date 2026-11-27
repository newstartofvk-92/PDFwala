package com.example.pdfwala.domain.usecase

import android.net.Uri
import com.example.pdfwala.domain.repository.PdfRepository
import kotlinx.coroutines.flow.Flow

class ScanFolderUseCase(private val repository: PdfRepository) {
    operator fun invoke(treeUri: Uri): Flow<Pair<Int, String>> = repository.scanFolder(treeUri)
    suspend fun rescan(folderUri: Uri): Int = repository.rescanSavedFolder(folderUri)
}
