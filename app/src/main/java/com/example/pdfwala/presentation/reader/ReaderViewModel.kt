package com.example.pdfwala.presentation.reader

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.pdfwala.data.reader.PdfBoxSearchEngine
import com.example.pdfwala.data.reader.PdfRenderEngine
import com.example.pdfwala.data.reader.PdfSearchEngine
import com.example.pdfwala.data.reader.RenderResult
import com.example.pdfwala.domain.model.PdfBookmark
import com.example.pdfwala.domain.model.PdfSearchResult
import com.example.pdfwala.domain.repository.BookmarkRepository
import com.example.pdfwala.domain.repository.PdfRepository
import com.example.pdfwala.domain.usecase.AddBookmarkUseCase
import com.example.pdfwala.domain.usecase.GetBookmarksForDocumentUseCase
import com.example.pdfwala.domain.usecase.IsPageBookmarkedUseCase
import com.example.pdfwala.domain.usecase.OpenPdfReaderUseCase
import com.example.pdfwala.domain.usecase.ReaderOpenResult
import com.example.pdfwala.domain.usecase.RemoveBookmarkUseCase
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
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class ReaderViewModel(
    val renderEngine: PdfRenderEngine,
    private val openPdfReaderUseCase: OpenPdfReaderUseCase,
    private val renderPdfPageUseCase: RenderPdfPageUseCase,
    private val saveReadingPageUseCase: SaveReadingPageUseCase,
    private val isPageBookmarkedUseCase: IsPageBookmarkedUseCase? = null,
    private val addBookmarkUseCase: AddBookmarkUseCase? = null,
    private val removeBookmarkUseCase: RemoveBookmarkUseCase? = null,
    private val getBookmarksForDocumentUseCase: GetBookmarksForDocumentUseCase? = null,
    private val searchPdfTextUseCase: SearchPdfTextUseCase = SearchPdfTextUseCase(PdfBoxSearchEngine()),
    private val applicationScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) : ViewModel() {

    private val _uiState = MutableStateFlow<ReaderUiState>(ReaderUiState.Idle)
    val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()

    private val _currentPage = MutableStateFlow(1)
    val currentPage: StateFlow<Int> = _currentPage.asStateFlow()

    private val _searchState = MutableStateFlow(ReaderSearchState())
    val searchState: StateFlow<ReaderSearchState> = _searchState.asStateFlow()

    private val _showBookmarksSheet = MutableStateFlow(false)
    val showBookmarksSheet: StateFlow<Boolean> = _showBookmarksSheet.asStateFlow()

    private val _activeDocumentUri = MutableStateFlow<String?>(null)
    val activeDocumentUri: String?
        get() = _activeDocumentUri.value

    private var pageSaveJob: Job? = null
    private var activeSearchJob: Job? = null
    private var searchSessionId: Long = 0L
    private val cleanupMutex = Mutex()

    @Volatile
    private var isTogglingBookmark = false

    val isCurrentPageBookmarked: StateFlow<Boolean> = combine(_activeDocumentUri, _currentPage) { uri, page ->
        uri to page
    }
        .flatMapLatest { (uri, page) ->
            if (uri != null && isPageBookmarkedUseCase != null) {
                isPageBookmarkedUseCase(uri, page)
            } else {
                flowOf(false)
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = false
        )

    val documentBookmarks: StateFlow<List<PdfBookmark>> = _activeDocumentUri
        .flatMapLatest { uri ->
            if (uri != null && getBookmarksForDocumentUseCase != null) {
                getBookmarksForDocumentUseCase(uri)
            } else {
                flowOf(emptyList())
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = emptyList()
        )

    init {
        pageSaveJob = viewModelScope.launch {
            _currentPage
                .debounce(500L)
                .distinctUntilChanged()
                .collect { page ->
                    val uri = _activeDocumentUri.value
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
            _activeDocumentUri.value = documentUri
            _showBookmarksSheet.value = false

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

    fun toggleCurrentPageBookmark() {
        val uri = _activeDocumentUri.value ?: return
        val page = _currentPage.value
        val addUseCase = addBookmarkUseCase ?: return
        val removeUseCase = removeBookmarkUseCase ?: return

        if (isTogglingBookmark) return
        isTogglingBookmark = true

        viewModelScope.launch {
            try {
                if (isCurrentPageBookmarked.value) {
                    removeUseCase(uri, page)
                } else {
                    addUseCase(PdfBookmark(documentUri = uri, pageNumber = page))
                }
            } catch (e: Exception) {
                Log.e("ReaderViewModel", "Failed to toggle bookmark for $uri page $page", e)
            } finally {
                isTogglingBookmark = false
            }
        }
    }

    fun toggleBookmarksSheet() {
        _showBookmarksSheet.value = !_showBookmarksSheet.value
    }

    fun dismissBookmarksSheet() {
        _showBookmarksSheet.value = false
    }

    fun removeBookmark(bookmark: PdfBookmark) {
        val removeUseCase = removeBookmarkUseCase ?: return
        viewModelScope.launch {
            try {
                removeUseCase(bookmark.documentUri, bookmark.pageNumber)
            } catch (e: Exception) {
                Log.e("ReaderViewModel", "Failed to remove bookmark for ${bookmark.documentUri} page ${bookmark.pageNumber}", e)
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
        val uri = _activeDocumentUri.value ?: return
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
        val uri = _activeDocumentUri.value ?: return RenderResult.Error(IllegalStateException("No active document"))
        return renderPdfPageUseCase(renderEngine, uri, 0.coerceAtLeast(pageIndex - 1), targetWidth, targetHeight)
    }

    fun closeReader() {
        searchSessionId++
        activeSearchJob?.cancel()
        activeSearchJob = null
        _searchState.value = ReaderSearchState()
        _showBookmarksSheet.value = false
        performFinalSaveAndCleanup(destroyEngine = false)
    }

    override fun onCleared() {
        super.onCleared()
        searchSessionId++
        activeSearchJob?.cancel()
        activeSearchJob = null
        _searchState.value = ReaderSearchState()
        _showBookmarksSheet.value = false
        performFinalSaveAndCleanup(destroyEngine = true)
    }

    private fun performFinalSaveAndCleanup(destroyEngine: Boolean) {
        val uri = _activeDocumentUri.value
        val page = _currentPage.value
        if (uri == null && !destroyEngine) return
        _activeDocumentUri.value = null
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
            bookmarkRepository: BookmarkRepository? = null,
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
                    isPageBookmarkedUseCase = bookmarkRepository?.let { IsPageBookmarkedUseCase(it) },
                    addBookmarkUseCase = bookmarkRepository?.let { AddBookmarkUseCase(it) },
                    removeBookmarkUseCase = bookmarkRepository?.let { RemoveBookmarkUseCase(it) },
                    getBookmarksForDocumentUseCase = bookmarkRepository?.let { GetBookmarksForDocumentUseCase(it) },
                    searchPdfTextUseCase = SearchPdfTextUseCase(searchEngine),
                    applicationScope = applicationScope
                ) as T
            }
        }
    }
}
