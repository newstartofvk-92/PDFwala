package com.example.pdfwala.presentation.reader

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.pdfwala.data.reader.PdfBoxSearchEngine
import com.example.pdfwala.data.reader.PdfRenderEngine
import com.example.pdfwala.data.reader.PdfSearchEngine
import com.example.pdfwala.data.reader.RenderResult
import com.example.pdfwala.domain.model.PdfSearchResult
import com.example.pdfwala.domain.repository.PdfRepository
import com.example.pdfwala.domain.usecase.OpenPdfReaderUseCase
import com.example.pdfwala.domain.usecase.ReaderOpenResult
import com.example.pdfwala.domain.usecase.RenderPdfPageUseCase
import com.example.pdfwala.domain.usecase.SaveReadingPageUseCase
import com.example.pdfwala.domain.usecase.SearchPdfTextUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class ReaderViewModel(
    val renderEngine: PdfRenderEngine,
    private val openPdfReaderUseCase: OpenPdfReaderUseCase,
    private val renderPdfPageUseCase: RenderPdfPageUseCase,
    private val saveReadingPageUseCase: SaveReadingPageUseCase,
    private val searchPdfTextUseCase: SearchPdfTextUseCase = SearchPdfTextUseCase(PdfBoxSearchEngine()),
    private val applicationScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) : ViewModel() {

    private val _uiState = MutableStateFlow<ReaderUiState>(ReaderUiState.Idle)
    val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()

    private val _currentPage = MutableStateFlow(1)
    val currentPage: StateFlow<Int> = _currentPage.asStateFlow()

    private val _searchState = MutableStateFlow(ReaderSearchState())
    val searchState: StateFlow<ReaderSearchState> = _searchState.asStateFlow()

    private var activeDocumentUri: String? = null
    private var pageSaveJob: Job? = null
    private var activeSearchJob: Job? = null
    private var searchSessionId: Long = 0L
    private val cleanupMutex = Mutex()

    init {
        pageSaveJob = viewModelScope.launch {
            _currentPage
                .debounce(500L)
                .distinctUntilChanged()
                .collect { page ->
                    val uri = activeDocumentUri
                    if (uri != null && page >= 1) {
                        try {
                            saveReadingPageUseCase(uri, page)
                        } catch (_: Exception) {}
                    }
                }
        }
    }

    fun openDocument(
        context: Context,
        documentUri: String,
        password: String? = null
    ) {
        viewModelScope.launch {
            _uiState.value = ReaderUiState.Loading
            activeDocumentUri = documentUri

            val result = openPdfReaderUseCase(context, renderEngine, documentUri, password)
            when (result) {
                is ReaderOpenResult.Success -> {
                    _currentPage.value = result.initialPage
                    _uiState.value = ReaderUiState.Ready(
                        document = result.document,
                        totalPages = result.totalPages,
                        initialPage = result.initialPage,
                        currentPage = result.initialPage
                    )
                }
                is ReaderOpenResult.PasswordRequired -> {
                    _uiState.value = ReaderUiState.PasswordRequired(documentUri)
                }
                is ReaderOpenResult.UnsupportedPasswordProtected -> {
                    _uiState.value = ReaderUiState.Error("Unsupported password-protected PDF on this Android version")
                }
                is ReaderOpenResult.Error -> {
                    _uiState.value = ReaderUiState.Error(result.message)
                }
            }
        }
    }

    fun toggleSearch() {
        val current = _searchState.value
        if (current.isSearchActive) {
            onClearSearchClick()
        } else {
            _searchState.value = current.copy(isSearchActive = true)
        }
    }

    fun onSearchQueryChanged(context: Context, query: String, password: String? = null) {
        val currentSearch = _searchState.value
        if (query == currentSearch.query && (currentSearch.searchResult != null || currentSearch.isSearching)) {
            return
        }

        activeSearchJob?.cancel()
        val uri = activeDocumentUri ?: return
        val currentSessionId = ++searchSessionId
        val trimmed = query.trim()

        if (trimmed.isBlank()) {
            _searchState.value = ReaderSearchState(isSearchActive = true, query = query)
            return
        }

        _searchState.value = currentSearch.copy(
            isSearchActive = true,
            query = query,
            isSearching = true
        )

        activeSearchJob = viewModelScope.launch {
            try {
                val result = searchPdfTextUseCase(context, uri, trimmed, password)
                if (_searchState.value.isSearchActive && currentSessionId == searchSessionId) {
                    _searchState.value = _searchState.value.copy(
                        isSearching = false,
                        searchResult = result
                    )
                }
            } catch (_: Exception) {
                if (_searchState.value.isSearchActive && currentSessionId == searchSessionId) {
                    _searchState.value = _searchState.value.copy(
                        isSearching = false,
                        searchResult = PdfSearchResult(query, 0, emptyList(), 0)
                    )
                }
            }
        }
    }

    fun onNextMatchClick() {
        val result = _searchState.value.searchResult ?: return
        if (result.matches.isEmpty()) return

        val nextIndex = if (result.currentMatchIndex >= result.totalMatches) 1 else result.currentMatchIndex + 1
        _searchState.value = _searchState.value.copy(
            searchResult = result.copy(currentMatchIndex = nextIndex)
        )
    }

    fun onPrevMatchClick() {
        val result = _searchState.value.searchResult ?: return
        if (result.matches.isEmpty()) return

        val prevIndex = if (result.currentMatchIndex <= 1) result.totalMatches else result.currentMatchIndex - 1
        _searchState.value = _searchState.value.copy(
            searchResult = result.copy(currentMatchIndex = prevIndex)
        )
    }

    fun onClearSearchClick() {
        searchSessionId++
        activeSearchJob?.cancel()
        activeSearchJob = null
        _searchState.value = ReaderSearchState()
    }

    fun onPageVisible(pageIndex: Int) {
        if (pageIndex < 1) return
        val currentState = _uiState.value
        val maxPages = if (currentState is ReaderUiState.Ready) currentState.totalPages else Int.MAX_VALUE
        val validPage = pageIndex.coerceIn(1, maxPages)

        if (_currentPage.value != validPage) {
            _currentPage.value = validPage
            if (currentState is ReaderUiState.Ready) {
                _uiState.value = currentState.copy(currentPage = validPage)
            }
        }
    }

    suspend fun renderPage(
        pageIndex: Int,
        targetWidth: Int,
        targetHeight: Int
    ): RenderResult {
        val uri = activeDocumentUri ?: return RenderResult.Error(IllegalStateException("No active document"))
        return renderPdfPageUseCase(renderEngine, uri, 0.coerceAtLeast(pageIndex - 1), targetWidth, targetHeight)
    }

    fun closeReader() {
        searchSessionId++
        activeSearchJob?.cancel()
        activeSearchJob = null
        _searchState.value = ReaderSearchState()
        performFinalSaveAndCleanup(destroyEngine = false)
    }

    override fun onCleared() {
        super.onCleared()
        searchSessionId++
        activeSearchJob?.cancel()
        activeSearchJob = null
        _searchState.value = ReaderSearchState()
        performFinalSaveAndCleanup(destroyEngine = true)
    }

    private fun performFinalSaveAndCleanup(destroyEngine: Boolean) {
        val uri = activeDocumentUri
        val page = _currentPage.value
        if (uri == null && !destroyEngine) return
        activeDocumentUri = null
        _uiState.value = ReaderUiState.Idle

        applicationScope.launch {
            cleanupMutex.withLock {
                pageSaveJob?.cancelAndJoin()
                try {
                    if (uri != null && page >= 1) {
                        saveReadingPageUseCase(uri, page)
                    }
                } catch (_: Exception) {
                    // Exception in DB save must not prevent renderer cleanup
                } finally {
                    if (destroyEngine) {
                        renderEngine.destroy()
                    } else {
                        renderEngine.closeDocument()
                    }
                }
            }
        }
    }

    companion object {
        fun factory(
            renderEngine: PdfRenderEngine,
            pdfRepository: PdfRepository,
            searchEngine: PdfSearchEngine = PdfBoxSearchEngine(),
            applicationScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return ReaderViewModel(
                    renderEngine = renderEngine,
                    openPdfReaderUseCase = OpenPdfReaderUseCase(pdfRepository),
                    renderPdfPageUseCase = RenderPdfPageUseCase(),
                    saveReadingPageUseCase = SaveReadingPageUseCase(pdfRepository),
                    searchPdfTextUseCase = SearchPdfTextUseCase(searchEngine),
                    applicationScope = applicationScope
                ) as T
            }
        }
    }
}
