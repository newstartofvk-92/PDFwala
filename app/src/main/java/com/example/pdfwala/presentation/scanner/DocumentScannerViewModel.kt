package com.example.pdfwala.presentation.scanner

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.net.Uri
import androidx.core.net.toUri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import com.example.pdfwala.data.scanner.DocumentScannerClient
import com.example.pdfwala.data.scanner.ScannerActivityResult
import com.example.pdfwala.data.scanner.ScannerPrepareResult
import com.example.pdfwala.data.sharing.AndroidPdfShareGateway
import com.example.pdfwala.data.sharing.PdfShareFailureReason
import com.example.pdfwala.data.storage.StagedPdfFile
import com.example.pdfwala.data.storage.StoredPdfFile
import com.example.pdfwala.domain.model.PdfDocument
import com.example.pdfwala.domain.usecase.SaveScannedDocumentUseCase
import com.example.pdfwala.domain.usecase.SaveScannedPdfResult
import com.example.pdfwala.domain.usecase.SharePdfResult
import com.example.pdfwala.domain.usecase.SharePdfUseCase
import com.example.pdfwala.presentation.common.ShareErrorUiState
import com.example.pdfwala.presentation.common.ShareLaunchOutcome
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

sealed interface DocumentScannerUiState {
    data object Idle : DocumentScannerUiState
    data object PreparingScanner : DocumentScannerUiState
    data object ScanningInProgress : DocumentScannerUiState

    data class Saving(
        val sourceUri: Uri,
        val pageCount: Int
    ) : DocumentScannerUiState

    data class Saved(
        val document: PdfDocument,
        val mimeType: String = StoredPdfFile.PDF_MIME_TYPE
    ) : DocumentScannerUiState

    data class SaveFailed(
        val sourceUri: Uri,
        val pageCount: Int,
        val message: String,
        val isRecoverable: Boolean,
        val stagedFile: StagedPdfFile? = null,
        val requiresRescan: Boolean = !isRecoverable
    ) : DocumentScannerUiState

    data class Error(
        val message: String
    ) : DocumentScannerUiState
}

class DocumentScannerViewModel(
    private val scannerClient: DocumentScannerClient,
    private val saveScannedDocumentUseCase: SaveScannedDocumentUseCase,
    private val savedStateHandle: SavedStateHandle = SavedStateHandle(),
    private val missingResultResetDelayMs: Long = DEFAULT_MISSING_RESULT_RESET_DELAY_MS,
    private val sharePdfUseCase: SharePdfUseCase? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow<DocumentScannerUiState>(DocumentScannerUiState.Idle)
    val uiState: StateFlow<DocumentScannerUiState> = _uiState.asStateFlow()

    private val _launchIntentEvents = Channel<IntentSender>(Channel.BUFFERED)
    val launchIntentEvents: Flow<IntentSender> = _launchIntentEvents.receiveAsFlow()

    private val _shareLaunchEvents = Channel<Intent>(Channel.BUFFERED)
    val shareLaunchEvents: Flow<Intent> = _shareLaunchEvents.receiveAsFlow()

    private val _shareError = MutableStateFlow<ShareErrorUiState?>(null)
    val shareError: StateFlow<ShareErrorUiState?> = _shareError.asStateFlow()

    private var activeSourceUri: String? = null
    private var completedSourceUri: String?
        get() = savedStateHandle[KEY_COMPLETED_SOURCE_URI]
        set(value) {
            savedStateHandle[KEY_COMPLETED_SOURCE_URI] = value
        }

    private var prepareJob: Job? = null
    private var missingResultResetJob: Job? = null
    private var shareJob: Job? = null
    private var fallbackShareUseCase: SharePdfUseCase? = null
    private var scannerUiBackgrounded: Boolean = false

    init {
        val restoredState = restoreStateFromSavedStateHandle()
        if (restoredState != null) {
            _uiState.value = restoredState
        }

        val activeStagedPath = (restoredState as? DocumentScannerUiState.SaveFailed)?.stagedFile?.stagedFilePath
        viewModelScope.launch {
            saveScannedDocumentUseCase.pruneAbandonedStagingFiles(keepStagedFilePath = activeStagedPath)
            if (restoredState is DocumentScannerUiState.SaveFailed && restoredState.stagedFile != null) {
                val stillExists = saveScannedDocumentUseCase.hasStagedScan(restoredState.stagedFile.stagedFilePath)
                if (!stillExists && _uiState.value == restoredState) {
                    val expiredState = restoredState.copy(
                        message = "The temporary scan file is no longer available. Please scan the document again.",
                        isRecoverable = false,
                        stagedFile = null,
                        requiresRescan = true
                    )
                    persistSaveFailedState(expiredState)
                    _uiState.value = expiredState
                }
            }
        }
    }

    fun requestScan(activity: Activity?) {
        val currentState = _uiState.value
        if (
            prepareJob?.isActive == true ||
            currentState is DocumentScannerUiState.PreparingScanner ||
            currentState is DocumentScannerUiState.ScanningInProgress ||
            currentState is DocumentScannerUiState.Saving
        ) {
            return
        }

        if (activity == null || activity.isFinishing || activity.isDestroyed || activity.isChangingConfigurations) {
            _uiState.value = DocumentScannerUiState.Error(
                "Unable to launch the document scanner right now."
            )
            return
        }

        if (currentState is DocumentScannerUiState.SaveFailed) {
            val stalePath = currentState.stagedFile?.stagedFilePath
            clearSaveFailedSavedState()
            if (stalePath != null) {
                viewModelScope.launch { saveScannedDocumentUseCase.discardStagedScan(stalePath) }
            }
        }

        missingResultResetJob?.cancel()
        scannerUiBackgrounded = false
        completedSourceUri = null
        _uiState.value = DocumentScannerUiState.PreparingScanner

        prepareJob = viewModelScope.launch {
            try {
                when (val prepareResult = scannerClient.prepareScanIntent(activity)) {
                    is ScannerPrepareResult.Ready -> {
                        if (_uiState.value !is DocumentScannerUiState.PreparingScanner) {
                            return@launch
                        }
                        savedStateHandle[KEY_SCANNING_IN_PROGRESS] = true
                        _uiState.value = DocumentScannerUiState.ScanningInProgress
                        _launchIntentEvents.send(prepareResult.intentSender)
                    }
                    is ScannerPrepareResult.Cancelled -> {
                        if (_uiState.value is DocumentScannerUiState.PreparingScanner) {
                            _uiState.value = DocumentScannerUiState.Idle
                        }
                    }
                    is ScannerPrepareResult.Unavailable -> {
                        if (_uiState.value is DocumentScannerUiState.PreparingScanner) {
                            _uiState.value = DocumentScannerUiState.Error(prepareResult.message)
                        }
                    }
                }
            } finally {
                prepareJob = null
            }
        }
    }

    fun onHostStopped(isChangingConfigurations: Boolean) {
        if (isChangingConfigurations) {
            return
        }

        when (_uiState.value) {
            is DocumentScannerUiState.PreparingScanner -> {
                prepareJob?.cancel()
                prepareJob = null
                drainPendingLaunchEvents()
                savedStateHandle[KEY_SCANNING_IN_PROGRESS] = false
                scannerUiBackgrounded = false
                _uiState.value = DocumentScannerUiState.Idle
            }
            is DocumentScannerUiState.ScanningInProgress -> {
                scannerUiBackgrounded = true
                missingResultResetJob?.cancel()
            }
            else -> Unit
        }
    }

    fun onHostResumed() {
        if (_uiState.value is DocumentScannerUiState.ScanningInProgress && scannerUiBackgrounded) {
            missingResultResetJob?.cancel()
            missingResultResetJob = viewModelScope.launch {
                delay(missingResultResetDelayMs)
                if (_uiState.value is DocumentScannerUiState.ScanningInProgress && scannerUiBackgrounded) {
                    savedStateHandle[KEY_SCANNING_IN_PROGRESS] = false
                    scannerUiBackgrounded = false
                    _uiState.value = DocumentScannerUiState.Idle
                }
            }
        }
    }

    fun onScannerLaunchFailed(throwable: Throwable?) {
        prepareJob?.cancel()
        prepareJob = null
        missingResultResetJob?.cancel()
        savedStateHandle[KEY_SCANNING_IN_PROGRESS] = false
        scannerUiBackgrounded = false
        drainPendingLaunchEvents()

        val message = if (throwable != null) {
            scannerClient.mapLaunchError(throwable)
        } else {
            "Unable to open the document scanner."
        }
        _uiState.value = DocumentScannerUiState.Error(message)
    }

    fun onScanActivityResult(resultCode: Int, data: Intent?) {
        missingResultResetJob?.cancel()
        scannerUiBackgrounded = false
        savedStateHandle[KEY_SCANNING_IN_PROGRESS] = false

        when (val result = scannerClient.parseActivityResult(resultCode, data)) {
            is ScannerActivityResult.Cancelled -> {
                if (_uiState.value !is DocumentScannerUiState.Saving) {
                    _uiState.value = DocumentScannerUiState.Idle
                }
            }
            is ScannerActivityResult.Error -> {
                if (_uiState.value !is DocumentScannerUiState.Saving) {
                    _uiState.value = DocumentScannerUiState.Error(result.message)
                }
            }
            is ScannerActivityResult.Success -> {
                saveScannedPdf(
                    sourceUri = result.pdfUri,
                    pageCount = result.pageCount,
                    existingStagedFile = null
                )
            }
        }
    }

    fun retrySave() {
        val state = _uiState.value
        if (state is DocumentScannerUiState.SaveFailed && state.isRecoverable && !state.requiresRescan) {
            saveScannedPdf(
                sourceUri = state.sourceUri,
                pageCount = state.pageCount,
                existingStagedFile = state.stagedFile
            )
        }
    }

    fun dismiss() {
        val currentState = _uiState.value
        if (currentState is DocumentScannerUiState.Saving) {
            return
        }
        if (currentState is DocumentScannerUiState.SaveFailed) {
            val stagedPath = currentState.stagedFile?.stagedFilePath
            clearSaveFailedSavedState()
            if (stagedPath != null) {
                viewModelScope.launch {
                    saveScannedDocumentUseCase.discardStagedScan(stagedPath)
                }
            }
        }
        savedStateHandle[KEY_SCANNING_IN_PROGRESS] = false
        scannerUiBackgrounded = false
        _shareError.value = null
        _uiState.value = DocumentScannerUiState.Idle
    }

    fun shareSavedDocument(context: Context) {
        if (shareJob?.isActive == true) {
            return
        }
        val savedState = _uiState.value as? DocumentScannerUiState.Saved
        if (savedState == null) {
            _shareError.value = ShareErrorUiState(
                message = "No saved scanned PDF is available to share.",
                reason = PdfShareFailureReason.INVALID_URI
            )
            return
        }

        val document = savedState.document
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

    private fun saveScannedPdf(
        sourceUri: Uri,
        pageCount: Int,
        existingStagedFile: StagedPdfFile?
    ) {
        val sourceUriString = sourceUri.toString()
        if (activeSourceUri == sourceUriString || completedSourceUri == sourceUriString) {
            return
        }

        activeSourceUri = sourceUriString
        _uiState.value = DocumentScannerUiState.Saving(
            sourceUri = sourceUri,
            pageCount = pageCount
        )

        viewModelScope.launch {
            try {
                when (
                    val saveResult = saveScannedDocumentUseCase(
                        sourcePdfUri = sourceUri,
                        reportedPageCount = pageCount,
                        existingStagedFile = existingStagedFile
                    )
                ) {
                    is SaveScannedPdfResult.Success -> {
                        completedSourceUri = sourceUriString
                        clearSaveFailedSavedState()
                        _uiState.value = DocumentScannerUiState.Saved(
                            document = saveResult.document,
                            mimeType = saveResult.mimeType
                        )
                    }
                    is SaveScannedPdfResult.Failure -> {
                        val failedState = DocumentScannerUiState.SaveFailed(
                            sourceUri = sourceUri,
                            pageCount = pageCount,
                            message = saveResult.message,
                            isRecoverable = saveResult.isRecoverable,
                            stagedFile = saveResult.stagedFile,
                            requiresRescan = saveResult.requiresRescan
                        )
                        persistSaveFailedState(failedState)
                        _uiState.value = failedState
                    }
                }
            } finally {
                if (activeSourceUri == sourceUriString) {
                    activeSourceUri = null
                }
            }
        }
    }

    private fun drainPendingLaunchEvents() {
        while (_launchIntentEvents.tryReceive().isSuccess) {
            // Drain stale unconsumed launch events
        }
    }

    private fun persistSaveFailedState(state: DocumentScannerUiState.SaveFailed) {
        savedStateHandle[KEY_FAILED_SOURCE_URI] = state.sourceUri.toString()
        savedStateHandle[KEY_FAILED_PAGE_COUNT] = state.pageCount
        savedStateHandle[KEY_FAILED_MESSAGE] = state.message
        savedStateHandle[KEY_FAILED_RECOVERABLE] = state.isRecoverable
        savedStateHandle[KEY_FAILED_REQUIRES_RESCAN] = state.requiresRescan
        savedStateHandle[KEY_STAGED_FILE_PATH] = state.stagedFile?.stagedFilePath
        savedStateHandle[KEY_STAGED_SIZE_BYTES] = state.stagedFile?.sizeBytes ?: 0L
        savedStateHandle[KEY_STAGED_PAGE_COUNT] = state.stagedFile?.pageCount ?: 0
    }

    private fun clearSaveFailedSavedState() {
        savedStateHandle.remove<String>(KEY_FAILED_SOURCE_URI)
        savedStateHandle.remove<Int>(KEY_FAILED_PAGE_COUNT)
        savedStateHandle.remove<String>(KEY_FAILED_MESSAGE)
        savedStateHandle.remove<Boolean>(KEY_FAILED_RECOVERABLE)
        savedStateHandle.remove<Boolean>(KEY_FAILED_REQUIRES_RESCAN)
        savedStateHandle.remove<String>(KEY_STAGED_FILE_PATH)
        savedStateHandle.remove<Long>(KEY_STAGED_SIZE_BYTES)
        savedStateHandle.remove<Int>(KEY_STAGED_PAGE_COUNT)
    }

    private fun restoreStateFromSavedStateHandle(): DocumentScannerUiState? {
        val failedMessage = savedStateHandle.get<String>(KEY_FAILED_MESSAGE)
        if (!failedMessage.isNullOrBlank()) {
            val sourceUriString = savedStateHandle.get<String>(KEY_FAILED_SOURCE_URI)
            val sourceUri = sourceUriString?.let { runCatching { it.toUri() }.getOrNull() } ?: Uri.EMPTY
            val pageCount = savedStateHandle.get<Int>(KEY_FAILED_PAGE_COUNT) ?: 1
            val recoverable = savedStateHandle.get<Boolean>(KEY_FAILED_RECOVERABLE) ?: false
            val requiresRescan = savedStateHandle.get<Boolean>(KEY_FAILED_REQUIRES_RESCAN) ?: !recoverable
            val stagedPath = savedStateHandle.get<String>(KEY_STAGED_FILE_PATH)
            val stagedSize = savedStateHandle.get<Long>(KEY_STAGED_SIZE_BYTES) ?: 0L
            val stagedPages = savedStateHandle.get<Int>(KEY_STAGED_PAGE_COUNT) ?: pageCount
            val stagedFile = if (!stagedPath.isNullOrBlank()) {
                StagedPdfFile(
                    stagedFilePath = stagedPath,
                    sizeBytes = stagedSize,
                    pageCount = stagedPages
                )
            } else {
                null
            }
            return DocumentScannerUiState.SaveFailed(
                sourceUri = sourceUri,
                pageCount = pageCount,
                message = failedMessage,
                isRecoverable = recoverable,
                stagedFile = stagedFile,
                requiresRescan = requiresRescan
            )
        }

        if (savedStateHandle.get<Boolean>(KEY_SCANNING_IN_PROGRESS) == true) {
            return DocumentScannerUiState.ScanningInProgress
        }

        return null
    }

    companion object {
        const val DEFAULT_MISSING_RESULT_RESET_DELAY_MS = 1500L

        private const val KEY_SCANNING_IN_PROGRESS = "scanner_in_progress"
        private const val KEY_COMPLETED_SOURCE_URI = "scanner_completed_source_uri"
        private const val KEY_FAILED_SOURCE_URI = "scanner_failed_source_uri"
        private const val KEY_FAILED_PAGE_COUNT = "scanner_failed_page_count"
        private const val KEY_FAILED_MESSAGE = "scanner_failed_message"
        private const val KEY_FAILED_RECOVERABLE = "scanner_failed_recoverable"
        private const val KEY_FAILED_REQUIRES_RESCAN = "scanner_failed_requires_rescan"
        private const val KEY_STAGED_FILE_PATH = "scanner_staged_file_path"
        private const val KEY_STAGED_SIZE_BYTES = "scanner_staged_size_bytes"
        private const val KEY_STAGED_PAGE_COUNT = "scanner_staged_page_count"

        fun factory(
            scannerClient: DocumentScannerClient,
            saveScannedDocumentUseCase: SaveScannedDocumentUseCase,
            sharePdfUseCase: SharePdfUseCase? = null
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(
                modelClass: Class<T>,
                extras: CreationExtras
            ): T {
                return DocumentScannerViewModel(
                    scannerClient = scannerClient,
                    saveScannedDocumentUseCase = saveScannedDocumentUseCase,
                    savedStateHandle = extras.createSavedStateHandle(),
                    sharePdfUseCase = sharePdfUseCase
                ) as T
            }

            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return DocumentScannerViewModel(
                    scannerClient = scannerClient,
                    saveScannedDocumentUseCase = saveScannedDocumentUseCase,
                    sharePdfUseCase = sharePdfUseCase
                ) as T
            }
        }
    }
}
