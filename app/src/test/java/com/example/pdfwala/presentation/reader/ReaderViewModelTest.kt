package com.example.pdfwala.presentation.reader

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.pdfwala.data.FakeBookmarkRepository
import com.example.pdfwala.data.FakePdfRepository
import com.example.pdfwala.domain.model.PdfBookmark
import com.example.pdfwala.domain.repository.BookmarkRepository
import com.example.pdfwala.domain.repository.PdfRepository
import com.example.pdfwala.domain.usecase.AddBookmarkUseCase
import com.example.pdfwala.domain.usecase.GetBookmarksForDocumentUseCase
import com.example.pdfwala.domain.usecase.IsPageBookmarkedUseCase
import com.example.pdfwala.domain.usecase.OpenPdfReaderUseCase
import com.example.pdfwala.domain.usecase.ReaderOpenResult
import com.example.pdfwala.domain.usecase.RemoveBookmarkUseCase
import com.example.pdfwala.domain.usecase.SaveReadingPageUseCase
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

class FakeOpenPdfReaderUseCase(
    private val repository: PdfRepository,
    private val documentFactory: (String) -> FakeAndroidXPdfDocument = { FakeAndroidXPdfDocument(uri = Uri.parse(it)) }
) : OpenPdfReaderUseCase(repository) {
    override suspend fun invoke(
        context: Context,
        documentUri: String,
        password: String?
    ): ReaderOpenResult {
        val doc = repository.getDocumentMetadata(documentUri)
        return if (doc != null) {
            val now = System.currentTimeMillis()
            repository.markDocumentOpened(documentUri, now)
            val fakePdf = documentFactory(documentUri)
            ReaderOpenResult.Success(
                document = doc.copy(lastOpenedTimestamp = now),
                pdfDocument = fakePdf,
                totalPages = fakePdf.pageCount,
                initialPage = doc.lastReadingPage
            )
        } else {
            ReaderOpenResult.Error("Document metadata not found or file is inaccessible")
        }
    }
}

open class ThrowingSaveReadingPageUseCase(repository: PdfRepository) : SaveReadingPageUseCase(repository) {
    override suspend fun invoke(documentUri: String, pageIndex: Int) {
        throw RuntimeException("Database error during page save")
    }
}

class ThrowingAddBookmarkUseCase(repository: BookmarkRepository) : AddBookmarkUseCase(repository) {
    override suspend fun invoke(bookmark: PdfBookmark): Long {
        throw RuntimeException("Database exception on bookmark insert")
    }
}

class ThrowingRemoveBookmarkUseCase(repository: BookmarkRepository) : RemoveBookmarkUseCase(repository) {
    override suspend fun invoke(documentUri: String, pageNumber: Int) {
        throw RuntimeException("Database exception on bookmark remove")
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ReaderViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var context: Context
    private lateinit var fakeRepository: FakePdfRepository
    private val openedDocuments = mutableListOf<FakeAndroidXPdfDocument>()
    private lateinit var viewModel: ReaderViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
        fakeRepository = FakePdfRepository()
        openedDocuments.clear()
        viewModel = ReaderViewModel(
            openPdfReaderUseCase = FakeOpenPdfReaderUseCase(fakeRepository) { uri ->
                FakeAndroidXPdfDocument(uri = Uri.parse(uri)).also { openedDocuments.add(it) }
            },
            saveReadingPageUseCase = SaveReadingPageUseCase(fakeRepository),
            applicationScope = CoroutineScope(testDispatcher)
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun initialUiState_isIdle() = runTest {
        assertEquals(ReaderUiState.Idle, viewModel.uiState.value)
    }

    @Test
    fun openDocument_invalidFile_setsErrorStateAndDoesNotMarkRecent() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect {}
        }
        viewModel.openDocument(context, "content://invalid/file.pdf")
        testDispatcher.scheduler.advanceUntilIdle()

        assertTrue(viewModel.uiState.value is ReaderUiState.Error)
        val recent = fakeRepository.getRecentDocuments().first()
        assertTrue(recent.isEmpty())
    }

    @Test
    fun openDocument_success_setsReadyStateAndMarksRecent() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect {}
        }
        fakeRepository.importSinglePdf(Uri.parse("content://pdf/sample.pdf"))

        viewModel.openDocument(context, "content://pdf/sample.pdf")
        testDispatcher.scheduler.advanceUntilIdle()

        assertTrue(viewModel.uiState.value is ReaderUiState.Ready)
        val recent = fakeRepository.getRecentDocuments().first()
        assertEquals(1, recent.size)
        assertEquals("sample.pdf", recent[0].filename)
    }

    @Test
    fun onPageVisible_debouncesPageSave() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect {}
        }
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.currentPage.collect {}
        }

        fakeRepository.importSinglePdf(Uri.parse("content://pdf/sample.pdf"))

        viewModel.openDocument(context, "content://pdf/sample.pdf")
        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.onPageVisible(5)
        testDispatcher.scheduler.advanceTimeBy(300L)

        val docBefore = fakeRepository.getDocumentMetadata("content://pdf/sample.pdf")
        assertEquals(1, docBefore?.lastReadingPage)

        testDispatcher.scheduler.advanceTimeBy(300L)
        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.closeReader()
        testDispatcher.scheduler.advanceUntilIdle()

        val docAfter = fakeRepository.getDocumentMetadata("content://pdf/sample.pdf")
        assertEquals(5, docAfter?.lastReadingPage)
    }

    @Test
    fun closeReader_flushesFinalPageImmediatelyAndClosesDocument() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect {}
        }
        fakeRepository.importSinglePdf(Uri.parse("content://pdf/sample.pdf"))

        viewModel.openDocument(context, "content://pdf/sample.pdf")
        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.onPageVisible(12)
        viewModel.closeReader()
        testDispatcher.scheduler.advanceUntilIdle()

        val doc = fakeRepository.getDocumentMetadata("content://pdf/sample.pdf")
        assertEquals(12, doc?.lastReadingPage)
        assertEquals(ReaderUiState.Idle, viewModel.uiState.value)
        assertTrue(openedDocuments.single().isClosed)
        assertEquals(1, openedDocuments.single().closeCount)
    }

    @Test
    fun closeReader_followedByOnCleared_preservesFinalPageAndClosesOnce() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect {}
        }
        fakeRepository.importSinglePdf(Uri.parse("content://pdf/sample.pdf"))

        viewModel.openDocument(context, "content://pdf/sample.pdf")
        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.onPageVisible(18)
        viewModel.closeReader()

        val onClearedMethod = viewModel.javaClass.getDeclaredMethod("onCleared")
        onClearedMethod.isAccessible = true
        onClearedMethod.invoke(viewModel)

        testDispatcher.scheduler.advanceUntilIdle()

        val doc = fakeRepository.getDocumentMetadata("content://pdf/sample.pdf")
        assertEquals(18, doc?.lastReadingPage)
        assertTrue(openedDocuments.single().isClosed)
        assertEquals(1, openedDocuments.single().closeCount)
    }

    @Test
    fun repeatedCloseReaderCalls_areSafeNoOps() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect {}
        }
        fakeRepository.importSinglePdf(Uri.parse("content://pdf/sample.pdf"))

        viewModel.openDocument(context, "content://pdf/sample.pdf")
        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.onPageVisible(7)
        viewModel.closeReader()
        viewModel.closeReader()
        testDispatcher.scheduler.advanceUntilIdle()

        val doc = fakeRepository.getDocumentMetadata("content://pdf/sample.pdf")
        assertEquals(7, doc?.lastReadingPage)
        assertEquals(ReaderUiState.Idle, viewModel.uiState.value)
        assertEquals(1, openedDocuments.single().closeCount)
    }

    @Test
    fun savePageError_stillExecutesDocumentCleanup() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect {}
        }
        fakeRepository.importSinglePdf(Uri.parse("content://pdf/sample.pdf"))

        val errorViewModel = ReaderViewModel(
            openPdfReaderUseCase = FakeOpenPdfReaderUseCase(fakeRepository) { uri ->
                FakeAndroidXPdfDocument(uri = Uri.parse(uri)).also { openedDocuments.add(it) }
            },
            saveReadingPageUseCase = ThrowingSaveReadingPageUseCase(fakeRepository),
            applicationScope = CoroutineScope(testDispatcher)
        )

        errorViewModel.openDocument(context, "content://pdf/sample.pdf")
        testDispatcher.scheduler.advanceUntilIdle()

        val onClearedMethod = errorViewModel.javaClass.getDeclaredMethod("onCleared")
        onClearedMethod.isAccessible = true
        onClearedMethod.invoke(errorViewModel)

        testDispatcher.scheduler.advanceUntilIdle()

        assertTrue(openedDocuments.single().isClosed)
        assertEquals(1, openedDocuments.single().closeCount)
    }

    @Test
    fun switchingDocuments_whileUiAttached_closesOldOnlyAfterUiReleaseAndKeepsNewOpen() = runTest {
        fakeRepository.importSinglePdf(Uri.parse("content://pdf/first.pdf"))
        fakeRepository.importSinglePdf(Uri.parse("content://pdf/second.pdf"))

        viewModel.openDocument(context, "content://pdf/first.pdf")
        testDispatcher.scheduler.advanceUntilIdle()

        val firstReady = viewModel.uiState.value as ReaderUiState.Ready
        val firstDoc = firstReady.pdfDocument as FakeAndroidXPdfDocument
        viewModel.onSessionUiAttached(firstReady.sessionId)

        viewModel.openDocument(context, "content://pdf/second.pdf")
        testDispatcher.scheduler.advanceUntilIdle()

        val secondReady = viewModel.uiState.value as ReaderUiState.Ready
        val secondDoc = secondReady.pdfDocument as FakeAndroidXPdfDocument
        viewModel.onSessionUiAttached(secondReady.sessionId)

        // First document must wait until UI releases its session so PdfViewer detaches first
        assertFalse(firstDoc.isClosed)
        assertFalse(secondDoc.isClosed)

        viewModel.onSessionUiReleased(firstReady.sessionId)
        testDispatcher.scheduler.advanceUntilIdle()

        assertTrue(firstDoc.isClosed)
        assertEquals(1, firstDoc.closeCount)
        assertFalse(secondDoc.isClosed)
    }

    @Test
    fun rotationDuringActiveSession_uiReleaseDoesNotCloseActiveDocument() = runTest {
        fakeRepository.importSinglePdf(Uri.parse("content://pdf/sample.pdf"))

        viewModel.openDocument(context, "content://pdf/sample.pdf")
        testDispatcher.scheduler.advanceUntilIdle()

        val ready = viewModel.uiState.value as ReaderUiState.Ready
        val doc = ready.pdfDocument as FakeAndroidXPdfDocument
        viewModel.onSessionUiAttached(ready.sessionId)

        // Simulate configuration change: composable disposes then reattaches same sessionId
        viewModel.onSessionUiReleased(ready.sessionId)
        testDispatcher.scheduler.advanceUntilIdle()
        assertFalse(doc.isClosed)

        viewModel.onSessionUiAttached(ready.sessionId)
        viewModel.openDocument(context, "content://pdf/sample.pdf")
        testDispatcher.scheduler.advanceUntilIdle()

        assertFalse(doc.isClosed)
        assertEquals(ready.sessionId, (viewModel.uiState.value as ReaderUiState.Ready).sessionId)
    }

    @Test
    fun staleOpenCompletingAfterReplacement_closesStaleDocumentAndPreservesNewSession() = runTest {
        val gateA = CompletableDeferred<Unit>()
        val docA = FakeAndroidXPdfDocument(uri = Uri.parse("content://pdf/a.pdf"), pageCount = 10)
        val docB = FakeAndroidXPdfDocument(uri = Uri.parse("content://pdf/b.pdf"), pageCount = 20)

        fakeRepository.importSinglePdf(Uri.parse("content://pdf/a.pdf"))
        fakeRepository.importSinglePdf(Uri.parse("content://pdf/b.pdf"))

        val controllableUseCase = object : OpenPdfReaderUseCase(fakeRepository) {
            override suspend fun invoke(
                context: Context,
                documentUri: String,
                password: String?
            ): ReaderOpenResult {
                val meta = fakeRepository.getDocumentMetadata(documentUri)!!
                return if (documentUri.endsWith("a.pdf")) {
                    val result = ReaderOpenResult.Success(meta, docA, 10, 1)
                    try {
                        gateA.await()
                    } catch (_: Exception) {
                        docA.close()
                        throw kotlinx.coroutines.CancellationException()
                    }
                    result
                } else {
                    ReaderOpenResult.Success(meta, docB, 20, 1)
                }
            }
        }

        val raceViewModel = ReaderViewModel(
            openPdfReaderUseCase = controllableUseCase,
            saveReadingPageUseCase = SaveReadingPageUseCase(fakeRepository),
            applicationScope = CoroutineScope(testDispatcher)
        )

        raceViewModel.openDocument(context, "content://pdf/a.pdf")
        testDispatcher.scheduler.runCurrent()

        raceViewModel.openDocument(context, "content://pdf/b.pdf")
        testDispatcher.scheduler.advanceUntilIdle()

        val activeReady = raceViewModel.uiState.value as ReaderUiState.Ready
        assertEquals(docB, activeReady.pdfDocument)
        assertFalse(docB.isClosed)

        // Complete slow A after B is already active
        gateA.complete(Unit)
        testDispatcher.scheduler.advanceUntilIdle()

        assertTrue(docA.isClosed)
        assertFalse(docB.isClosed)
        assertEquals(docB, (raceViewModel.uiState.value as ReaderUiState.Ready).pdfDocument)
    }

    @Test
    fun closeAndReopenSameDocument_createsNewSessionWithoutClosingNewDocument() = runTest {
        fakeRepository.importSinglePdf(Uri.parse("content://pdf/sample.pdf"))

        viewModel.openDocument(context, "content://pdf/sample.pdf")
        testDispatcher.scheduler.advanceUntilIdle()
        val firstReady = viewModel.uiState.value as ReaderUiState.Ready
        val firstDoc = firstReady.pdfDocument as FakeAndroidXPdfDocument
        viewModel.onSessionUiAttached(firstReady.sessionId)

        viewModel.closeReader()
        viewModel.onSessionUiReleased(firstReady.sessionId)
        testDispatcher.scheduler.advanceUntilIdle()
        assertTrue(firstDoc.isClosed)

        viewModel.openDocument(context, "content://pdf/sample.pdf")
        testDispatcher.scheduler.advanceUntilIdle()
        val secondReady = viewModel.uiState.value as ReaderUiState.Ready
        val secondDoc = secondReady.pdfDocument as FakeAndroidXPdfDocument

        assertTrue(secondReady.sessionId > firstReady.sessionId)
        assertFalse(secondDoc.isClosed)
    }

    @Test
    fun toggleCurrentPageBookmark_togglesBookmarkState() = runTest {
        val fakeBookmarkRepo = FakeBookmarkRepository()
        val bookmarkViewModel = ReaderViewModel(
            openPdfReaderUseCase = FakeOpenPdfReaderUseCase(fakeRepository),
            saveReadingPageUseCase = SaveReadingPageUseCase(fakeRepository),
            isPageBookmarkedUseCase = IsPageBookmarkedUseCase(fakeBookmarkRepo),
            addBookmarkUseCase = AddBookmarkUseCase(fakeBookmarkRepo),
            removeBookmarkUseCase = RemoveBookmarkUseCase(fakeBookmarkRepo),
            applicationScope = CoroutineScope(testDispatcher)
        )

        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            bookmarkViewModel.isCurrentPageBookmarked.collect {}
        }
        fakeRepository.importSinglePdf(Uri.parse("content://pdf/sample.pdf"))

        bookmarkViewModel.openDocument(context, "content://pdf/sample.pdf")
        testDispatcher.scheduler.advanceUntilIdle()

        assertFalse(bookmarkViewModel.isCurrentPageBookmarked.value)

        bookmarkViewModel.toggleCurrentPageBookmark()
        testDispatcher.scheduler.advanceUntilIdle()

        assertTrue(bookmarkViewModel.isCurrentPageBookmarked.value)

        bookmarkViewModel.toggleCurrentPageBookmark()
        testDispatcher.scheduler.advanceUntilIdle()

        assertFalse(bookmarkViewModel.isCurrentPageBookmarked.value)
    }

    @Test
    fun bookmarkState_updatesAutomatically_whenPageChanges() = runTest {
        val fakeBookmarkRepo = FakeBookmarkRepository()
        val bookmarkViewModel = ReaderViewModel(
            openPdfReaderUseCase = FakeOpenPdfReaderUseCase(fakeRepository),
            saveReadingPageUseCase = SaveReadingPageUseCase(fakeRepository),
            isPageBookmarkedUseCase = IsPageBookmarkedUseCase(fakeBookmarkRepo),
            addBookmarkUseCase = AddBookmarkUseCase(fakeBookmarkRepo),
            removeBookmarkUseCase = RemoveBookmarkUseCase(fakeBookmarkRepo),
            applicationScope = CoroutineScope(testDispatcher)
        )

        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            bookmarkViewModel.isCurrentPageBookmarked.collect {}
        }
        fakeRepository.importSinglePdf(Uri.parse("content://pdf/sample.pdf"))

        bookmarkViewModel.openDocument(context, "content://pdf/sample.pdf")
        testDispatcher.scheduler.advanceUntilIdle()

        fakeBookmarkRepo.addBookmark(PdfBookmark(documentUri = "content://pdf/sample.pdf", pageNumber = 5))
        testDispatcher.scheduler.advanceUntilIdle()

        assertFalse(bookmarkViewModel.isCurrentPageBookmarked.value)

        bookmarkViewModel.onPageVisible(5)
        testDispatcher.scheduler.advanceUntilIdle()
        assertTrue(bookmarkViewModel.isCurrentPageBookmarked.value)

        bookmarkViewModel.onPageVisible(6)
        testDispatcher.scheduler.advanceUntilIdle()
        assertFalse(bookmarkViewModel.isCurrentPageBookmarked.value)
    }

    @Test
    fun documentBookmarks_observesBookmarksForActiveDocument_andUpdatesWhenRemoved() = runTest {
        val fakeBookmarkRepo = FakeBookmarkRepository()
        val bookmarkViewModel = ReaderViewModel(
            openPdfReaderUseCase = FakeOpenPdfReaderUseCase(fakeRepository),
            saveReadingPageUseCase = SaveReadingPageUseCase(fakeRepository),
            isPageBookmarkedUseCase = IsPageBookmarkedUseCase(fakeBookmarkRepo),
            addBookmarkUseCase = AddBookmarkUseCase(fakeBookmarkRepo),
            removeBookmarkUseCase = RemoveBookmarkUseCase(fakeBookmarkRepo),
            getBookmarksForDocumentUseCase = GetBookmarksForDocumentUseCase(fakeBookmarkRepo),
            applicationScope = CoroutineScope(testDispatcher)
        )

        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            bookmarkViewModel.documentBookmarks.collect {}
        }
        fakeRepository.importSinglePdf(Uri.parse("content://pdf/sample.pdf"))

        bookmarkViewModel.openDocument(context, "content://pdf/sample.pdf")
        testDispatcher.scheduler.advanceUntilIdle()

        assertTrue(bookmarkViewModel.documentBookmarks.value.isEmpty())

        bookmarkViewModel.toggleCurrentPageBookmark()
        testDispatcher.scheduler.advanceUntilIdle()

        val list = bookmarkViewModel.documentBookmarks.value
        assertEquals(1, list.size)
        assertEquals(1, list[0].pageNumber)

        bookmarkViewModel.removeBookmark(list[0])
        testDispatcher.scheduler.advanceUntilIdle()

        assertTrue(bookmarkViewModel.documentBookmarks.value.isEmpty())
    }

    @Test
    fun toggleBookmarksSheet_showsAndDismissesSheet() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.showBookmarksSheet.collect {}
        }

        assertFalse(viewModel.showBookmarksSheet.value)

        viewModel.toggleBookmarksSheet()
        assertTrue(viewModel.showBookmarksSheet.value)

        viewModel.dismissBookmarksSheet()
        assertFalse(viewModel.showBookmarksSheet.value)
    }

    @Test
    fun removeBookmark_throwsException_handledGracefullyWithoutCrash() = runTest {
        val fakeBookmarkRepo = FakeBookmarkRepository()
        val throwingViewModel = ReaderViewModel(
            openPdfReaderUseCase = FakeOpenPdfReaderUseCase(fakeRepository),
            saveReadingPageUseCase = SaveReadingPageUseCase(fakeRepository),
            removeBookmarkUseCase = ThrowingRemoveBookmarkUseCase(fakeBookmarkRepo),
            applicationScope = CoroutineScope(testDispatcher)
        )

        fakeRepository.importSinglePdf(Uri.parse("content://pdf/sample.pdf"))
        throwingViewModel.openDocument(context, "content://pdf/sample.pdf")
        testDispatcher.scheduler.advanceUntilIdle()

        val bookmark = PdfBookmark(documentUri = "content://pdf/sample.pdf", pageNumber = 2)
        throwingViewModel.removeBookmark(bookmark)
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(ReaderUiState.Ready::class, throwingViewModel.uiState.value::class)
    }

    @Test
    fun restorationLifecycle_ignoresTemporaryVisibilityBeforeFirstLoadAndSettling() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect {}
        }
        val uri = "content://pdf/magazine.pdf"
        fakeRepository.importSinglePdf(Uri.parse(uri))
        fakeRepository.updateReadingPage(uri, 44)

        val customViewModel = ReaderViewModel(
            openPdfReaderUseCase = FakeOpenPdfReaderUseCase(fakeRepository) {
                FakeAndroidXPdfDocument(uri = Uri.parse(it), pageCount = 96)
            },
            saveReadingPageUseCase = SaveReadingPageUseCase(fakeRepository),
            applicationScope = CoroutineScope(testDispatcher)
        )

        customViewModel.openDocument(context, uri)
        testDispatcher.scheduler.advanceUntilIdle()

        val readyBeforeLoad = customViewModel.uiState.value as ReaderUiState.Ready
        assertEquals(44, readyBeforeLoad.initialPage)
        assertEquals(44, readyBeforeLoad.currentPage)
        assertFalse(readyBeforeLoad.firstContentLoaded)
        assertFalse(readyBeforeLoad.initialRestorationCompleted)

        // Completion call before firstContentLoaded must be ignored
        customViewModel.onInitialRestorationCompleted(readyBeforeLoad.sessionId)
        assertFalse((customViewModel.uiState.value as ReaderUiState.Ready).initialRestorationCompleted)

        // Temporary page 1 and 43 visibility before restoration settles must not overwrite page 44
        customViewModel.onPageVisible(1, readyBeforeLoad.sessionId)
        customViewModel.onFirstContentLoaded(readyBeforeLoad.sessionId)
        customViewModel.onPageVisible(43, readyBeforeLoad.sessionId)
        testDispatcher.scheduler.advanceTimeBy(600L)
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(44, (customViewModel.uiState.value as ReaderUiState.Ready).currentPage)
        assertEquals(44, fakeRepository.getDocumentMetadata(uri)?.lastReadingPage)

        // Once settled, active page updates normally and retains page 44 across close
        customViewModel.onInitialRestorationCompleted(readyBeforeLoad.sessionId)
        customViewModel.onPageVisible(44, readyBeforeLoad.sessionId)
        customViewModel.closeReader()
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(44, fakeRepository.getDocumentMetadata(uri)?.lastReadingPage)
    }

    @Test
    fun restoringPage223_preservesPage223OnCloseWithoutDrift() = runTest {
        val uri = "content://pdf/book321.pdf"
        fakeRepository.importSinglePdf(Uri.parse(uri))
        fakeRepository.updateReadingPage(uri, 223)

        val bookViewModel = ReaderViewModel(
            openPdfReaderUseCase = FakeOpenPdfReaderUseCase(fakeRepository) {
                FakeAndroidXPdfDocument(uri = Uri.parse(it), pageCount = 321)
            },
            saveReadingPageUseCase = SaveReadingPageUseCase(fakeRepository),
            applicationScope = CoroutineScope(testDispatcher)
        )

        bookViewModel.openDocument(context, uri)
        testDispatcher.scheduler.advanceUntilIdle()

        val ready = bookViewModel.uiState.value as ReaderUiState.Ready
        bookViewModel.onFirstContentLoaded(ready.sessionId)
        bookViewModel.onInitialRestorationCompleted(ready.sessionId)
        bookViewModel.onPageVisible(223, ready.sessionId)
        testDispatcher.scheduler.advanceTimeBy(600L)
        testDispatcher.scheduler.advanceUntilIdle()

        bookViewModel.closeReader()
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(223, fakeRepository.getDocumentMetadata(uri)?.lastReadingPage)
    }

    @Test
    fun invalidSavedPageValues_areSafelyClamped() = runTest {
        val overUri = "content://pdf/over.pdf"
        val underUri = "content://pdf/under.pdf"
        fakeRepository.importSinglePdf(Uri.parse(overUri))
        fakeRepository.importSinglePdf(Uri.parse(underUri))
        fakeRepository.updateReadingPage(overUri, 999)
        fakeRepository.updateReadingPage(underUri, -10)

        val clampedViewModel = ReaderViewModel(
            openPdfReaderUseCase = FakeOpenPdfReaderUseCase(fakeRepository) {
                FakeAndroidXPdfDocument(uri = Uri.parse(it), pageCount = 5)
            },
            saveReadingPageUseCase = SaveReadingPageUseCase(fakeRepository),
            applicationScope = CoroutineScope(testDispatcher)
        )

        clampedViewModel.openDocument(context, overUri)
        testDispatcher.scheduler.advanceUntilIdle()
        val overReady = clampedViewModel.uiState.value as ReaderUiState.Ready
        assertEquals(5, overReady.initialPage)
        assertEquals(5, overReady.currentPage)

        clampedViewModel.openDocument(context, underUri)
        testDispatcher.scheduler.advanceUntilIdle()
        val underReady = clampedViewModel.uiState.value as ReaderUiState.Ready
        assertEquals(1, underReady.initialPage)
        assertEquals(1, underReady.currentPage)
        assertTrue(underReady.initialRestorationCompleted)
    }

    @Test
    fun switchingDocuments_preventsOldSessionFromOverwritingNewSessionProgress() = runTest {
        val uriA = "content://pdf/docA.pdf"
        val uriB = "content://pdf/docB.pdf"
        fakeRepository.importSinglePdf(Uri.parse(uriA))
        fakeRepository.importSinglePdf(Uri.parse(uriB))
        fakeRepository.updateReadingPage(uriA, 45)
        fakeRepository.updateReadingPage(uriB, 12)

        val gateB = CompletableDeferred<Unit>()
        val switchUseCase = object : OpenPdfReaderUseCase(fakeRepository) {
            override suspend fun invoke(
                context: Context,
                documentUri: String,
                password: String?
            ): ReaderOpenResult {
                val meta = fakeRepository.getDocumentMetadata(documentUri)!!
                return if (documentUri == uriA) {
                    ReaderOpenResult.Success(
                        meta,
                        FakeAndroidXPdfDocument(uri = Uri.parse(uriA), pageCount = 100),
                        100,
                        meta.lastReadingPage
                    )
                } else {
                    gateB.await()
                    ReaderOpenResult.Success(
                        meta,
                        FakeAndroidXPdfDocument(uri = Uri.parse(uriB), pageCount = 100),
                        100,
                        meta.lastReadingPage
                    )
                }
            }
        }

        val switchViewModel = ReaderViewModel(
            openPdfReaderUseCase = switchUseCase,
            saveReadingPageUseCase = SaveReadingPageUseCase(fakeRepository),
            applicationScope = CoroutineScope(testDispatcher)
        )

        switchViewModel.openDocument(context, uriA)
        testDispatcher.scheduler.advanceUntilIdle()
        val readyA = switchViewModel.uiState.value as ReaderUiState.Ready
        switchViewModel.onFirstContentLoaded(readyA.sessionId)
        switchViewModel.onInitialRestorationCompleted(readyA.sessionId)

        // User scrolls docA to page 78 (debounce timer starts), then immediately switches to docB
        switchViewModel.onPageVisible(78, readyA.sessionId)
        testDispatcher.scheduler.advanceTimeBy(200L)

        switchViewModel.openDocument(context, uriB)
        testDispatcher.scheduler.runCurrent()

        // Let old session debounce window pass while docB is still loading, and try stale callback
        testDispatcher.scheduler.advanceTimeBy(400L)
        switchViewModel.onPageVisible(78, readyA.sessionId)

        gateB.complete(Unit)
        testDispatcher.scheduler.advanceUntilIdle()

        val readyB = switchViewModel.uiState.value as ReaderUiState.Ready
        assertEquals(12, readyB.initialPage)
        assertEquals(12, readyB.currentPage)
        // Stale sessionId from A must be ignored after B becomes active
        switchViewModel.onPageVisible(78, readyA.sessionId)
        testDispatcher.scheduler.advanceTimeBy(600L)
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(78, fakeRepository.getDocumentMetadata(uriA)?.lastReadingPage)
        assertEquals(12, fakeRepository.getDocumentMetadata(uriB)?.lastReadingPage)
    }
}
