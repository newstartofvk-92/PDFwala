package com.example.pdfwala.presentation.scanner

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.example.pdfwala.data.FakePdfRepository
import com.example.pdfwala.data.scanner.DocumentScannerClient
import com.example.pdfwala.data.scanner.ScannerActivityResult
import com.example.pdfwala.data.scanner.ScannerPrepareResult
import com.example.pdfwala.data.storage.InsufficientStorageException
import com.example.pdfwala.data.storage.ScannedPdfStore
import com.example.pdfwala.data.storage.SourcePdfUnreadableException
import com.example.pdfwala.data.storage.StagedPdfFile
import com.example.pdfwala.data.storage.StoredPdfFile
import com.example.pdfwala.domain.model.PdfDocument
import com.example.pdfwala.domain.repository.PdfRepository
import com.example.pdfwala.domain.usecase.SaveScannedDocumentUseCase
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

private class FakeDocumentScannerClient : DocumentScannerClient {
    var prepareCallCount = 0
    var prepareDeferred: CompletableDeferred<ScannerPrepareResult>? = null
    var nextPrepareResult: ScannerPrepareResult? = null
    var nextActivityResult: ScannerActivityResult = ScannerActivityResult.Cancelled

    override suspend fun prepareScanIntent(activity: Activity): ScannerPrepareResult {
        prepareCallCount++
        prepareDeferred?.let { return it.await() }
        return nextPrepareResult ?: ScannerPrepareResult.Unavailable("Not configured")
    }

    override fun parseActivityResult(resultCode: Int, data: Intent?): ScannerActivityResult {
        return nextActivityResult
    }

    override fun mapLaunchError(throwable: Throwable): String {
        return "Unable to start scanner"
    }
}

private class ControllablePdfStore : ScannedPdfStore {
    var shouldFailStorageOnStage = false
    var shouldFailSourceUnreadable = false
    var stageCalls = 0
    var promoteCalls = 0
    val stagedFiles = linkedSetOf<String>()
    val deletedStagedPaths = mutableListOf<String>()

    override suspend fun stageScannedPdf(sourceUri: Uri, reportedPageCount: Int?): StagedPdfFile {
        stageCalls++
        if (shouldFailSourceUnreadable) {
            throw SourcePdfUnreadableException("Permission expired")
        }
        if (shouldFailStorageOnStage) {
            throw InsufficientStorageException("Not enough storage space.")
        }
        val path = "/app/files/scanned_staging/stage_$stageCalls.pdf"
        stagedFiles += path
        return StagedPdfFile(
            stagedFilePath = path,
            sizeBytes = 2048L,
            pageCount = reportedPageCount ?: 2
        )
    }

    override suspend fun promoteStagedToDurable(
        stagedFile: StagedPdfFile,
        desiredFilename: String?,
        existingFilenameCheck: (String) -> Boolean
    ): StoredPdfFile {
        promoteCalls++
        return StoredPdfFile(
            contentUri = "content://in.niyammitra.pdfwala.fileprovider/scanned_pdfs/Scan_test.pdf",
            filename = "Scan_test.pdf",
            sizeBytes = stagedFile.sizeBytes,
            lastModifiedMillis = 1000L,
            pageCount = stagedFile.pageCount
        )
    }

    override suspend fun rollbackDurableToStaging(contentUri: String, stagedFilePath: String): Boolean {
        stagedFiles += stagedFilePath
        return true
    }

    override suspend fun existsStagedFile(stagedFilePath: String): Boolean = stagedFilePath in stagedFiles

    override suspend fun deleteStagedFile(stagedFilePath: String) {
        stagedFiles.remove(stagedFilePath)
        deletedStagedPaths += stagedFilePath
    }

    override suspend fun pruneAbandonedStagingFiles(keepStagedFilePath: String?, maxAgeMillis: Long) = Unit

    override suspend fun copyToDurableStorage(
        sourceUri: Uri,
        desiredFilename: String?,
        reportedPageCount: Int?,
        existingFilenameCheck: (String) -> Boolean
    ): StoredPdfFile {
        val staged = stageScannedPdf(sourceUri, reportedPageCount)
        return promoteStagedToDurable(staged, desiredFilename, existingFilenameCheck)
    }

    override suspend fun deleteDurableCopy(contentUri: String) = Unit
    override suspend fun cleanupTemporaryUri(sourceUri: Uri) = Unit
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class DocumentScannerViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var context: Context
    private lateinit var activity: Activity
    private lateinit var fakeScannerClient: FakeDocumentScannerClient
    private lateinit var fakeStore: ControllablePdfStore
    private lateinit var fakeRepository: FakePdfRepository
    private lateinit var viewModel: DocumentScannerViewModel
    private var shouldFailRepoRegistration = false

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
        activity = Robolectric.buildActivity(Activity::class.java).create().get()
        fakeScannerClient = FakeDocumentScannerClient()
        fakeStore = ControllablePdfStore()
        fakeRepository = FakePdfRepository()
        shouldFailRepoRegistration = false
        viewModel = createViewModel()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun createViewModel(
        savedStateHandle: SavedStateHandle = SavedStateHandle(),
        missingResultResetDelayMs: Long = 1500L
    ): DocumentScannerViewModel {
        val wrappedRepo = object : PdfRepository by fakeRepository {
            override suspend fun registerDocument(document: PdfDocument): PdfDocument {
                if (shouldFailRepoRegistration) {
                    throw IllegalStateException("Simulated Room write error")
                }
                return fakeRepository.registerDocument(document)
            }
        }
        return DocumentScannerViewModel(
            scannerClient = fakeScannerClient,
            saveScannedDocumentUseCase = SaveScannedDocumentUseCase(fakeStore, wrappedRepo),
            savedStateHandle = savedStateHandle,
            missingResultResetDelayMs = missingResultResetDelayMs
        )
    }

    private fun dummyIntentSender(): IntentSender {
        return PendingIntent.getActivity(
            context,
            0,
            Intent(context, Activity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        ).intentSender
    }

    @Test
    fun requestScan_duplicateCallsWhilePreparingOrScanning_areIgnored() = runTest {
        val gate = CompletableDeferred<ScannerPrepareResult>()
        fakeScannerClient.prepareDeferred = gate

        val emittedEvents = mutableListOf<IntentSender>()
        val collectorJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.launchIntentEvents.collect { emittedEvents += it }
        }

        viewModel.requestScan(activity)
        assertTrue(viewModel.uiState.value is DocumentScannerUiState.PreparingScanner)
        testDispatcher.scheduler.runCurrent()

        // Second tap while preparing must be ignored
        viewModel.requestScan(activity)
        testDispatcher.scheduler.runCurrent()
        assertEquals(1, fakeScannerClient.prepareCallCount)

        gate.complete(ScannerPrepareResult.Ready(dummyIntentSender()))
        testDispatcher.scheduler.advanceUntilIdle()

        assertTrue(viewModel.uiState.value is DocumentScannerUiState.ScanningInProgress)
        assertEquals(1, emittedEvents.size)

        // Third tap while scanning is active must be ignored
        viewModel.requestScan(activity)
        assertEquals(1, fakeScannerClient.prepareCallCount)

        collectorJob.cancel()
    }

    @Test
    fun requestScan_nullActivity_setsErrorState() = runTest {
        viewModel.requestScan(null)
        assertTrue(viewModel.uiState.value is DocumentScannerUiState.Error)
    }

    @Test
    fun onHostStopped_nonConfigChangeWhilePreparing_cancelsAndDrainsDelayedLaunch() = runTest {
        val gate = CompletableDeferred<ScannerPrepareResult>()
        fakeScannerClient.prepareDeferred = gate

        viewModel.requestScan(activity)
        testDispatcher.scheduler.runCurrent()
        assertTrue(viewModel.uiState.value is DocumentScannerUiState.PreparingScanner)

        // User navigates away from Home before ML Kit returns IntentSender
        viewModel.onHostStopped(isChangingConfigurations = false)
        assertEquals(DocumentScannerUiState.Idle, viewModel.uiState.value)

        // Even if preparation had completed, no buffered launch event may remain
        gate.complete(ScannerPrepareResult.Ready(dummyIntentSender()))
        testDispatcher.scheduler.advanceUntilIdle()

        val collected = mutableListOf<IntentSender>()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.launchIntentEvents.collect { collected += it }
        }
        testDispatcher.scheduler.runCurrent()
        assertTrue(collected.isEmpty())
        assertEquals(DocumentScannerUiState.Idle, viewModel.uiState.value)
        job.cancel()
    }

    @Test
    fun onHostStopped_configChange_preservesPreparationAndLaunchEvent() = runTest {
        val gate = CompletableDeferred<ScannerPrepareResult>()
        fakeScannerClient.prepareDeferred = gate

        viewModel.requestScan(activity)
        testDispatcher.scheduler.runCurrent()

        viewModel.onHostStopped(isChangingConfigurations = true)
        assertTrue(viewModel.uiState.value is DocumentScannerUiState.PreparingScanner)

        gate.complete(ScannerPrepareResult.Ready(dummyIntentSender()))
        testDispatcher.scheduler.advanceUntilIdle()

        val collected = mutableListOf<IntentSender>()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.launchIntentEvents.collect { collected += it }
        }
        testDispatcher.scheduler.runCurrent()
        assertEquals(1, collected.size)
        assertTrue(viewModel.uiState.value is DocumentScannerUiState.ScanningInProgress)
        job.cancel()
    }

    @Test
    fun onHostResumed_missingActivityResult_resetsScanningInProgressToIdle() = runTest {
        val vm = createViewModel(missingResultResetDelayMs = 500L)
        fakeScannerClient.nextPrepareResult = ScannerPrepareResult.Ready(dummyIntentSender())
        vm.requestScan(activity)
        testDispatcher.scheduler.advanceUntilIdle()
        assertTrue(vm.uiState.value is DocumentScannerUiState.ScanningInProgress)

        vm.onHostStopped(isChangingConfigurations = false)
        vm.onHostResumed()
        testDispatcher.scheduler.advanceTimeBy(600L)
        testDispatcher.scheduler.runCurrent()

        assertEquals(DocumentScannerUiState.Idle, vm.uiState.value)
    }

    @Test
    fun onHostResumed_followedByActivityResult_cancelsTimeoutAndSavesResult() = runTest {
        val vm = createViewModel(missingResultResetDelayMs = 500L)
        fakeScannerClient.nextPrepareResult = ScannerPrepareResult.Ready(dummyIntentSender())
        vm.requestScan(activity)
        testDispatcher.scheduler.advanceUntilIdle()

        vm.onHostStopped(isChangingConfigurations = false)
        vm.onHostResumed()

        val scannedUri = Uri.parse("content://mlkit/delayed_result.pdf")
        fakeScannerClient.nextActivityResult = ScannerActivityResult.Success(scannedUri, 2)
        vm.onScanActivityResult(Activity.RESULT_OK, Intent())
        testDispatcher.scheduler.advanceUntilIdle()

        assertTrue(vm.uiState.value is DocumentScannerUiState.Saved)
    }

    @Test
    fun onScanActivityResult_cancelled_returnsToIdleWithoutError() = runTest {
        fakeScannerClient.nextPrepareResult = ScannerPrepareResult.Ready(dummyIntentSender())
        viewModel.requestScan(activity)
        testDispatcher.scheduler.advanceUntilIdle()

        fakeScannerClient.nextActivityResult = ScannerActivityResult.Cancelled
        viewModel.onScanActivityResult(Activity.RESULT_CANCELED, null)

        assertEquals(DocumentScannerUiState.Idle, viewModel.uiState.value)
    }

    @Test
    fun onScanActivityResult_success_persistsDocumentAndPreventsDuplicateImport() = runTest {
        val scannedUri = Uri.parse("content://mlkit/scan_1.pdf")
        fakeScannerClient.nextActivityResult = ScannerActivityResult.Success(scannedUri, 3)

        viewModel.onScanActivityResult(Activity.RESULT_OK, Intent())
        testDispatcher.scheduler.advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state is DocumentScannerUiState.Saved)
        val saved = state as DocumentScannerUiState.Saved
        assertEquals("Scan_test.pdf", saved.document.filename)
        assertEquals(3, saved.document.pageCount)
        assertEquals(1, saved.document.lastReadingPage)
        assertEquals(1, fakeRepository.getAllDocuments().first().size)

        // Duplicate delivery of the exact same scanned URI does not import again
        viewModel.onScanActivityResult(Activity.RESULT_OK, Intent())
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(1, fakeStore.stageCalls)
    }

    @Test
    fun sourceUriUnreadable_showsRescanInstructionWithoutEndlessRetry() = runTest {
        fakeStore.shouldFailSourceUnreadable = true
        fakeScannerClient.nextActivityResult = ScannerActivityResult.Success(
            Uri.parse("content://mlkit/expired.pdf"),
            2
        )

        viewModel.onScanActivityResult(Activity.RESULT_OK, Intent())
        testDispatcher.scheduler.advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state is DocumentScannerUiState.SaveFailed)
        val failed = state as DocumentScannerUiState.SaveFailed
        assertFalse(failed.isRecoverable)
        assertTrue(failed.requiresRescan)

        // Calling retrySave when requiresRescan=true must be a no-op
        viewModel.retrySave()
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(1, fakeStore.stageCalls)
    }

    @Test
    fun saveFailure_retainsStagingAcrossActivityRecreationAndRetrySucceeds() = runTest {
        val sharedHandle = SavedStateHandle()
        val vmBeforeRecreation = createViewModel(savedStateHandle = sharedHandle)
        val scannedUri = Uri.parse("content://mlkit/scan_recreate.pdf")
        fakeScannerClient.nextActivityResult = ScannerActivityResult.Success(scannedUri, 2)
        shouldFailRepoRegistration = true

        vmBeforeRecreation.onScanActivityResult(Activity.RESULT_OK, Intent())
        testDispatcher.scheduler.advanceUntilIdle()

        val failedBefore = vmBeforeRecreation.uiState.value as DocumentScannerUiState.SaveFailed
        assertTrue(failedBefore.isRecoverable)
        assertFalse(failedBefore.requiresRescan)
        assertNotNull(failedBefore.stagedFile)
        assertEquals(0, fakeRepository.getAllDocuments().first().size)

        // Simulate Activity recreation / process death AND original ML Kit URI expiring
        fakeStore.shouldFailSourceUnreadable = true
        shouldFailRepoRegistration = false
        val vmAfterRecreation = createViewModel(savedStateHandle = sharedHandle)
        testDispatcher.scheduler.advanceUntilIdle()

        val restored = vmAfterRecreation.uiState.value
        assertTrue(restored is DocumentScannerUiState.SaveFailed)
        assertTrue((restored as DocumentScannerUiState.SaveFailed).isRecoverable)

        vmAfterRecreation.retrySave()
        vmAfterRecreation.retrySave() // duplicate retry while saving must be ignored
        testDispatcher.scheduler.advanceUntilIdle()

        assertTrue(vmAfterRecreation.uiState.value is DocumentScannerUiState.Saved)
        assertEquals(1, fakeRepository.getAllDocuments().first().size)
        assertEquals(1, fakeStore.stageCalls)
    }

    @Test
    fun dismiss_onSaveFailed_cleansUpAbandonedStagedFile() = runTest {
        val scannedUri = Uri.parse("content://mlkit/scan_discard.pdf")
        fakeScannerClient.nextActivityResult = ScannerActivityResult.Success(scannedUri, 2)
        shouldFailRepoRegistration = true

        viewModel.onScanActivityResult(Activity.RESULT_OK, Intent())
        testDispatcher.scheduler.advanceUntilIdle()

        val failed = viewModel.uiState.value as DocumentScannerUiState.SaveFailed
        val stagedPath = failed.stagedFile!!.stagedFilePath
        assertTrue(fakeStore.existsStagedFile(stagedPath))

        viewModel.dismiss()
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(DocumentScannerUiState.Idle, viewModel.uiState.value)
        assertFalse(fakeStore.existsStagedFile(stagedPath))
    }
}
