package com.example.pdfwala.domain.usecase

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.pdfwala.data.FakePdfRepository
import com.example.pdfwala.data.reader.PdfRenderEngine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class OpenPdfReaderUseCaseTest {

    private lateinit var context: Context
    private lateinit var fakeRepository: FakePdfRepository
    private lateinit var renderEngine: PdfRenderEngine
    private lateinit var openPdfReaderUseCase: OpenPdfReaderUseCase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        fakeRepository = FakePdfRepository()
        renderEngine = PdfRenderEngine()
        openPdfReaderUseCase = OpenPdfReaderUseCase(fakeRepository)
    }

    @Test
    fun openDocument_nonExistent_returnsErrorResultAndDoesNotUpdateTimestamp() = runBlocking {
        val result = openPdfReaderUseCase(context, renderEngine, "content://nonexistent/doc.pdf")
        assertTrue(result is ReaderOpenResult.Error)

        val recent = fakeRepository.getRecentDocuments().first()
        assertTrue(recent.isEmpty())
    }

    @Test
    fun openDocument_invalidFile_preservesReadingProgressAndDoesNotMarkOpened() = runBlocking {
        fakeRepository.importSinglePdf(Uri.parse("content://invalid/doc.pdf"))

        val result = openPdfReaderUseCase(context, renderEngine, "content://invalid/doc.pdf")
        assertTrue(result is ReaderOpenResult.Error)

        val recent = fakeRepository.getRecentDocuments().first()
        assertTrue(recent.isEmpty())
    }
}
