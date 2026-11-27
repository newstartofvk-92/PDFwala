package com.example.pdfwala.domain

import android.net.Uri
import com.example.pdfwala.data.FakePdfRepository
import com.example.pdfwala.domain.usecase.SearchDocumentsUseCase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SearchDocumentsUseCaseTest {

    private lateinit var fakeRepository: FakePdfRepository
    private lateinit var searchUseCase: SearchDocumentsUseCase

    @Before
    fun setUp() {
        runBlocking {
            fakeRepository = FakePdfRepository()
            searchUseCase = SearchDocumentsUseCase(fakeRepository)

            fakeRepository.importSinglePdf(Uri.parse("content://pdf/android_guide.pdf"))
            fakeRepository.importSinglePdf(Uri.parse("content://pdf/kotlin_manual.pdf"))
        }
    }

    @Test
    fun searchCaseInsensitive_matchesFilename() = runBlocking {
        val results = searchUseCase("android").first()
        assertEquals(1, results.size)
        assertEquals("android_guide.pdf", results[0].filename)
    }

    @Test
    fun searchEmpty_returnsAll() = runBlocking {
        val results = searchUseCase("").first()
        assertEquals(2, results.size)
    }
}
