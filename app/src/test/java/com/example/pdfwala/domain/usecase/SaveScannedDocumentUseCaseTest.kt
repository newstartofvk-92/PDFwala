package com.example.pdfwala.domain.usecase

import android.net.Uri
import com.example.pdfwala.data.FakePdfRepository
import com.example.pdfwala.data.storage.InsufficientStorageException
import com.example.pdfwala.data.storage.InvalidScannedPdfException
import com.example.pdfwala.data.storage.ScannedPdfStore
import com.example.pdfwala.data.storage.SourcePdfUnreadableException
import com.example.pdfwala.data.storage.StagedPdfFile
import com.example.pdfwala.data.storage.StoredPdfFile
import com.example.pdfwala.domain.model.PdfDocument
import com.example.pdfwala.domain.repository.PdfRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

private class FakeScannedPdfStore : ScannedPdfStore {
    var stageBehavior: suspend (Uri, Int?) -> StagedPdfFile = { _, pages ->
        val path = "/app/files/scanned_staging/stage_${stagedFiles.size + 1}.pdf"
        StagedPdfFile(
            stagedFilePath = path,
            sizeBytes = 4096L,
            pageCount = pages ?: 2
        ).also { stagedFiles += path }
    }

    var promoteBehavior: suspend (StagedPdfFile, String?, (String) -> Boolean) -> StoredPdfFile =
        { staged, name, _ ->
            val finalName = name ?: "Scan.pdf"
            StoredPdfFile(
                contentUri = "content://in.niyammitra.pdfwala.fileprovider/scanned_pdfs/$finalName",
                filename = finalName,
                sizeBytes = staged.sizeBytes,
                lastModifiedMillis = 12345L,
                pageCount = staged.pageCount,
                mimeType = StoredPdfFile.PDF_MIME_TYPE
            )
        }

    val stagedFiles = linkedSetOf<String>()
    val deletedCopies = mutableListOf<String>()
    val deletedStagedPaths = mutableListOf<String>()
    val rolledBackTargets = mutableListOf<Pair<String, String>>()
    val cleanedTempUris = mutableListOf<Uri>()
    var stageCalls = 0
    var promoteCalls = 0

    override suspend fun stageScannedPdf(sourceUri: Uri, reportedPageCount: Int?): StagedPdfFile {
        stageCalls++
        return stageBehavior(sourceUri, reportedPageCount)
    }

    override suspend fun promoteStagedToDurable(
        stagedFile: StagedPdfFile,
        desiredFilename: String?,
        existingFilenameCheck: (String) -> Boolean
    ): StoredPdfFile {
        promoteCalls++
        return promoteBehavior(stagedFile, desiredFilename, existingFilenameCheck)
    }

    override suspend fun rollbackDurableToStaging(contentUri: String, stagedFilePath: String): Boolean {
        rolledBackTargets += contentUri to stagedFilePath
        stagedFiles += stagedFilePath
        return true
    }

    override suspend fun existsStagedFile(stagedFilePath: String): Boolean {
        return stagedFilePath in stagedFiles
    }

    override suspend fun deleteStagedFile(stagedFilePath: String) {
        stagedFiles.remove(stagedFilePath)
        deletedStagedPaths += stagedFilePath
    }

    override suspend fun pruneAbandonedStagingFiles(keepStagedFilePath: String?, maxAgeMillis: Long) = Unit

    override suspend fun copyToDurableStorage(
        sourceUri: Uri,
        desiredFilename: String?,
        reportedPageCount: Int?,
        existingFilenameCheck: (String) -> Boolean
    ): StoredPdfFile {
        val staged = stageScannedPdf(sourceUri, reportedPageCount)
        return promoteStagedToDurable(staged, desiredFilename, existingFilenameCheck)
    }

    override suspend fun deleteDurableCopy(contentUri: String) {
        deletedCopies += contentUri
    }

    override suspend fun cleanupTemporaryUri(sourceUri: Uri) {
        cleanedTempUris += sourceUri
    }
}

@RunWith(RobolectricTestRunner::class)
class SaveScannedDocumentUseCaseTest {

    private lateinit var fakeStore: FakeScannedPdfStore
    private lateinit var fakeRepository: FakePdfRepository

    @Before
    fun setUp() {
        fakeStore = FakeScannedPdfStore()
        fakeRepository = FakePdfRepository()
    }

    @Test
    fun invoke_validScan_stagesPromotesRegistersAndCleansTemporaryAndStagedFiles() = runBlocking {
        val useCase = SaveScannedDocumentUseCase(fakeStore, fakeRepository)
        val sourceUri = Uri.parse("content://mlkit/cache/scan_123.pdf")

        val result = useCase(
            sourcePdfUri = sourceUri,
            desiredFilename = "Notes.pdf",
            reportedPageCount = 4
        )

        assertTrue(result is SaveScannedPdfResult.Success)
        val success = result as SaveScannedPdfResult.Success
        assertEquals("Notes.pdf", success.document.filename)
        assertEquals(4, success.document.pageCount)
        assertEquals(1, success.document.lastReadingPage)
        assertTrue(success.document.isIndividuallyImported)
        assertEquals("application/pdf", success.mimeType)

        val docs = fakeRepository.getAllDocuments().first()
        assertEquals(1, docs.size)
        assertEquals(listOf(sourceUri), fakeStore.cleanedTempUris)
        assertEquals(1, fakeStore.deletedStagedPaths.size)
    }

    @Test
    fun invoke_emptyUriOrZeroPages_returnsNonRecoverableRequiresRescan() = runBlocking {
        val useCase = SaveScannedDocumentUseCase(fakeStore, fakeRepository)

        val emptyUriResult = useCase(Uri.EMPTY, reportedPageCount = 1)
        assertTrue(emptyUriResult is SaveScannedPdfResult.Failure)
        val emptyFailure = emptyUriResult as SaveScannedPdfResult.Failure
        assertFalse(emptyFailure.isRecoverable)
        assertTrue(emptyFailure.requiresRescan)

        val zeroPageResult = useCase(Uri.parse("content://mlkit/cache/scan.pdf"), reportedPageCount = 0)
        assertTrue(zeroPageResult is SaveScannedPdfResult.Failure)
        val zeroFailure = zeroPageResult as SaveScannedPdfResult.Failure
        assertFalse(zeroFailure.isRecoverable)
        assertTrue(zeroFailure.requiresRescan)
    }

    @Test
    fun invoke_insufficientStorageBeforeStaging_returnsRecoverableFailureWithoutStagedFile() = runBlocking {
        fakeStore.stageBehavior = { _, _ ->
            throw InsufficientStorageException("Storage full")
        }
        val useCase = SaveScannedDocumentUseCase(fakeStore, fakeRepository)

        val result = useCase(Uri.parse("content://mlkit/cache/scan.pdf"), reportedPageCount = 2)
        assertTrue(result is SaveScannedPdfResult.Failure)
        val failure = result as SaveScannedPdfResult.Failure
        assertTrue(failure.isRecoverable)
        assertFalse(failure.requiresRescan)
        assertNull(failure.stagedFile)
    }

    @Test
    fun invoke_sourceUnreadable_returnsNonRecoverableWithRescanInstruction() = runBlocking {
        fakeStore.stageBehavior = { _, _ ->
            throw SourcePdfUnreadableException("Temporary permission expired")
        }
        val useCase = SaveScannedDocumentUseCase(fakeStore, fakeRepository)

        val result = useCase(Uri.parse("content://mlkit/cache/expired.pdf"), reportedPageCount = 2)
        assertTrue(result is SaveScannedPdfResult.Failure)
        val failure = result as SaveScannedPdfResult.Failure
        assertFalse(failure.isRecoverable)
        assertTrue(failure.requiresRescan)
        assertTrue(failure.message.contains("scan the document again", ignoreCase = true))
    }

    @Test
    fun invoke_invalidDocument_returnsNonRecoverableRequiresRescan() = runBlocking {
        fakeStore.stageBehavior = { _, _ ->
            throw InvalidScannedPdfException("Invalid PDF")
        }
        val useCase = SaveScannedDocumentUseCase(fakeStore, fakeRepository)

        val result = useCase(Uri.parse("content://mlkit/cache/scan.pdf"), reportedPageCount = 2)
        assertTrue(result is SaveScannedPdfResult.Failure)
        val failure = result as SaveScannedPdfResult.Failure
        assertFalse(failure.isRecoverable)
        assertTrue(failure.requiresRescan)
    }

    @Test
    fun invoke_repositoryRegistrationFails_rollsBackToStaging_andRetrySucceedsWithoutTouchingSourceUri() = runBlocking {
        var failRegister = true
        val controllableRepo = object : PdfRepository by fakeRepository {
            override suspend fun registerDocument(document: PdfDocument): PdfDocument {
                if (failRegister) {
                    throw IllegalStateException("Room write failed")
                }
                return fakeRepository.registerDocument(document)
            }
        }
        val useCase = SaveScannedDocumentUseCase(fakeStore, controllableRepo)
        val sourceUri = Uri.parse("content://mlkit/cache/scan.pdf")

        val failedResult = useCase(sourceUri, desiredFilename = "Scan.pdf", reportedPageCount = 2)
        assertTrue(failedResult is SaveScannedPdfResult.Failure)
        val failure = failedResult as SaveScannedPdfResult.Failure
        assertTrue(failure.isRecoverable)
        assertFalse(failure.requiresRescan)
        assertNotNull(failure.stagedFile)
        assertEquals(1, fakeStore.rolledBackTargets.size)
        assertEquals(listOf(sourceUri), fakeStore.cleanedTempUris)

        // Now make original ML Kit URI unreadable; retry using staged file must still succeed!
        fakeStore.stageBehavior = { _, _ ->
            throw SourcePdfUnreadableException("Original ML Kit URI expired")
        }
        failRegister = false

        val retryResult = useCase(
            sourcePdfUri = sourceUri,
            desiredFilename = "Scan.pdf",
            reportedPageCount = 2,
            existingStagedFile = failure.stagedFile
        )
        assertTrue(retryResult is SaveScannedPdfResult.Success)
        assertEquals(1, fakeStore.stageCalls)
        assertEquals(2, fakeStore.promoteCalls)
        assertEquals(1, fakeRepository.getAllDocuments().first().size)
    }

    @Test
    fun discardStagedScan_removesAbandonedStagedFile() = runBlocking {
        val useCase = SaveScannedDocumentUseCase(fakeStore, fakeRepository)
        val staged = fakeStore.stageScannedPdf(Uri.parse("content://mlkit/a.pdf"), 1)
        assertTrue(useCase.hasStagedScan(staged.stagedFilePath))

        useCase.discardStagedScan(staged.stagedFilePath)
        assertFalse(useCase.hasStagedScan(staged.stagedFilePath))
    }
}
