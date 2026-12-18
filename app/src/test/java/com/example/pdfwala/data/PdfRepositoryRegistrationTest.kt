package com.example.pdfwala.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.pdfwala.data.local.db.PdfDatabase
import com.example.pdfwala.data.local.db.PdfFolderEntity
import com.example.pdfwala.data.repository.PdfRepositoryImpl
import com.example.pdfwala.data.storage.SafDocumentScanner
import com.example.pdfwala.domain.model.PdfDocument
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PdfRepositoryRegistrationTest {

    private lateinit var context: Context
    private lateinit var database: PdfDatabase
    private lateinit var repository: PdfRepositoryImpl

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, PdfDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = PdfRepositoryImpl(
            documentDao = database.pdfDocumentDao(),
            folderDao = database.pdfFolderDao(),
            safScanner = SafDocumentScanner(context)
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun registerDocument_persistsScannedDocumentAndSurvivesFolderRemoval() = runBlocking {
        val folderUri = "content://tree/docs"
        database.pdfFolderDao().insertFolder(
            PdfFolderEntity(folderUri, "Docs", 100L, 100L)
        )

        val scannedDoc = PdfDocument(
            uri = "content://in.niyammitra.pdfwala.fileprovider/scanned_pdfs/Scan_20261216_103000.pdf",
            filename = "Scan_20261216_103000.pdf",
            size = 12345L,
            lastModified = 1000L,
            dateAdded = 1000L,
            lastOpenedTimestamp = 0L,
            lastReadingPage = 1,
            pageCount = 4,
            isIndividuallyImported = true
        )

        repository.registerDocument(scannedDoc)

        val allDocs = repository.getAllDocuments().first()
        assertEquals(1, allDocs.size)
        assertEquals(scannedDoc.filename, allDocs[0].filename)
        assertEquals(4, allDocs[0].pageCount)
        assertEquals(1, allDocs[0].lastReadingPage)

        // Removing a saved folder must never orphan/delete scanned documents
        repository.removeFolder(folderUri)
        val remaining = repository.getDocumentMetadata(scannedDoc.uri)
        assertNotNull(remaining)
        assertEquals(scannedDoc.uri, remaining?.uri)
    }
}
