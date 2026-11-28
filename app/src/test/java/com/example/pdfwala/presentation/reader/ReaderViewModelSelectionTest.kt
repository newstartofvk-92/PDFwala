package com.example.pdfwala.presentation.reader

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.pdfwala.data.FakePdfRepository
import com.example.pdfwala.data.reader.PdfRenderEngine
import com.example.pdfwala.domain.usecase.FakePdfTextSelectionEngine
import com.example.pdfwala.domain.usecase.HitTestWordUseCase
import com.example.pdfwala.domain.usecase.RenderPdfPageUseCase
import com.example.pdfwala.domain.usecase.SaveReadingPageUseCase
import com.example.pdfwala.domain.usecase.SelectTextRangeUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ReaderViewModelSelectionTest {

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
        val fakeSelectionEngine = FakePdfTextSelectionEngine()

        viewModel = ReaderViewModel(
            renderEngine = renderEngine,
            openPdfReaderUseCase = FakeOpenPdfReaderUseCase(fakeRepository),
            renderPdfPageUseCase = RenderPdfPageUseCase(),
            saveReadingPageUseCase = SaveReadingPageUseCase(fakeRepository),
            hitTestWordUseCase = HitTestWordUseCase(fakeSelectionEngine),
            selectTextRangeUseCase = SelectTextRangeUseCase(fakeSelectionEngine),
            applicationScope = kotlinx.coroutines.CoroutineScope(testDispatcher)
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun onWordLongPress_updatesSelectionStateWithSelectedWord() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.selectionState.collect {}
        }
        fakeRepository.importSinglePdf(Uri.parse("content://pdf/sample.pdf"))

        viewModel.openDocument(context, "content://pdf/sample.pdf")
        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.onWordLongPress(context, 0, 0.5f, 0.5f)
        testDispatcher.scheduler.advanceUntilIdle()

        val selectionState = viewModel.selectionState.value
        assertTrue(selectionState.showCopyToolbar)
        assertEquals("don't", selectionState.activeSelection?.selectedText)
        assertEquals(0, selectionState.activeSelection?.pageIndex)
    }

    @Test
    fun onSelectAllClick_selectsFullPageText() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.selectionState.collect {}
        }
        fakeRepository.importSinglePdf(Uri.parse("content://pdf/sample.pdf"))

        viewModel.openDocument(context, "content://pdf/sample.pdf")
        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.onWordLongPress(context, 0, 0.5f, 0.5f)
        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.onSelectAllClick(context)
        testDispatcher.scheduler.advanceUntilIdle()

        val selectionState = viewModel.selectionState.value
        assertTrue(selectionState.showCopyToolbar)
        assertEquals("Sample text range", selectionState.activeSelection?.selectedText)
    }

    @Test
    fun onCopyClick_copiesTextToClipboardAndShowsFeedback() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.selectionState.collect {}
        }
        fakeRepository.importSinglePdf(Uri.parse("content://pdf/sample.pdf"))

        viewModel.openDocument(context, "content://pdf/sample.pdf")
        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.onWordLongPress(context, 0, 0.5f, 0.5f)
        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.onCopyClick(context)

        assertEquals("Copied to clipboard", viewModel.selectionState.value.copyFeedbackMessage)
        assertFalse(viewModel.selectionState.value.showCopyToolbar)
    }

    @Test
    fun onDismissSelection_clearsSelectionState() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.selectionState.collect {}
        }
        fakeRepository.importSinglePdf(Uri.parse("content://pdf/sample.pdf"))

        viewModel.openDocument(context, "content://pdf/sample.pdf")
        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.onWordLongPress(context, 0, 0.5f, 0.5f)
        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.onDismissSelection()

        assertNull(viewModel.selectionState.value.activeSelection)
        assertFalse(viewModel.selectionState.value.showCopyToolbar)
    }
}
