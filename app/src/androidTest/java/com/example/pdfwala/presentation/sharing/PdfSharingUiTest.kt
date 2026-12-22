package com.example.pdfwala.presentation.sharing

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.filterToOne
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.SavedStateHandle
import com.example.pdfwala.data.scanner.DocumentScannerClient
import com.example.pdfwala.data.scanner.ScannerActivityResult
import com.example.pdfwala.data.scanner.ScannerPrepareResult
import com.example.pdfwala.data.sharing.PdfShareFailureReason
import com.example.pdfwala.data.sharing.PdfShareGateway
import com.example.pdfwala.data.sharing.PdfShareResolution
import com.example.pdfwala.data.storage.ScannedPdfStore
import com.example.pdfwala.data.storage.StagedPdfFile
import com.example.pdfwala.data.storage.StoredPdfFile
import com.example.pdfwala.domain.model.PdfDocument
import com.example.pdfwala.domain.model.PdfFolder
import com.example.pdfwala.domain.model.ThemeMode
import com.example.pdfwala.domain.repository.PdfRepository
import com.example.pdfwala.domain.usecase.SaveScannedDocumentUseCase
import com.example.pdfwala.domain.usecase.SharePdfResult
import com.example.pdfwala.domain.usecase.SharePdfUseCase
import com.example.pdfwala.presentation.common.PDFwalaTopBar
import com.example.pdfwala.presentation.common.PdfShareErrorDialog
import com.example.pdfwala.presentation.common.ShareErrorUiState
import com.example.pdfwala.presentation.home.HomeScreen
import com.example.pdfwala.presentation.home.HomeViewModel
import com.example.pdfwala.presentation.scanner.DocumentScannerHost
import com.example.pdfwala.presentation.scanner.DocumentScannerViewModel
import com.example.pdfwala.ui.theme.PDFwalaTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

private class UiTestPdfRepository(
    initialDocs: List<PdfDocument>,
    private val recentDocumentsOverride: List<PdfDocument>? = null
) : PdfRepository {
    private val docs = MutableStateFlow(initialDocs)
    override fun getAllDocuments(): Flow<List<PdfDocument>> = docs
    override fun getRecentDocuments(limit: Int): Flow<List<PdfDocument>> =
        recentDocumentsOverride?.let { flowOf(it.take(limit)) } ?: docs.map { list ->
            list.filter { it.lastOpenedTimestamp > 0L }
                .sortedByDescending { it.lastOpenedTimestamp }
                .take(limit)
        }
    override fun getSavedFolders(): Flow<List<PdfFolder>> = flowOf(emptyList())
    override fun searchDocuments(query: String): Flow<List<PdfDocument>> = docs
    override suspend fun importSinglePdf(uri: Uri): PdfDocument? = null
    override suspend fun registerDocument(document: PdfDocument): PdfDocument {
        docs.value = docs.value + document
        return document
    }
    override fun scanFolder(treeUri: Uri): Flow<Pair<Int, String>> = flowOf()
    override suspend fun rescanSavedFolder(folderUri: Uri): Int = 0
    override suspend fun getDocumentMetadata(uri: String): PdfDocument? = docs.value.firstOrNull { it.uri == uri }
    override suspend fun markDocumentOpened(uri: String, timestamp: Long) = Unit
    override suspend fun openDocument(uri: String): PdfDocument? = null
    override suspend fun updateReadingPage(uri: String, page: Int) = Unit
    override suspend fun updatePageCount(uri: String, pageCount: Int) = Unit
    override suspend fun removeFolder(folderUri: String) = Unit
}

private class RecordingShareUseCase(
    private val nextResult: (String, String) -> SharePdfResult = { _, _ -> SharePdfResult.DuplicateSuppressed }
) : SharePdfUseCase(
    shareGateway = object : PdfShareGateway {
        override suspend fun prepareShare(documentUri: String, filename: String): PdfShareResolution {
            return PdfShareResolution.Error("unused", PdfShareFailureReason.UNAVAILABLE)
        }
    }
) {
    val calls = mutableListOf<Pair<String, String>>()

    override suspend fun invoke(documentUri: String, filename: String): SharePdfResult {
        calls += documentUri to filename
        return nextResult(documentUri, filename)
    }
}

private class UiStubScannerClient(
    private val sourceUri: Uri
) : DocumentScannerClient {
    override suspend fun prepareScanIntent(activity: Activity): ScannerPrepareResult =
        ScannerPrepareResult.Unavailable("unused")
    override fun parseActivityResult(resultCode: Int, data: Intent?): ScannerActivityResult =
        ScannerActivityResult.Success(sourceUri, pageCount = 2)
    override fun mapLaunchError(throwable: Throwable): String = "error"
}

private class UiStubScannedPdfStore(
    private val durableUri: String,
    private val durableFilename: String
) : ScannedPdfStore {
    override suspend fun stageScannedPdf(sourceUri: Uri, reportedPageCount: Int?): StagedPdfFile =
        StagedPdfFile("/tmp/staged.pdf", 2048L, reportedPageCount ?: 2)

    override suspend fun promoteStagedToDurable(
        stagedFile: StagedPdfFile,
        desiredFilename: String?,
        existingFilenameCheck: (String) -> Boolean
    ): StoredPdfFile = StoredPdfFile(
        contentUri = durableUri,
        filename = durableFilename,
        sizeBytes = stagedFile.sizeBytes,
        lastModifiedMillis = 1000L,
        pageCount = stagedFile.pageCount
    )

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

class PdfSharingUiTest {

    @OptIn(ExperimentalTestApi::class)
    private fun displayedOverflowAction(filename: String): SemanticsNodeInteraction {
        val description = "More options for $filename"

        composeRule.waitUntilAtLeastOneExists(
            matcher = hasContentDescription(description),
            timeoutMillis = 5_000
        )

        return composeRule.onNodeWithContentDescription(description)
            .assertIsDisplayed()
    }

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun homeScreenOverflowMenu_sharesFromRecentAndLibraryWithoutOpeningReader() {
        val recentDoc = PdfDocument(
            uri = "content://saf/recent_doc.pdf",
            filename = "recent_doc.pdf",
            size = 1024L,
            lastModified = 2000L,
            dateAdded = 2000L,
            lastOpenedTimestamp = 5000L
        )
        val libraryDoc = PdfDocument(
            uri = "content://saf/library_doc.pdf",
            filename = "library_doc.pdf",
            size = 2048L,
            lastModified = 1000L,
            dateAdded = 1000L,
            lastOpenedTimestamp = 0L
        )
        val shareUseCase = RecordingShareUseCase()
        val homeViewModel = HomeViewModel(
            pdfRepository = UiTestPdfRepository(
                initialDocs = listOf(libraryDoc),
                recentDocumentsOverride = listOf(recentDoc)
            ),
            sharePdfUseCase = shareUseCase
        )
        var readerNavigations = 0

        composeRule.setContent {
            PDFwalaTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                HomeScreen(
                    viewModel = homeViewModel,
                    onNavigateToSettings = {},
                    onNavigateToReader = { readerNavigations++ }
                )
            }
        }

        composeRule.waitForIdle()

        // The fixture exposes this document only in Recent Documents, giving its overflow action a unique description.
        displayedOverflowAction(recentDoc.filename).performClick()
        composeRule.onNodeWithText("Share PDF").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        assertEquals(listOf(recentDoc.uri to recentDoc.filename), shareUseCase.calls)
        assertEquals(0, readerNavigations)

        // Library-only document overflow menu
        composeRule.onNodeWithContentDescription("More options for library_doc.pdf")
            .assertIsDisplayed()
            .performClick()
        composeRule.onNodeWithText("Document info").assertIsDisplayed()
        composeRule.onNodeWithText("Share PDF").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        assertEquals(
            listOf(
                recentDoc.uri to recentDoc.filename,
                libraryDoc.uri to libraryDoc.filename
            ),
            shareUseCase.calls
        )
        assertEquals(0, readerNavigations)
    }

    @Test
    fun homeScreen_revokedSafError_displaysShareErrorDialogWithRecoveryButton() {
        val revokedDoc = PdfDocument(
            uri = "content://saf/revoked.pdf",
            filename = "revoked.pdf",
            size = 1024L,
            lastModified = 1000L,
            dateAdded = 1000L
        )
        val shareUseCase = RecordingShareUseCase { _, _ ->
            SharePdfResult.Error(
                message = "Permission to access \"revoked.pdf\" was revoked.",
                reason = PdfShareFailureReason.PERMISSION_REVOKED,
                canReselectDocument = true
            )
        }
        val homeViewModel = HomeViewModel(
            pdfRepository = UiTestPdfRepository(listOf(revokedDoc)),
            sharePdfUseCase = shareUseCase
        )

        composeRule.setContent {
            PDFwalaTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                HomeScreen(
                    viewModel = homeViewModel,
                    onNavigateToSettings = {},
                    onNavigateToReader = {}
                )
            }
        }

        displayedOverflowAction(revokedDoc.filename).performClick()
        composeRule.onNodeWithText("Share PDF").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Unable to Share PDF").assertIsDisplayed()
        composeRule.onNodeWithText("Permission to access \"revoked.pdf\" was revoked.").assertIsDisplayed()
        composeRule.onAllNodesWithText("Select PDF")
            .filterToOne(hasAnyAncestor(isDialog()))
            .assertIsDisplayed()
        composeRule.onNodeWithText("Close").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Unable to Share PDF").assertDoesNotExist()
    }

    @Test
    fun documentScannerHost_savedDialogShareButton_sharesDurableUriAndStaysOpen() {
        val tempScannerUri = Uri.parse("content://com.google.android.gms.mlkit/temp/scanner_tmp.pdf")
        val durableUri = "content://in.niyammitra.pdfwala.fileprovider/scanned_pdfs/Scan_ui_test.pdf"
        val shareUseCase = RecordingShareUseCase()
        val repo = UiTestPdfRepository(emptyList())
        val scannerViewModel = DocumentScannerViewModel(
            scannerClient = UiStubScannerClient(tempScannerUri),
            saveScannedDocumentUseCase = SaveScannedDocumentUseCase(
                scannedPdfStore = UiStubScannedPdfStore(durableUri, "Scan_ui_test.pdf"),
                pdfRepository = repo
            ),
            savedStateHandle = SavedStateHandle(),
            sharePdfUseCase = shareUseCase
        )
        scannerViewModel.onScanActivityResult(Activity.RESULT_OK, Intent())

        composeRule.setContent {
            PDFwalaTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                DocumentScannerHost(
                    viewModel = scannerViewModel,
                    onOpenDocument = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Document Saved").assertIsDisplayed()
        composeRule.onNodeWithText("Scan_ui_test.pdf").assertIsDisplayed()
        composeRule.onNodeWithText("Share PDF").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        assertEquals(listOf(durableUri to "Scan_ui_test.pdf"), shareUseCase.calls)
        // Saved dialog remains available after share trigger / chooser dismissal
        composeRule.onNodeWithText("Document Saved").assertIsDisplayed()
        composeRule.onNodeWithText("Open PDF").assertIsDisplayed()
    }

    @Test
    fun readerTopBarShareAction_andErrorDialogBackToLibrary_workAsExpected() {
        var shareClicks = 0
        var backToLibraryClicks = 0
        var errorState by mutableStateOf<ShareErrorUiState?>(
            ShareErrorUiState(
                message = "Document permission expired.",
                reason = PdfShareFailureReason.PERMISSION_REVOKED,
                canReselectDocument = true
            )
        )

        composeRule.setContent {
            PDFwalaTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                PDFwalaTopBar(
                    title = "Sample_Document_With_Long_Filename.pdf",
                    actions = {
                        IconButton(onClick = { shareClicks++ }) {
                            Icon(
                                imageVector = Icons.Default.Share,
                                contentDescription = "Share PDF"
                            )
                        }
                    }
                )
                errorState?.let { err ->
                    PdfShareErrorDialog(
                        error = err,
                        onDismiss = { errorState = null },
                        onReselectDocument = { backToLibraryClicks++ },
                        reselectLabel = "Back to Library"
                    )
                }
            }
        }

        composeRule.onNodeWithText("Back to Library").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(1, backToLibraryClicks)
        assertTrue(errorState == null)

        composeRule.onNodeWithContentDescription("Share PDF").assertIsDisplayed().performClick()
        assertEquals(1, shareClicks)
    }
}
