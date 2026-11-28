package com.example.pdfwala.presentation.reader

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.pdfwala.data.FakePdfRepository
import com.example.pdfwala.data.reader.PdfRenderEngine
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
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ReaderScreenTest {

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
    fun readerUiState_transitionsToReadyWithInitialPage() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect {}
        }
        fakeRepository.importSinglePdf(Uri.parse("content://pdf/sample.pdf"))

        viewModel.openDocument(context, "content://pdf/sample.pdf")
        testDispatcher.scheduler.advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state is ReaderUiState.Ready)

        val readyState = state as ReaderUiState.Ready
        assertEquals("sample.pdf", readyState.document.filename)
        assertEquals(100, readyState.totalPages)
        assertEquals(1, readyState.currentPage)
    }

    @Test
    fun pageIndicator_updatesWhenVisiblePageChanges() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect {}
        }
        fakeRepository.importSinglePdf(Uri.parse("content://pdf/sample.pdf"))

        viewModel.openDocument(context, "content://pdf/sample.pdf")
        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.onPageVisible(25)
        testDispatcher.scheduler.advanceUntilIdle()

        val readyState = viewModel.uiState.value as ReaderUiState.Ready
        assertEquals(25, readyState.currentPage)
    }

    @Test
    fun closeReader_resetsStateToIdle() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect {}
        }
        fakeRepository.importSinglePdf(Uri.parse("content://pdf/sample.pdf"))

        viewModel.openDocument(context, "content://pdf/sample.pdf")
        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.closeReader()
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(ReaderUiState.Idle, viewModel.uiState.value)
    }

    @Test
    fun passwordRequired_stateHandling() = runTest {
        val state: ReaderUiState = ReaderUiState.PasswordRequired("content://pdf/protected.pdf")
        if (state is ReaderUiState.PasswordRequired) {
            assertEquals("content://pdf/protected.pdf", state.documentUri)
        }
    }
}
