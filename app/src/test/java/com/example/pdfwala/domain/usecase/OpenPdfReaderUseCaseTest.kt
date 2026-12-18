package com.example.pdfwala.domain.usecase

import android.content.Context
import android.net.Uri
import androidx.pdf.PdfDocument
import androidx.pdf.PdfPasswordException
import androidx.test.core.app.ApplicationProvider
import com.example.pdfwala.data.FakePdfRepository
import com.example.pdfwala.data.reader.PdfDocumentLoader
import com.example.pdfwala.presentation.reader.FakeAndroidXPdfDocument
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.FileNotFoundException

private class FakePdfDocumentLoader(
    private val block: suspend (String, String?) -> PdfDocument
) : PdfDocumentLoader {
    override suspend fun openDocument(
        context: Context,
        documentUri: String,
        password: String?
    ): PdfDocument = block(documentUri, password)
}

@RunWith(RobolectricTestRunner::class)
class OpenPdfReaderUseCaseTest {

    private lateinit var context: Context
    private lateinit var fakeRepository: FakePdfRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        fakeRepository = FakePdfRepository()
    }

    @Test
    fun openDocument_nonExistent_returnsErrorResultAndDoesNotUpdateTimestamp() = runBlocking {
        val useCase = OpenPdfReaderUseCase(
            pdfRepository = fakeRepository,
            pdfDocumentLoader = FakePdfDocumentLoader { _, _ ->
                throw FileNotFoundException("Document does not exist")
            }
        )
        val result = useCase(context, "content://nonexistent/doc.pdf")
        assertTrue(result is ReaderOpenResult.Error)

        val recent = fakeRepository.getRecentDocuments().first()
        assertTrue(recent.isEmpty())
    }

    @Test
    fun openDocument_invalidFile_preservesReadingProgressAndDoesNotMarkOpened() = runBlocking {
        fakeRepository.importSinglePdf(Uri.parse("content://invalid/doc.pdf"))
        val useCase = OpenPdfReaderUseCase(
            pdfRepository = fakeRepository,
            pdfDocumentLoader = FakePdfDocumentLoader { _, _ ->
                throw FileNotFoundException("Missing file")
            }
        )

        val result = useCase(context, "content://invalid/doc.pdf")
        assertTrue(result is ReaderOpenResult.Error)

        val recent = fakeRepository.getRecentDocuments().first()
        assertTrue(recent.isEmpty())
    }

    @Test
    fun openDocument_revokedPermission_returnsErrorAndDoesNotMarkOpened() = runBlocking {
        fakeRepository.importSinglePdf(Uri.parse("content://pdf/revoked.pdf"))
        val useCase = OpenPdfReaderUseCase(
            pdfRepository = fakeRepository,
            pdfDocumentLoader = FakePdfDocumentLoader { _, _ ->
                throw SecurityException("Permission revoked")
            }
        )

        val result = useCase(context, "content://pdf/revoked.pdf")
        assertTrue(result is ReaderOpenResult.Error)
        assertTrue(fakeRepository.getRecentDocuments().first().isEmpty())
    }

    @Test
    fun openDocument_passwordProtected_returnsPasswordRequiredAndDoesNotMarkOpened() = runBlocking {
        fakeRepository.importSinglePdf(Uri.parse("content://pdf/locked.pdf"))
        val useCase = OpenPdfReaderUseCase(
            pdfRepository = fakeRepository,
            pdfDocumentLoader = FakePdfDocumentLoader { _, password ->
                if (password == "secret") FakeAndroidXPdfDocument(pageCount = 12)
                else throw PdfPasswordException("Password required")
            }
        )

        val firstAttempt = useCase(context, "content://pdf/locked.pdf")
        assertTrue(firstAttempt is ReaderOpenResult.PasswordRequired)
        assertFalse((firstAttempt as ReaderOpenResult.PasswordRequired).isIncorrectPassword)
        assertTrue(fakeRepository.getRecentDocuments().first().isEmpty())

        val wrongAttempt = useCase(context, "content://pdf/locked.pdf", password = "wrong")
        assertTrue(wrongAttempt is ReaderOpenResult.PasswordRequired)
        assertTrue((wrongAttempt as ReaderOpenResult.PasswordRequired).isIncorrectPassword)

        val successAttempt = useCase(context, "content://pdf/locked.pdf", password = "secret")
        assertTrue(successAttempt is ReaderOpenResult.Success)
        assertEquals(12, (successAttempt as ReaderOpenResult.Success).totalPages)
        assertEquals(1, fakeRepository.getRecentDocuments().first().size)
    }

    @Test
    fun openDocument_zeroPages_closesPdfDocumentAndReturnsError() = runBlocking {
        fakeRepository.importSinglePdf(Uri.parse("content://pdf/empty.pdf"))
        val emptyDoc = FakeAndroidXPdfDocument(pageCount = 0)
        val useCase = OpenPdfReaderUseCase(
            pdfRepository = fakeRepository,
            pdfDocumentLoader = FakePdfDocumentLoader { _, _ -> emptyDoc }
        )

        val result = useCase(context, "content://pdf/empty.pdf")
        assertTrue(result is ReaderOpenResult.Error)
        assertTrue(emptyDoc.isClosed)
        assertTrue(fakeRepository.getRecentDocuments().first().isEmpty())
    }

    @Test
    fun openDocument_validPdf_marksOpenedAndRestoresLastReadingPage() = runBlocking {
        val uri = "content://pdf/book.pdf"
        fakeRepository.importSinglePdf(Uri.parse(uri))
        fakeRepository.updateReadingPage(uri, 17)
        val loadedDoc = FakeAndroidXPdfDocument(uri = Uri.parse(uri), pageCount = 321)
        val useCase = OpenPdfReaderUseCase(
            pdfRepository = fakeRepository,
            pdfDocumentLoader = FakePdfDocumentLoader { _, _ -> loadedDoc }
        )

        val result = useCase(context, uri)
        assertTrue(result is ReaderOpenResult.Success)
        val success = result as ReaderOpenResult.Success
        assertEquals(321, success.totalPages)
        assertEquals(17, success.initialPage)
        assertEquals(321, success.document.pageCount)
        assertFalse(loadedDoc.isClosed)
        assertEquals(1, fakeRepository.getRecentDocuments().first().size)
        assertEquals(321, fakeRepository.getDocumentMetadata(uri)?.pageCount)
    }

    @Test
    fun openExternalDocument_metadataNotFound_createsTransientDocument() = runBlocking {
        val uri = "content://external/document.pdf"
        val successDoc = FakeAndroidXPdfDocument(uri = Uri.parse(uri), pageCount = 10)
        val useCase = OpenPdfReaderUseCase(
            pdfRepository = fakeRepository,
            pdfDocumentLoader = FakePdfDocumentLoader { _, _ -> successDoc }
        )

        val result = useCase(context, uri)
        assertTrue(result is ReaderOpenResult.Success)
        val success = result as ReaderOpenResult.Success
        
        assertEquals(10, success.totalPages)
        assertEquals("External Document", success.document.filename)
        // Since it wasn't imported, it should not be in the recent documents repository.
        val recent = fakeRepository.getRecentDocuments().first()
        assertEquals(0, recent.size)
    }
}
