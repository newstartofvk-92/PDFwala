package com.example.pdfwala.data.storage

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
class LocalScannedPdfStoreTest {

    private lateinit var context: Context
    private lateinit var testRoot: File
    private lateinit var durableDir: File
    private lateinit var stagingDir: File
    private lateinit var tempDir: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        testRoot = File(context.cacheDir, "store_test_${System.nanoTime()}").apply { mkdirs() }
        durableDir = File(testRoot, "scanned_pdfs").apply { mkdirs() }
        stagingDir = File(testRoot, "scanned_staging").apply { mkdirs() }
        tempDir = File(testRoot, "cache").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        testRoot.deleteRecursively()
    }

    private fun createStore(
        availableBytes: Long = 50L * 1024L * 1024L,
        validator: (File) -> Int = { 2 }
    ): LocalScannedPdfStore {
        return LocalScannedPdfStore(
            context = context,
            storageDirectoryProvider = { durableDir },
            stagingDirectoryProvider = { stagingDir },
            uriForFile = { file -> Uri.parse("content://in.niyammitra.pdfwala.fileprovider/scanned_pdfs/${file.name}") },
            availableBytesProvider = { availableBytes },
            pdfPageCountValidator = validator
        )
    }

    private fun createValidSamplePdf(name: String = "temp_scan.pdf"): File {
        val file = File(tempDir, name)
        file.writeBytes("%PDF-1.4\n1 0 obj\n<<>>\nendobj\ntrailer\n<<>>\n%%EOF".toByteArray())
        return file
    }

    @Test
    fun copyToDurableStorage_copiesValidPdfAndAvoidsDuplicateOverwrites() = runBlocking {
        var nextReportedPages = 2
        val store = createStore(validator = { nextReportedPages })
        val source1 = createValidSamplePdf("scan1.pdf")
        val source2 = createValidSamplePdf("scan2.pdf")

        val first = store.copyToDurableStorage(
            sourceUri = Uri.fromFile(source1),
            desiredFilename = "Invoice.pdf",
            reportedPageCount = 2
        )
        nextReportedPages = 3
        val second = store.copyToDurableStorage(
            sourceUri = Uri.fromFile(source2),
            desiredFilename = "Invoice.pdf",
            reportedPageCount = 3
        )

        assertEquals("Invoice.pdf", first.filename)
        assertEquals("Invoice (1).pdf", second.filename)
        assertEquals(2, first.pageCount)
        assertEquals(3, second.pageCount)
        assertEquals(StoredPdfFile.PDF_MIME_TYPE, first.mimeType)
        assertTrue(File(durableDir, "Invoice.pdf").exists())
        assertTrue(File(durableDir, "Invoice (1).pdf").exists())
        assertTrue(stagingDir.listFiles().isNullOrEmpty())
    }

    @Test(expected = InvalidScannedPdfException::class)
    fun copyToDurableStorage_emptyFile_throwsInvalidScannedPdfException(): Unit = runBlocking {
        val store = createStore()
        val emptyFile = File(tempDir, "empty.pdf").apply { writeBytes(ByteArray(0)) }

        store.copyToDurableStorage(
            sourceUri = Uri.fromFile(emptyFile),
            desiredFilename = "empty.pdf",
            reportedPageCount = 1
        )
    }

    @Test(expected = InvalidScannedPdfException::class)
    fun copyToDurableStorage_nonPdfBytes_throwsInvalidScannedPdfException(): Unit = runBlocking {
        val store = createStore()
        val fakeFile = File(tempDir, "fake.pdf").apply { writeText("NOT A PDF FILE") }

        store.copyToDurableStorage(
            sourceUri = Uri.fromFile(fakeFile),
            desiredFilename = "fake.pdf",
            reportedPageCount = 1
        )
    }

    @Test
    fun stageScannedPdf_truncatedPdfBodyWithValidHeader_rejectsAndCleansStagingAndDurable() = runBlocking {
        val store = createStore(validator = {
            throw IOException("Truncated PDF xref table")
        })
        val truncated = File(tempDir, "truncated.pdf").apply {
            writeBytes("%PDF-1.4\n1 0 obj\n<< /Type /Catalog".toByteArray())
        }

        var thrown: Throwable? = null
        try {
            store.stageScannedPdf(Uri.fromFile(truncated), reportedPageCount = 1)
        } catch (t: Throwable) {
            thrown = t
        }

        assertTrue(thrown is InvalidScannedPdfException)
        assertTrue(stagingDir.listFiles().isNullOrEmpty())
        assertTrue(durableDir.listFiles().isNullOrEmpty())
    }

    @Test
    fun stageScannedPdf_defaultValidator_rejectsCorruptBodyDespitePdfHeader() = runBlocking {
        val store = LocalScannedPdfStore(
            context = context,
            storageDirectoryProvider = { durableDir },
            stagingDirectoryProvider = { stagingDir },
            uriForFile = { file -> Uri.parse("content://in.niyammitra.pdfwala.fileprovider/scanned_pdfs/${file.name}") }
        )
        val corruptWithHeader = File(tempDir, "corrupt_body.pdf").apply {
            writeBytes("%PDF-1.7\ngarbage-non-pdf-body-bytes".toByteArray())
        }

        var thrown: Throwable? = null
        try {
            store.stageScannedPdf(Uri.fromFile(corruptWithHeader), reportedPageCount = 1)
        } catch (t: Throwable) {
            thrown = t
        }

        assertTrue(thrown is InvalidScannedPdfException)
        assertTrue(stagingDir.listFiles().isNullOrEmpty())
        assertTrue(durableDir.listFiles().isNullOrEmpty())
    }

    @Test
    fun stageScannedPdf_zeroPagePdf_throwsAndCleansTempFiles() = runBlocking {
        val store = createStore(validator = { 0 })
        val source = createValidSamplePdf("zero_pages.pdf")

        var thrown: Throwable? = null
        try {
            store.stageScannedPdf(Uri.fromFile(source), reportedPageCount = null)
        } catch (t: Throwable) {
            thrown = t
        }

        assertTrue(thrown is InvalidScannedPdfException)
        assertTrue(stagingDir.listFiles().isNullOrEmpty())
        assertTrue(durableDir.listFiles().isNullOrEmpty())
    }

    @Test
    fun stageScannedPdf_reportedPageCountMismatch_throwsAndDoesNotPromote() = runBlocking {
        val store = createStore(validator = { 1 })
        val source = createValidSamplePdf("mismatch.pdf")

        var thrown: Throwable? = null
        try {
            store.stageScannedPdf(Uri.fromFile(source), reportedPageCount = 3)
        } catch (t: Throwable) {
            thrown = t
        }

        assertTrue(thrown is InvalidScannedPdfException)
        assertTrue(stagingDir.listFiles().isNullOrEmpty())
        assertTrue(durableDir.listFiles().isNullOrEmpty())
    }

    @Test(expected = InsufficientStorageException::class)
    fun copyToDurableStorage_insufficientStorage_throwsInsufficientStorageException(): Unit = runBlocking {
        val store = createStore(availableBytes = 10L)
        val source = createValidSamplePdf("large.pdf")

        store.copyToDurableStorage(
            sourceUri = Uri.fromFile(source),
            desiredFilename = "large.pdf",
            reportedPageCount = 2
        )
    }

    @Test(expected = SourcePdfUnreadableException::class)
    fun copyToDurableStorage_missingSourceUri_throwsSourcePdfUnreadableException(): Unit = runBlocking {
        val store = createStore()
        val missingFile = File(tempDir, "does_not_exist.pdf")

        store.copyToDurableStorage(
            sourceUri = Uri.fromFile(missingFile),
            desiredFilename = "missing.pdf",
            reportedPageCount = 2
        )
    }

    @Test
    fun stagePromoteAndRollback_preservesStagingCopyWithoutLeavingDurableDuplicate() = runBlocking {
        val store = createStore(validator = { 2 })
        val source = createValidSamplePdf("staged.pdf")

        val staged = store.stageScannedPdf(Uri.fromFile(source), reportedPageCount = 2)
        assertTrue(File(staged.stagedFilePath).exists())
        assertTrue(store.existsStagedFile(staged.stagedFilePath))

        val promoted = store.promoteStagedToDurable(
            stagedFile = staged,
            desiredFilename = "StagedDoc.pdf"
        )
        assertTrue(File(durableDir, "StagedDoc.pdf").exists())
        assertFalse(File(staged.stagedFilePath).exists())

        val rolledBack = store.rollbackDurableToStaging(promoted.contentUri, staged.stagedFilePath)
        assertTrue(rolledBack)
        assertFalse(File(durableDir, "StagedDoc.pdf").exists())
        assertTrue(File(staged.stagedFilePath).exists())

        val retried = store.promoteStagedToDurable(
            stagedFile = staged,
            desiredFilename = "StagedDoc.pdf"
        )
        assertEquals("StagedDoc.pdf", retried.filename)
        assertTrue(File(durableDir, "StagedDoc.pdf").exists())
        assertTrue(stagingDir.listFiles().isNullOrEmpty())
    }

    @Test
    fun deleteDurableCopy_removesOnlyTargetedFile() = runBlocking {
        val store = createStore(validator = { 1 })
        val source = createValidSamplePdf("delete_me.pdf")
        val stored = store.copyToDurableStorage(
            sourceUri = Uri.fromFile(source),
            desiredFilename = "DeleteMe.pdf",
            reportedPageCount = 1
        )

        val targetFile = File(durableDir, "DeleteMe.pdf")
        assertTrue(targetFile.exists())

        store.deleteDurableCopy(stored.contentUri)
        assertFalse(targetFile.exists())
    }

    @Test
    fun cleanupTemporaryUri_deletesFileInsideAppCacheDirOnly_andPreservesStagingAndDurable(): Unit = runBlocking {
        val store = createStore()
        val cacheTemp = File(context.cacheDir, "mlkit_temp_${System.nanoTime()}.pdf").apply {
            writeBytes("%PDF-1.4\n%%EOF".toByteArray())
        }
        val durableFile = File(durableDir, "KeepMe.pdf").apply {
            writeBytes("%PDF-1.4\n%%EOF".toByteArray())
        }
        val stagedFile = File(stagingDir, "KeepStaged.pdf").apply {
            writeBytes("%PDF-1.4\n%%EOF".toByteArray())
        }

        store.cleanupTemporaryUri(Uri.fromFile(cacheTemp))
        store.cleanupTemporaryUri(Uri.fromFile(durableFile))
        store.cleanupTemporaryUri(Uri.fromFile(stagedFile))

        assertFalse(cacheTemp.exists())
        assertTrue(durableFile.exists())
        assertTrue(stagedFile.exists())
        Unit
    }
}
