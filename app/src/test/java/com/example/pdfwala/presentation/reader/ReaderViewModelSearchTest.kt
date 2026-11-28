package com.example.pdfwala.presentation.reader

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.pdfwala.data.FakePdfRepository
import com.example.pdfwala.data.reader.PdfRenderEngine
import com.example.pdfwala.data.reader.PdfSearchEngine
import com.example.pdfwala.domain.model.PdfSearchMatch
import com.example.pdfwala.domain.model.PdfSearchResult
import com.example.pdfwala.domain.usecase.RenderPdfPageUseCase
import com.example.pdfwala.domain.usecase.SaveReadingPageUseCase
import com.example.pdfwala.domain.usecase.SearchPdfTextUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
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

class DelayableSearchEngine : PdfSearchEngine {
    var wasClosed = false
    override suspend fun searchDocument(
        context: Context,
        documentUri: String,
        query: String,
        password: String?
    ): PdfSearchResult {
        if (query == "slow_A") {
            delay(500L)
        }
        return PdfSearchResult(
            query = query,
            totalMatches = 5,
            matches = emptyList(),
            currentMatchIndex = 1
        )
    }
}

class ThirtyThreeMatchesSearchEngine : PdfSearchEngine {
    override suspend fun searchDocument(
        context: Context,
        documentUri: String,
        query: String,
        password: String?
    ): PdfSearchResult {
        val matches = (1..33).map { index ->
            PdfSearchMatch(
                pageIndex = (index - 1) / 3,
                matchIndexInPage = (index - 1) % 3,
                globalMatchIndex = index,
                startOffset = 0,
                endOffset = query.length
            )
        }
        return PdfSearchResult(
            query = query,
            totalMatches = 33,
            matches = matches,
            currentMatchIndex = 1
        )
    }
}

class ThrowingSearchEngine : PdfSearchEngine {
    override suspend fun searchDocument(
        context: Context,
        documentUri: String,
        query: String,
        password: String?
    ): PdfSearchResult {
        throw RuntimeException("Extraction error")
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ReaderViewModelSearchTest {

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
        val fakeSearchEngine = com.example.pdfwala.domain.usecase.FakePdfSearchEngine()

        viewModel = ReaderViewModel(
            renderEngine = renderEngine,
            openPdfReaderUseCase = FakeOpenPdfReaderUseCase(fakeRepository),
            renderPdfPageUseCase = RenderPdfPageUseCase(),
            saveReadingPageUseCase = SaveReadingPageUseCase(fakeRepository),
            searchPdfTextUseCase = SearchPdfTextUseCase(fakeSearchEngine),
            applicationScope = kotlinx.coroutines.CoroutineScope(testDispatcher)
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun toggleSearch_activatesAndClearsSearchState() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.searchState.collect {}
        }

        assertFalse(viewModel.searchState.value.isSearchActive)

        viewModel.toggleSearch()
        assertTrue(viewModel.searchState.value.isSearchActive)

        viewModel.toggleSearch()
        assertFalse(viewModel.searchState.value.isSearchActive)
    }

    @Test
    fun search_queryEmitsMatches_nextAndPrevNavigationWraps() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.searchState.collect {}
        }
        fakeRepository.importSinglePdf(Uri.parse("content://pdf/sample.pdf"))

        viewModel.openDocument(context, "content://pdf/sample.pdf")
        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.onSearchQueryChanged(context, "sample")
        testDispatcher.scheduler.advanceUntilIdle()

        val searchResult = viewModel.searchState.value.searchResult
        assertEquals(3, searchResult?.totalMatches)
        assertEquals(1, searchResult?.currentMatchIndex)

        viewModel.onNextMatchClick()
        assertEquals(2, viewModel.searchState.value.searchResult?.currentMatchIndex)

        viewModel.onNextMatchClick()
        assertEquals(3, viewModel.searchState.value.searchResult?.currentMatchIndex)

        viewModel.onNextMatchClick()
        assertEquals(1, viewModel.searchState.value.searchResult?.currentMatchIndex)

        viewModel.onPrevMatchClick()
        assertEquals(3, viewModel.searchState.value.searchResult?.currentMatchIndex)
    }

    @Test
    fun search33Matches_navigation_1To2To3_wraparoundAndPageTargeting() = runTest {
        val customViewModel = ReaderViewModel(
            renderEngine = renderEngine,
            openPdfReaderUseCase = FakeOpenPdfReaderUseCase(fakeRepository),
            renderPdfPageUseCase = RenderPdfPageUseCase(),
            saveReadingPageUseCase = SaveReadingPageUseCase(fakeRepository),
            searchPdfTextUseCase = SearchPdfTextUseCase(ThirtyThreeMatchesSearchEngine()),
            applicationScope = kotlinx.coroutines.CoroutineScope(testDispatcher)
        )

        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            customViewModel.searchState.collect {}
        }
        fakeRepository.importSinglePdf(Uri.parse("content://pdf/sample.pdf"))

        customViewModel.openDocument(context, "content://pdf/sample.pdf")
        testDispatcher.scheduler.advanceUntilIdle()

        customViewModel.onSearchQueryChanged(context, "and")
        testDispatcher.scheduler.advanceUntilIdle()

        val result1 = customViewModel.searchState.value.searchResult
        assertEquals(33, result1?.totalMatches)
        assertEquals(1, result1?.currentMatchIndex)
        assertEquals(0, result1?.matches?.get(0)?.pageIndex) // Match 1 is on page 0

        // 1 of 33 -> Next -> 2 of 33 (same page 0)
        customViewModel.onNextMatchClick()
        val result2 = customViewModel.searchState.value.searchResult
        assertEquals(2, result2?.currentMatchIndex)
        assertEquals(0, result2?.matches?.get(1)?.pageIndex)

        // 2 of 33 -> Next -> 3 of 33 (same page 0)
        customViewModel.onNextMatchClick()
        val result3 = customViewModel.searchState.value.searchResult
        assertEquals(3, result3?.currentMatchIndex)
        assertEquals(0, result3?.matches?.get(2)?.pageIndex)

        // 3 of 33 -> Next -> 4 of 33 (next page 1)
        customViewModel.onNextMatchClick()
        val result4 = customViewModel.searchState.value.searchResult
        assertEquals(4, result4?.currentMatchIndex)
        assertEquals(1, result4?.matches?.get(3)?.pageIndex)

        // Wraparound test: 1 of 33 -> Prev -> 33 of 33
        customViewModel.onPrevMatchClick() // 4 -> 3
        customViewModel.onPrevMatchClick() // 3 -> 2
        customViewModel.onPrevMatchClick() // 2 -> 1
        customViewModel.onPrevMatchClick() // 1 -> 33
        val result33 = customViewModel.searchState.value.searchResult
        assertEquals(33, result33?.currentMatchIndex)
        assertEquals(10, result33?.matches?.get(32)?.pageIndex) // Match 33 is on page 10

        // 33 of 33 -> Next -> 1 of 33
        customViewModel.onNextMatchClick()
        val resultWrap1 = customViewModel.searchState.value.searchResult
        assertEquals(1, resultWrap1?.currentMatchIndex)
    }

    @Test
    fun clearSearch_resetsSearchState() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.searchState.collect {}
        }
        fakeRepository.importSinglePdf(Uri.parse("content://pdf/sample.pdf"))

        viewModel.openDocument(context, "content://pdf/sample.pdf")
        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.onSearchQueryChanged(context, "sample")
        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.onClearSearchClick()
        assertFalse(viewModel.searchState.value.isSearchActive)
        assertEquals("", viewModel.searchState.value.query)
        assertEquals(null, viewModel.searchState.value.searchResult)
    }

    @Test
    fun querySequence_A_B_A_staleSearchProtection() = runTest {
        val delayableEngine = DelayableSearchEngine()
        val customViewModel = ReaderViewModel(
            renderEngine = renderEngine,
            openPdfReaderUseCase = FakeOpenPdfReaderUseCase(fakeRepository),
            renderPdfPageUseCase = RenderPdfPageUseCase(),
            saveReadingPageUseCase = SaveReadingPageUseCase(fakeRepository),
            searchPdfTextUseCase = SearchPdfTextUseCase(delayableEngine),
            applicationScope = kotlinx.coroutines.CoroutineScope(testDispatcher)
        )

        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            customViewModel.searchState.collect {}
        }
        fakeRepository.importSinglePdf(Uri.parse("content://pdf/sample.pdf"))

        customViewModel.openDocument(context, "content://pdf/sample.pdf")
        testDispatcher.scheduler.advanceUntilIdle()

        // Query sequence: slow_A -> B -> slow_A
        customViewModel.onSearchQueryChanged(context, "slow_A")
        customViewModel.onSearchQueryChanged(context, "B")
        customViewModel.onSearchQueryChanged(context, "slow_A")
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals("slow_A", customViewModel.searchState.value.query)
        assertFalse(customViewModel.searchState.value.isSearching)
        assertEquals("slow_A", customViewModel.searchState.value.searchResult?.query)
    }

    @Test
    fun closeReader_duringActiveSearch_resetsStateAndCancelsJob() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.searchState.collect {}
        }
        fakeRepository.importSinglePdf(Uri.parse("content://pdf/sample.pdf"))

        viewModel.openDocument(context, "content://pdf/sample.pdf")
        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.onSearchQueryChanged(context, "sample")
        viewModel.closeReader()
        testDispatcher.scheduler.advanceUntilIdle()

        assertFalse(viewModel.searchState.value.isSearchActive)
        assertNull(viewModel.searchState.value.searchResult)
    }

    @Test
    fun throwingSearchEngine_resetsSearchingFlagSafely() = runTest {
        val throwingViewModel = ReaderViewModel(
            renderEngine = renderEngine,
            openPdfReaderUseCase = FakeOpenPdfReaderUseCase(fakeRepository),
            renderPdfPageUseCase = RenderPdfPageUseCase(),
            saveReadingPageUseCase = SaveReadingPageUseCase(fakeRepository),
            searchPdfTextUseCase = SearchPdfTextUseCase(ThrowingSearchEngine()),
            applicationScope = kotlinx.coroutines.CoroutineScope(testDispatcher)
        )

        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            throwingViewModel.searchState.collect {}
        }
        fakeRepository.importSinglePdf(Uri.parse("content://pdf/sample.pdf"))

        throwingViewModel.openDocument(context, "content://pdf/sample.pdf")
        testDispatcher.scheduler.advanceUntilIdle()

        throwingViewModel.onSearchQueryChanged(context, "test")
        testDispatcher.scheduler.advanceUntilIdle()

        assertFalse(throwingViewModel.searchState.value.isSearching)
        assertEquals(0, throwingViewModel.searchState.value.searchResult?.totalMatches)
    }
}
