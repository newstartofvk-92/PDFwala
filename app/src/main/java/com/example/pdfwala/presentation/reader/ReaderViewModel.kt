package com.example.pdfwala.presentation.reader

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.pdfwala.data.reader.PdfRenderEngine
import com.example.pdfwala.data.reader.RenderResult
import com.example.pdfwala.domain.repository.PdfRepository
import com.example.pdfwala.domain.usecase.OpenPdfReaderUseCase
import com.example.pdfwala.domain.usecase.ReaderOpenResult
import com.example.pdfwala.domain.usecase.RenderPdfPageUseCase
import com.example.pdfwala.domain.usecase.SaveReadingPageUseCase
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
    private val applicationScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) : ViewModel() {

    private val _uiState = MutableStateFlow<ReaderUiState>(ReaderUiState.Idle)
    val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()

    private val _currentPage = MutableStateFlow(1)
    val currentPage: StateFlow<Int> = _currentPage.asStateFlow()

    private var activeDocumentUri: String? = null
    private var pageSaveJob: Job? = null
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
        performFinalSaveAndCleanup(destroyEngine = false)
    }

    override fun onCleared() {
        super.onCleared()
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
            applicationScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return ReaderViewModel(
                    renderEngine = renderEngine,
                    openPdfReaderUseCase = OpenPdfReaderUseCase(pdfRepository),
                    renderPdfPageUseCase = RenderPdfPageUseCase(),
                    saveReadingPageUseCase = SaveReadingPageUseCase(pdfRepository),
                    applicationScope = applicationScope
                ) as T
            }
        }
    }
}
