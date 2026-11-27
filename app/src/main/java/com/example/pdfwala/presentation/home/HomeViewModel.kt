package com.example.pdfwala.presentation.home

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.pdfwala.domain.repository.PdfRepository
import com.example.pdfwala.domain.usecase.GetAllDocumentsUseCase
import com.example.pdfwala.domain.usecase.GetRecentDocumentsUseCase
import com.example.pdfwala.domain.usecase.GetSavedFoldersUseCase
import com.example.pdfwala.domain.usecase.ImportSinglePdfUseCase
import com.example.pdfwala.domain.usecase.OpenDocumentUseCase
import com.example.pdfwala.domain.usecase.ScanFolderUseCase
import com.example.pdfwala.domain.usecase.SearchDocumentsUseCase
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class HomeViewModel(
    private val pdfRepository: PdfRepository
) : ViewModel() {

    private val getAllDocumentsUseCase = GetAllDocumentsUseCase(pdfRepository)
    private val getRecentDocumentsUseCase = GetRecentDocumentsUseCase(pdfRepository)
    private val getSavedFoldersUseCase = GetSavedFoldersUseCase(pdfRepository)
    private val searchDocumentsUseCase = SearchDocumentsUseCase(pdfRepository)
    private val scanFolderUseCase = ScanFolderUseCase(pdfRepository)
    private val importSinglePdfUseCase = ImportSinglePdfUseCase(pdfRepository)
    private val openDocumentUseCase = OpenDocumentUseCase(pdfRepository)

    private val _searchQuery = MutableStateFlow("")
    private val _scanProgress = MutableStateFlow(Pair(false, Pair(0, "")))
    private val _errorMessage = MutableStateFlow<String?>(null)
    private var scanJob: Job? = null

    private val searchResultsFlow = _searchQuery
        .debounce(300L)
        .flatMapLatest { query ->
            if (query.isBlank()) {
                getAllDocumentsUseCase()
            } else {
                searchDocumentsUseCase(query)
            }
        }

    val uiState: StateFlow<HomeUiState> = combine(
        searchResultsFlow,
        getRecentDocumentsUseCase(),
        getSavedFoldersUseCase(),
        combine(_searchQuery, _scanProgress, _errorMessage) { query, scanProg, error ->
            Triple(query, scanProg, error)
        }
    ) { allDocs, recentDocs, folders, (query, scanProg, error) ->
        HomeUiState(
            allDocuments = allDocs,
            recentDocuments = recentDocs,
            savedFolders = folders,
            searchQuery = query,
            isScanning = scanProg.first,
            scannedCount = scanProg.second.first,
            currentFolderName = scanProg.second.second,
            errorMessage = error
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = HomeUiState()
    )

    fun onSearchQueryChanged(query: String) {
        _searchQuery.value = query
    }

    fun importSinglePdf(uri: Uri) {
        viewModelScope.launch {
            try {
                importSinglePdfUseCase(uri)
            } catch (e: Exception) {
                _errorMessage.value = "Failed to import file: ${e.localizedMessage}"
            }
        }
    }

    fun scanFolder(treeUri: Uri) {
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            _scanProgress.value = Pair(true, Pair(0, "Starting scan..."))
            try {
                scanFolderUseCase(treeUri).collect { (count, folderName) ->
                    _scanProgress.value = Pair(true, Pair(count, folderName))
                }
            } catch (e: Exception) {
                _errorMessage.value = "Folder scan error: ${e.localizedMessage}"
            } finally {
                _scanProgress.value = Pair(false, Pair(0, ""))
            }
        }
    }

    fun rescanSavedFolder(folderUriString: String) {
        viewModelScope.launch {
            try {
                val uri = Uri.parse(folderUriString)
                scanFolderUseCase.rescan(uri)
            } catch (e: Exception) {
                _errorMessage.value = "Rescan failed: ${e.localizedMessage}"
            }
        }
    }

    fun removeSavedFolder(folderUriString: String) {
        viewModelScope.launch {
            try {
                pdfRepository.removeFolder(folderUriString)
            } catch (e: Exception) {
                _errorMessage.value = "Failed to remove folder: ${e.localizedMessage}"
            }
        }
    }

    fun openDocument(uri: String) {
        viewModelScope.launch {
            try {
                openDocumentUseCase(uri)
            } catch (e: Exception) {
                _errorMessage.value = "Failed to open document: ${e.localizedMessage}"
            }
        }
    }

    fun clearErrorMessage() {
        _errorMessage.value = null
    }

    companion object {
        fun factory(pdfRepository: PdfRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return HomeViewModel(pdfRepository) as T
                }
            }
    }
}
