package com.example.pdfwala.presentation.reader

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.pdfwala.data.FakePdfRepository
import com.example.pdfwala.data.reader.PdfRenderEngine
import com.example.pdfwala.domain.repository.PdfRepository
import com.example.pdfwala.domain.usecase.OpenPdfReaderUseCase
import com.example.pdfwala.domain.usecase.ReaderOpenResult
import com.example.pdfwala.domain.usecase.RenderPdfPageUseCase
import com.example.pdfwala.domain.usecase.SaveReadingPageUseCase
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
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

class FakeOpenPdfReaderUseCase(private val repository: PdfRepository) : OpenPdfReaderUseCase(repository) {
    override suspend fun invoke(
        context: Context,
        renderEngine: PdfRenderEngine,
        documentUri: String,
        password: String?
    ): ReaderOpenResult {
        val doc = repository.getDocumentMetadata(documentUri)
        return if (doc != null) {
            val now = System.currentTimeMillis()
            repository.markDocumentOpened(documentUri, now)
            ReaderOpenResult.Success(doc.copy(lastOpenedTimestamp = now), totalPages = 100, initialPage = doc.lastReadingPage)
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

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ReaderViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var context: Context
    private lateinit var fakeRepository: FakePdfRepository
    private lateinit var renderEngine: PdfRenderEngine
    private lateinit var viewModel: ReaderViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
        fakeRepository = FakePdfRepository()
        renderEngine = PdfRenderEngine()
        viewModel = ReaderViewModel(
            renderEngine = renderEngine,
            openPdfReaderUseCase = FakeOpenPdfReaderUseCase(fakeRepository),
            renderPdfPageUseCase = RenderPdfPageUseCase(),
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
    }

    @Test
    fun closeReader_followedByOnCleared_preservesFinalPageAndDestroysEngine() = runTest {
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

        var attempts = 0
        while (!renderEngine.destroyed && attempts < 50) {
            withContext(Dispatchers.IO) { Thread.sleep(20) }
            attempts++
        }
        assertTrue(renderEngine.destroyed)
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
    }

    @Test
    fun savePageError_stillExecutesEngineDestruction() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect {}
        }
        fakeRepository.importSinglePdf(Uri.parse("content://pdf/sample.pdf"))

        val errorViewModel = ReaderViewModel(
            renderEngine = renderEngine,
            openPdfReaderUseCase = FakeOpenPdfReaderUseCase(fakeRepository),
            renderPdfPageUseCase = RenderPdfPageUseCase(),
            saveReadingPageUseCase = ThrowingSaveReadingPageUseCase(fakeRepository),
            applicationScope = CoroutineScope(testDispatcher)
        )

        errorViewModel.openDocument(context, "content://pdf/sample.pdf")
        testDispatcher.scheduler.advanceUntilIdle()

        val onClearedMethod = errorViewModel.javaClass.getDeclaredMethod("onCleared")
        onClearedMethod.isAccessible = true
        onClearedMethod.invoke(errorViewModel)

        testDispatcher.scheduler.advanceUntilIdle()

        var attempts = 0
        while (!renderEngine.destroyed && attempts < 50) {
            withContext(Dispatchers.IO) { Thread.sleep(20) }
            attempts++
        }
        assertTrue(renderEngine.destroyed)
    }
}
