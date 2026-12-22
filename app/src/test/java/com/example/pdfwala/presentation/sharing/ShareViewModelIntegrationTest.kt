package com.example.pdfwala.presentation.sharing

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.IntentCompat
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.example.pdfwala.data.FakePdfRepository
import com.example.pdfwala.data.scanner.DocumentScannerClient
import com.example.pdfwala.data.scanner.ScannerActivityResult
import com.example.pdfwala.data.scanner.ScannerPrepareResult
import com.example.pdfwala.data.sharing.AndroidPdfShareGateway
import com.example.pdfwala.data.sharing.PdfShareFailureReason
import com.example.pdfwala.data.sharing.PdfShareGateway
import com.example.pdfwala.data.sharing.PdfShareResolution
import com.example.pdfwala.data.storage.ScannedPdfStore
import com.example.pdfwala.data.storage.StagedPdfFile
import com.example.pdfwala.data.storage.StoredPdfFile
import com.example.pdfwala.domain.model.PdfDocument
import com.example.pdfwala.domain.usecase.SaveReadingPageUseCase
import com.example.pdfwala.domain.usecase.SaveScannedDocumentUseCase
import com.example.pdfwala.domain.usecase.SharePdfUseCase
import com.example.pdfwala.presentation.common.ShareLaunchOutcome
import com.example.pdfwala.presentation.home.HomeViewModel
import com.example.pdfwala.presentation.reader.FakeOpenPdfReaderUseCase
import com.example.pdfwala.presentation.reader.ReaderUiState
import com.example.pdfwala.presentation.reader.ReaderViewModel
import com.example.pdfwala.presentation.scanner.DocumentScannerUiState
import com.example.pdfwala.presentation.scanner.DocumentScannerViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

private class RecordingShareGateway : PdfShareGateway {
    val requests = mutableListOf<Pair<String, String>>()
    var nextResolution: ((String, String) -> PdfShareResolution)? = null

    override suspend fun prepareShare(documentUri: String, filename: String): PdfShareResolution {
        requests += documentUri to filename
        return nextResolution?.invoke(documentUri, filename) ?: PdfShareResolution.Ready(
            shareUri = Uri.parse(documentUri),
            filename = filename,
            chooserIntent = AndroidPdfShareGateway.buildShareChooserIntent(
                shareUri = Uri.parse(documentUri),
                filename = filename
            )
        )
    }
}

private class StubScannerClient(
    private val scanResult: ScannerActivityResult
) : DocumentScannerClient {
    override suspend fun prepareScanIntent(activity: Activity): ScannerPrepareResult {
        return ScannerPrepareResult.Unavailable("unused")
    }

    override fun parseActivityResult(resultCode: Int, data: Intent?): ScannerActivityResult = scanResult

    override fun mapLaunchError(throwable: Throwable): String = "Launch failed"
}

private class StubScannedPdfStore(
    private val durableUri: String,
    private val durableFilename: String
) : ScannedPdfStore {
    override suspend fun stageScannedPdf(sourceUri: Uri, reportedPageCount: Int?): StagedPdfFile {
        return StagedPdfFile(
            stagedFilePath = "/app/files/scanned_staging/tmp.pdf",
            sizeBytes = 4096L,
            pageCount = reportedPageCount ?: 2
        )
    }

    override suspend fun promoteStagedToDurable(
        stagedFile: StagedPdfFile,
        desiredFilename: String?,
        existingFilenameCheck: (String) -> Boolean
    ): StoredPdfFile {
        return StoredPdfFile(
            contentUri = durableUri,
            filename = durableFilename,
            sizeBytes = stagedFile.sizeBytes,
            lastModifiedMillis = 2000L,
            pageCount = stagedFile.pageCount
        )
    }

    override suspend fun rollbackDurableToStaging(contentUri: String, stagedFilePath: String): Boolean = true
    override suspend fun existsStagedFile(stagedFilePath: String): Boolean = false
    override suspend fun deleteStagedFile(stagedFilePath: String) = Unit
    override suspend fun pruneAbandonedStagingFiles(keepStagedFilePath: String?, maxAgeMillis: Long) = Unit
    override suspend fun copyToDurableStorage(
        sourceUri: Uri,
        desiredFilename: String?,
        reportedPageCount: Int?,
        existingFilenameCheck: (String) -> Boolean
    ): StoredPdfFile = promoteStagedToDurable(
        stageScannedPdf(sourceUri, reportedPageCount),
        desiredFilename,
        existingFilenameCheck
    )

    override suspend fun deleteDurableCopy(contentUri: String) = Unit
    override suspend fun cleanupTemporaryUri(sourceUri: Uri) = Unit
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ShareViewModelIntegrationTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var context: Context
    private lateinit var fakeRepository: FakePdfRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
        fakeRepository = FakePdfRepository()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun readerViewModel_shareCurrentDocument_emitsChooserWithoutDisruptingReadingPage() = runTest {
        var nowMs = 1_000L
        val gateway = RecordingShareGateway()
        val shareUseCase = SharePdfUseCase(gateway, clockMs = { nowMs })
        val readerViewModel = ReaderViewModel(
            openPdfReaderUseCase = FakeOpenPdfReaderUseCase(fakeRepository),
            saveReadingPageUseCase = SaveReadingPageUseCase(fakeRepository),
            applicationScope = CoroutineScope(testDispatcher),
            sharePdfUseCase = shareUseCase
        )
        val emittedIntents = mutableListOf<Intent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            readerViewModel.uiState.collect {}
        }
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            readerViewModel.shareLaunchEvents.collect { emittedIntents += it }
        }

        val docUri = "content://com.android.providers.downloads.documents/document/42"
        fakeRepository.importSinglePdf(Uri.parse(docUri))
        readerViewModel.openDocument(context, docUri)
        advanceUntilIdle()
        readerViewModel.onPageVisible(12)
        advanceUntilIdle()

        readerViewModel.shareCurrentDocument(context)
        advanceUntilIdle()

        assertEquals(1, emittedIntents.size)
        val targetIntent = IntentCompat.getParcelableExtra(emittedIntents.first(), Intent.EXTRA_INTENT, Intent::class.java)!!
        assertEquals(Intent.ACTION_SEND, targetIntent.action)
        assertEquals("application/pdf", targetIntent.type)
        assertEquals(Uri.parse(docUri), IntentCompat.getParcelableExtra(targetIntent, Intent.EXTRA_STREAM, Uri::class.java))
        assertTrue((targetIntent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)

        // Rapid second tap suppressed; reading state preserved
        nowMs += 200L
        readerViewModel.shareCurrentDocument(context)
        advanceUntilIdle()
        assertEquals(1, emittedIntents.size)
        assertEquals(12, (readerViewModel.uiState.value as ReaderUiState.Ready).currentPage)
        assertNull(readerViewModel.shareError.value)
    }

    @Test
    fun readerViewModel_shareErrorAndLaunchFailure_exposeRecoveryAndResetGuard() = runTest {
        val nowMs = 1_000L
        val gateway = RecordingShareGateway().apply {
            nextResolution = { _, _ ->
                PdfShareResolution.Error(
                    message = "Permission revoked",
                    reason = PdfShareFailureReason.PERMISSION_REVOKED,
                    canReselectDocument = true
                )
            }
        }
        val shareUseCase = SharePdfUseCase(gateway, clockMs = { nowMs })
        val readerViewModel = ReaderViewModel(
            openPdfReaderUseCase = FakeOpenPdfReaderUseCase(fakeRepository),
            saveReadingPageUseCase = SaveReadingPageUseCase(fakeRepository),
            applicationScope = CoroutineScope(testDispatcher),
            sharePdfUseCase = shareUseCase
        )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            readerViewModel.uiState.collect {}
        }

        val docUri = "content://saf/doc.pdf"
        fakeRepository.importSinglePdf(Uri.parse(docUri))
        readerViewModel.openDocument(context, docUri)
        advanceUntilIdle()

        readerViewModel.shareCurrentDocument(context)
        advanceUntilIdle()

        val error = readerViewModel.shareError.value
        assertNotNull(error)
        assertEquals(PdfShareFailureReason.PERMISSION_REVOKED, error!!.reason)
        assertTrue(error.canReselectDocument)

        readerViewModel.dismissShareError()
        assertNull(readerViewModel.shareError.value)

        // Launch failure resets guard and surfaces error
        gateway.nextResolution = null
        readerViewModel.shareCurrentDocument(context)
        advanceUntilIdle()
        readerViewModel.onShareLaunchOutcome(
            ShareLaunchOutcome.Failed(
                message = "No share target",
                reason = PdfShareFailureReason.NO_SHARE_TARGET
            )
        )
        assertEquals(PdfShareFailureReason.NO_SHARE_TARGET, readerViewModel.shareError.value?.reason)
        assertFalse(readerViewModel.shareError.value!!.canReselectDocument)

        // Immediate retry succeeds after resetLaunchGuard
        readerViewModel.dismissShareError()
        readerViewModel.shareCurrentDocument(context)
        advanceUntilIdle()
        assertEquals(3, gateway.requests.size)
    }

    @Test
    fun homeViewModel_shareDocument_sharesFromLibraryOrRecentWithoutOpeningReader() = runTest {
        val gateway = RecordingShareGateway()
        val shareUseCase = SharePdfUseCase(gateway, clockMs = { 5_000L })
        val homeViewModel = HomeViewModel(fakeRepository, sharePdfUseCase = shareUseCase)
        val emittedIntents = mutableListOf<Intent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            homeViewModel.uiState.collect {}
        }
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            homeViewModel.shareLaunchEvents.collect { emittedIntents += it }
        }

        val libraryDoc = PdfDocument(
            uri = "content://saf/library_only.pdf",
            filename = "library_only.pdf",
            size = 1024L,
            lastModified = 1000L,
            dateAdded = 1000L,
            lastOpenedTimestamp = 0L
        )
        fakeRepository.registerDocument(libraryDoc)
        advanceUntilIdle()

        homeViewModel.shareDocument(context, libraryDoc)
        advanceUntilIdle()

        assertEquals(1, emittedIntents.size)
        assertEquals(listOf(libraryDoc.uri to libraryDoc.filename), gateway.requests)
        // Must not have marked the document as opened or added it to Recent Documents
        assertTrue(fakeRepository.getRecentDocuments().first().isEmpty())
    }

    @Test
    fun homeViewModel_revokedSafDocument_surfacesReselectableShareError() = runTest {
        val gateway = RecordingShareGateway().apply {
            nextResolution = { _, _ ->
                PdfShareResolution.Error(
                    message = "Permission to access \"missing.pdf\" was revoked",
                    reason = PdfShareFailureReason.PERMISSION_REVOKED,
                    canReselectDocument = true
                )
            }
        }
        val homeViewModel = HomeViewModel(fakeRepository, sharePdfUseCase = SharePdfUseCase(gateway))
        val doc = PdfDocument(
            uri = "content://saf/missing.pdf",
            filename = "missing.pdf",
            size = 512L,
            lastModified = 1000L,
            dateAdded = 1000L
        )

        homeViewModel.shareDocument(context, doc)
        advanceUntilIdle()

        val shareError = homeViewModel.shareError.value
        assertNotNull(shareError)
        assertEquals(PdfShareFailureReason.PERMISSION_REVOKED, shareError!!.reason)
        assertTrue(shareError.canReselectDocument)
    }

    @Test
    fun scannerViewModel_shareSavedDocument_sharesDurableFileProviderUriAndPreservesSavedState() = runTest {
        val tempScannerUri = Uri.parse("content://com.google.android.gms.mlkit/temp/scan_tmp.pdf")
        val durableUri = "content://in.niyammitra.pdfwala.fileprovider/scanned_pdfs/Scan_durable.pdf"
        val gateway = RecordingShareGateway()
        val scannerViewModel = DocumentScannerViewModel(
            scannerClient = StubScannerClient(
                ScannerActivityResult.Success(pdfUri = tempScannerUri, pageCount = 3)
            ),
            saveScannedDocumentUseCase = SaveScannedDocumentUseCase(
                scannedPdfStore = StubScannedPdfStore(durableUri, "Scan_durable.pdf"),
                pdfRepository = fakeRepository
            ),
            savedStateHandle = SavedStateHandle(),
            sharePdfUseCase = SharePdfUseCase(gateway, clockMs = { 2_000L })
        )
        val emittedIntents = mutableListOf<Intent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            scannerViewModel.shareLaunchEvents.collect { emittedIntents += it }
        }

        scannerViewModel.onScanActivityResult(Activity.RESULT_OK, Intent())
        advanceUntilIdle()

        val savedState = scannerViewModel.uiState.value
        assertTrue(savedState is DocumentScannerUiState.Saved)
        assertEquals(durableUri, (savedState as DocumentScannerUiState.Saved).document.uri)

        scannerViewModel.shareSavedDocument(context)
        advanceUntilIdle()

        assertEquals(1, emittedIntents.size)
        // Must share the durable FileProvider URI, NOT the temporary ML Kit scanner URI
        assertEquals(listOf(durableUri to "Scan_durable.pdf"), gateway.requests)
        // Dismissing the Sharesheet must keep the Saved state & library entry available
        assertTrue(scannerViewModel.uiState.value is DocumentScannerUiState.Saved)
        assertNotNull(fakeRepository.getDocumentMetadata(durableUri))
    }
}
