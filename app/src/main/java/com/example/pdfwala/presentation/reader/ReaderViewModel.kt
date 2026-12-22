package com.example.pdfwala.presentation.reader

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.pdf.PdfDocument as AndroidXPdfDocument
import com.example.pdfwala.data.reader.PdfBoxSearchEngine
import com.example.pdfwala.data.reader.PdfDocumentLoader
import com.example.pdfwala.data.reader.PdfSearchEngine
import com.example.pdfwala.data.reader.SandboxedPdfDocumentLoader
import com.example.pdfwala.data.sharing.AndroidPdfShareGateway
import com.example.pdfwala.data.sharing.PdfShareFailureReason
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
import com.example.pdfwala.domain.usecase.SaveReadingPageUseCase
import com.example.pdfwala.domain.usecase.SearchPdfTextUseCase
import com.example.pdfwala.domain.usecase.SharePdfResult
import com.example.pdfwala.domain.usecase.SharePdfUseCase
import com.example.pdfwala.presentation.common.ShareErrorUiState
import com.example.pdfwala.presentation.common.ShareLaunchOutcome
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class ReaderViewModel(
    private val openPdfReaderUseCase: OpenPdfReaderUseCase,
    private val saveReadingPageUseCase: SaveReadingPageUseCase,
    private val isPageBookmarkedUseCase: IsPageBookmarkedUseCase? = null,
    private val addBookmarkUseCase: AddBookmarkUseCase? = null,
    private val removeBookmarkUseCase: RemoveBookmarkUseCase? = null,
    private val getBookmarksForDocumentUseCase: GetBookmarksForDocumentUseCase? = null,
    private val searchPdfTextUseCase: SearchPdfTextUseCase = SearchPdfTextUseCase(PdfBoxSearchEngine()),
    private val applicationScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val sharePdfUseCase: SharePdfUseCase? = null
) : ViewModel() {

    private data class DocumentSession(
        val sessionId: Long,
        val documentUri: String,
        val pdfDocument: AndroidXPdfDocument
    )

    private data class PageSaveTarget(
        val sessionId: Long,
        val documentUri: String,
        val page: Int
    )

    private val _uiState = MutableStateFlow<ReaderUiState>(ReaderUiState.Idle)
    val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()

    private val _currentPage = MutableStateFlow(1)
    val currentPage: StateFlow<Int> = _currentPage.asStateFlow()

    private val _pendingPageSaves = MutableStateFlow<PageSaveTarget?>(null)

    private val _searchState = MutableStateFlow(ReaderSearchState())
    val searchState: StateFlow<ReaderSearchState> = _searchState.asStateFlow()

    private val _showBookmarksSheet = MutableStateFlow(false)
    val showBookmarksSheet: StateFlow<Boolean> = _showBookmarksSheet.asStateFlow()

    private val _shareError = MutableStateFlow<ShareErrorUiState?>(null)
    val shareError: StateFlow<ShareErrorUiState?> = _shareError.asStateFlow()

    private val _shareLaunchEvents = Channel<Intent>(Channel.BUFFERED)
    val shareLaunchEvents: Flow<Intent> = _shareLaunchEvents.receiveAsFlow()

    private val _activeDocumentUri = MutableStateFlow<String?>(null)
    val activeDocumentUri: String?
        get() = _activeDocumentUri.value

    private var pageSaveJob: Job? = null
    private var activeSearchJob: Job? = null
    private var activeOpenJob: Job? = null
    private var shareJob: Job? = null
    private var fallbackShareUseCase: SharePdfUseCase? = null
    private var searchSessionId: Long = 0L
    private var latestOpenRequestId: Long = 0L
    private var nextSessionId: Long = 0L
    private var activeSession: DocumentSession? = null
    private val retiredSessions = mutableMapOf<Long, AndroidXPdfDocument>()
    private val attachedUiSessions = mutableSetOf<Long>()
    private var isReaderClosed: Boolean = false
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
            _pendingPageSaves
                .filterNotNull()
                .debounce(500L)
                .distinctUntilChanged()
                .collect { target ->
                    val currentSession = activeSession
                    if (
                        !isReaderClosed &&
                        currentSession != null &&
                        currentSession.sessionId == target.sessionId &&
                        currentSession.documentUri == target.documentUri &&
                        target.page >= 1
                    ) {
                        try {
                            saveReadingPageUseCase(target.documentUri, target.page)
                        } catch (_: Exception) {}
                    }
                }
        }
    }

    fun openDocument(
        context: Context,
        documentUri: String,
        password: String? = null,
        forceReload: Boolean = false
    ) {
        val currentUi = _uiState.value
        if (
            !forceReload &&
            password == null &&
            _activeDocumentUri.value == documentUri &&
            (currentUi is ReaderUiState.Ready || currentUi is ReaderUiState.Loading)
        ) {
            return
        }

        val previousSession = activeSession
        val previousPage = _currentPage.value
        _pendingPageSaves.value = null
        if (previousSession != null && previousSession.documentUri != documentUri && previousPage >= 1) {
            applicationScope.launch {
                cleanupMutex.withLock {
                    runCatching { saveReadingPageUseCase(previousSession.documentUri, previousPage) }
                }
            }
        }

        val requestId = ++latestOpenRequestId
        isReaderClosed = false

        searchSessionId++
        activeSearchJob?.cancel()
        activeSearchJob = null
        _searchState.value = ReaderSearchState()
        _showBookmarksSheet.value = false

        retireActiveSession()

        _uiState.value = ReaderUiState.Loading
        _activeDocumentUri.value = documentUri

        activeOpenJob = applicationScope.launch {
            val result = openPdfReaderUseCase(context, documentUri, password)
            withContext(Dispatchers.Main.immediate) {
                if (requestId != latestOpenRequestId || isReaderClosed) {
                    if (result is ReaderOpenResult.Success) {
                        closeDocumentAsync(result.pdfDocument)
                    }
                    return@withContext
                }

                when (result) {
                    is ReaderOpenResult.Success -> {
                        val safeTotalPages = result.totalPages.coerceAtLeast(1)
                        val safeInitialPage = result.initialPage.coerceIn(1, safeTotalPages)
                        val sessionId = ++nextSessionId
                        activeSession = DocumentSession(
                            sessionId = sessionId,
                            documentUri = documentUri,
                            pdfDocument = result.pdfDocument
                        )
                        _currentPage.value = safeInitialPage
                        _uiState.value = ReaderUiState.Ready(
                            sessionId = sessionId,
                            document = result.document,
                            pdfDocument = result.pdfDocument,
                            totalPages = safeTotalPages,
                            initialPage = safeInitialPage,
                            currentPage = safeInitialPage,
                            firstContentLoaded = false,
                            initialRestorationCompleted = safeInitialPage <= 1
                        )
                    }
                    is ReaderOpenResult.PasswordRequired -> {
                        _uiState.value = ReaderUiState.PasswordRequired(
                            documentUri = documentUri,
                            isIncorrectPassword = result.isIncorrectPassword
                        )
                    }
                    is ReaderOpenResult.Error -> {
                        _uiState.value = ReaderUiState.Error(
                            message = result.message,
                            documentUri = documentUri
                        )
                    }
                }
            }
        }
    }

    fun onSessionUiAttached(sessionId: Long) {
        attachedUiSessions.add(sessionId)
    }

    fun onSessionUiReleased(sessionId: Long) {
        attachedUiSessions.remove(sessionId)
        val retiredDoc = retiredSessions.remove(sessionId)
        if (retiredDoc != null) {
            closeDocumentAsync(retiredDoc)
        }
    }

    fun onFirstContentLoaded(sessionId: Long) {
        val currentState = _uiState.value
        if (currentState is ReaderUiState.Ready && currentState.sessionId == sessionId && !currentState.firstContentLoaded) {
            _uiState.value = currentState.copy(firstContentLoaded = true)
        }
    }

    fun onInitialRestorationCompleted(sessionId: Long) {
        val currentState = _uiState.value
        if (
            currentState is ReaderUiState.Ready &&
            currentState.sessionId == sessionId &&
            currentState.firstContentLoaded &&
            !currentState.initialRestorationCompleted
        ) {
            _uiState.value = currentState.copy(initialRestorationCompleted = true)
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
            isSearching = true,
            searchResult = null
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

    fun onPageVisible(pageIndex: Int, sessionId: Long? = null) {
        if (pageIndex < 1) return
        val currentState = _uiState.value as? ReaderUiState.Ready ?: return
        if (sessionId != null && currentState.sessionId != sessionId) return
        if (!currentState.initialRestorationCompleted) return
        val session = activeSession ?: return
        if (session.sessionId != currentState.sessionId) return

        val validPage = pageIndex.coerceIn(1, currentState.totalPages.coerceAtLeast(1))

        if (_currentPage.value != validPage) {
            _currentPage.value = validPage
            _uiState.value = currentState.copy(currentPage = validPage)
            _pendingPageSaves.value = PageSaveTarget(
                sessionId = session.sessionId,
                documentUri = session.documentUri,
                page = validPage
            )
        }
    }

    fun shareCurrentDocument(context: Context) {
        if (shareJob?.isActive == true) {
            return
        }
        val readyState = _uiState.value as? ReaderUiState.Ready
        if (readyState == null) {
            _shareError.value = ShareErrorUiState(
                message = "No PDF document is currently open to share.",
                reason = PdfShareFailureReason.INVALID_URI
            )
            return
        }

        val document = readyState.document
        val useCase = resolveShareUseCase(context)
        shareJob = viewModelScope.launch {
            try {
                when (val result = useCase(document.uri, document.filename)) {
                    is SharePdfResult.Ready -> {
                        _shareLaunchEvents.send(result.chooserIntent)
                    }
                    is SharePdfResult.DuplicateSuppressed -> Unit
                    is SharePdfResult.Error -> {
                        _shareError.value = ShareErrorUiState(
                            message = result.message,
                            reason = result.reason,
                            canReselectDocument = result.canReselectDocument
                        )
                    }
                }
            } finally {
                shareJob = null
            }
        }
    }

    fun onShareLaunchOutcome(outcome: ShareLaunchOutcome) {
        if (outcome is ShareLaunchOutcome.Failed) {
            (sharePdfUseCase ?: fallbackShareUseCase)?.resetLaunchGuard()
            _shareError.value = ShareErrorUiState(
                message = outcome.message,
                reason = outcome.reason,
                canReselectDocument = false
            )
        }
    }

    fun dismissShareError() {
        _shareError.value = null
    }

    private fun resolveShareUseCase(context: Context): SharePdfUseCase {
        sharePdfUseCase?.let { return it }
        return fallbackShareUseCase ?: SharePdfUseCase(
            shareGateway = AndroidPdfShareGateway(context.applicationContext)
        ).also { fallbackShareUseCase = it }
    }

    fun closeReader() {
        latestOpenRequestId++
        isReaderClosed = true
        activeOpenJob?.cancel()
        activeOpenJob = null

        searchSessionId++
        activeSearchJob?.cancel()
        activeSearchJob = null
        _searchState.value = ReaderSearchState()
        _showBookmarksSheet.value = false
        _shareError.value = null

        performFinalSaveAndCleanup(closePendingSessionsNow = false)
    }

    override fun onCleared() {
        super.onCleared()
        latestOpenRequestId++
        isReaderClosed = true
        activeOpenJob?.cancel()
        activeOpenJob = null

        searchSessionId++
        activeSearchJob?.cancel()
        activeSearchJob = null
        _searchState.value = ReaderSearchState()
        _showBookmarksSheet.value = false

        performFinalSaveAndCleanup(closePendingSessionsNow = true)
    }

    private fun retireActiveSession() {
        val current = activeSession ?: return
        activeSession = null
        if (current.sessionId in attachedUiSessions) {
            retiredSessions[current.sessionId] = current.pdfDocument
        } else {
            closeDocumentAsync(current.pdfDocument)
        }
    }

    private fun closeDocumentAsync(pdfDocument: AndroidXPdfDocument) {
        applicationScope.launch {
            cleanupMutex.withLock {
                runCatching { pdfDocument.close() }
            }
        }
    }

    private fun performFinalSaveAndCleanup(closePendingSessionsNow: Boolean) {
        val sessionToFlush = activeSession
        val uri = sessionToFlush?.documentUri
        val page = _currentPage.value
        _pendingPageSaves.value = null

        retireActiveSession()

        val docsToCloseNow = if (closePendingSessionsNow && retiredSessions.isNotEmpty()) {
            retiredSessions.values.toList().also {
                retiredSessions.clear()
                attachedUiSessions.clear()
            }
        } else {
            emptyList()
        }

        if (uri == null && docsToCloseNow.isEmpty()) return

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
                    // Exception in DB save must not prevent document cleanup
                } finally {
                    for (doc in docsToCloseNow) {
                        runCatching { doc.close() }
                    }
                }
            }
        }
    }

    companion object {
        fun factory(
            pdfRepository: PdfRepository,
            bookmarkRepository: BookmarkRepository? = null,
            pdfDocumentLoader: PdfDocumentLoader = SandboxedPdfDocumentLoader(),
            searchEngine: PdfSearchEngine = PdfBoxSearchEngine(),
            applicationScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
            sharePdfUseCase: SharePdfUseCase? = null
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return ReaderViewModel(
                    openPdfReaderUseCase = OpenPdfReaderUseCase(pdfRepository, pdfDocumentLoader),
                    saveReadingPageUseCase = SaveReadingPageUseCase(pdfRepository),
                    isPageBookmarkedUseCase = bookmarkRepository?.let { IsPageBookmarkedUseCase(it) },
                    addBookmarkUseCase = bookmarkRepository?.let { AddBookmarkUseCase(it) },
                    removeBookmarkUseCase = bookmarkRepository?.let { RemoveBookmarkUseCase(it) },
                    getBookmarksForDocumentUseCase = bookmarkRepository?.let { GetBookmarksForDocumentUseCase(it) },
                    searchPdfTextUseCase = SearchPdfTextUseCase(searchEngine),
                    applicationScope = applicationScope,
                    sharePdfUseCase = sharePdfUseCase
                ) as T
            }
        }
    }
}
