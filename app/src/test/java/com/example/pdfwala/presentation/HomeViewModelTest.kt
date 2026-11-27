package com.example.pdfwala.presentation

import android.net.Uri
import com.example.pdfwala.data.FakePdfRepository
import com.example.pdfwala.presentation.home.HomeViewModel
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
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class HomeViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var fakeRepository: FakePdfRepository
    private lateinit var viewModel: HomeViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        fakeRepository = FakePdfRepository()
        viewModel = HomeViewModel(fakeRepository)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun initialUiState_isEmpty() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect {}
        }
        assertEquals(0, viewModel.uiState.value.allDocuments.size)
        assertEquals(0, viewModel.uiState.value.recentDocuments.size)
        assertFalse(viewModel.uiState.value.isScanning)
    }

    @Test
    fun importSinglePdf_addsDocumentWithoutUpdatingRecent() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect {}
        }
        viewModel.importSinglePdf(Uri.parse("content://pdf/sample.pdf"))
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(1, viewModel.uiState.value.allDocuments.size)
        assertEquals(0, viewModel.uiState.value.recentDocuments.size)
    }

    @Test
    fun openDocument_updatesRecentDocumentsList() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect {}
        }
        val uri = Uri.parse("content://pdf/sample.pdf")
        viewModel.importSinglePdf(uri)
        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.openDocument(uri.toString())
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(1, viewModel.uiState.value.recentDocuments.size)
        assertEquals("sample.pdf", viewModel.uiState.value.recentDocuments[0].filename)
    }

    @Test
    fun searchFiltering_filtersDocumentsByQuery() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect {}
        }
        viewModel.importSinglePdf(Uri.parse("content://pdf/android_book.pdf"))
        viewModel.importSinglePdf(Uri.parse("content://pdf/java_notes.pdf"))
        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.onSearchQueryChanged("android")
        testDispatcher.scheduler.advanceTimeBy(400L) // Account for debounce
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(1, viewModel.uiState.value.allDocuments.size)
        assertEquals("android_book.pdf", viewModel.uiState.value.allDocuments[0].filename)
    }
}
