package com.example.pdfwala.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.pdfwala.data.local.db.PdfDatabase
import com.example.pdfwala.data.local.db.PdfDocumentDao
import com.example.pdfwala.data.local.db.PdfDocumentEntity
import com.example.pdfwala.data.local.db.PdfDocumentFolderCrossRef
import com.example.pdfwala.data.local.db.PdfFolderDao
import com.example.pdfwala.data.local.db.PdfFolderEntity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PdfDocumentDaoTest {

    private lateinit var database: PdfDatabase
    private lateinit var documentDao: PdfDocumentDao
    private lateinit var folderDao: PdfFolderDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, PdfDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        documentDao = database.pdfDocumentDao()
        folderDao = database.pdfFolderDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun sameDocumentAssociatedWithFolderAAndFolderB() = runBlocking {
        val folderA = PdfFolderEntity("content://tree/A", "Folder A", 100L, 100L)
        val folderB = PdfFolderEntity("content://tree/B", "Folder B", 200L, 200L)
        folderDao.insertFolder(folderA)
        folderDao.insertFolder(folderB)

        val doc = PdfDocumentEntity("content://pdf/shared", "Shared.pdf", 1024L, 100L, 100L)
        documentDao.upsertPreservingProgress(listOf(doc), folderUri = folderA.uri)
        documentDao.upsertPreservingProgress(listOf(doc), folderUri = folderB.uri)

        val folderAUris = documentDao.getFolderUrisForDocument("content://pdf/shared")
        assertEquals(2, folderAUris.size)
        assertTrue(folderAUris.contains(folderA.uri))
        assertTrue(folderAUris.contains(folderB.uri))
    }

    @Test
    fun scanningFolderB_doesNotOverwriteFolderAAssociation() = runBlocking {
        val folderA = PdfFolderEntity("content://tree/A", "Folder A", 100L, 100L)
        val folderB = PdfFolderEntity("content://tree/B", "Folder B", 200L, 200L)
        folderDao.insertFolder(folderA)
        folderDao.insertFolder(folderB)

        val doc = PdfDocumentEntity("content://pdf/shared", "Shared.pdf", 1024L, 100L, 100L)
        documentDao.upsertPreservingProgress(listOf(doc), folderUri = folderA.uri)
        documentDao.upsertPreservingProgress(listOf(doc), folderUri = folderB.uri)

        val docsFolderA = documentDao.getDocumentsForFolder(folderA.uri)
        val docsFolderB = documentDao.getDocumentsForFolder(folderB.uri)
        assertEquals(1, docsFolderA.size)
        assertEquals(1, docsFolderB.size)
        assertEquals("content://pdf/shared", docsFolderA[0].uri)
        assertEquals("content://pdf/shared", docsFolderB[0].uri)
    }

    @Test
    fun removingFolderA_preservesDocumentAssociatedWithFolderB() = runBlocking {
        val folderA = PdfFolderEntity("content://tree/A", "Folder A", 100L, 100L)
        val folderB = PdfFolderEntity("content://tree/B", "Folder B", 200L, 200L)
        folderDao.insertFolder(folderA)
        folderDao.insertFolder(folderB)

        val doc = PdfDocumentEntity("content://pdf/shared", "Shared.pdf", 1024L, 100L, 100L)
        documentDao.upsertPreservingProgress(listOf(doc), folderUri = folderA.uri)
        documentDao.upsertPreservingProgress(listOf(doc), folderUri = folderB.uri)

        documentDao.safeRemoveFolder(folderA.uri, folderDao)

        val retrieved = documentDao.getDocumentByUri("content://pdf/shared")
        assertNotNull(retrieved)
        val docsFolderB = documentDao.getDocumentsForFolder(folderB.uri)
        assertEquals(1, docsFolderB.size)
    }

    @Test
    fun removingBothFolders_deletesNonIndividuallyImportedOrphanDocument() = runBlocking {
        val folderA = PdfFolderEntity("content://tree/A", "Folder A", 100L, 100L)
        val folderB = PdfFolderEntity("content://tree/B", "Folder B", 200L, 200L)
        folderDao.insertFolder(folderA)
        folderDao.insertFolder(folderB)

        val doc = PdfDocumentEntity("content://pdf/shared", "Shared.pdf", 1024L, 100L, 100L, isIndividuallyImported = false)
        documentDao.upsertPreservingProgress(listOf(doc), folderUri = folderA.uri)
        documentDao.upsertPreservingProgress(listOf(doc), folderUri = folderB.uri)

        documentDao.safeRemoveFolder(folderA.uri, folderDao)
        documentDao.safeRemoveFolder(folderB.uri, folderDao)

        val retrieved = documentDao.getDocumentByUri("content://pdf/shared")
        assertNull(retrieved)
    }

    @Test
    fun individuallyImportedDocuments_surviveFolderRemoval() = runBlocking {
        val folderA = PdfFolderEntity("content://tree/A", "Folder A", 100L, 100L)
        folderDao.insertFolder(folderA)

        val importedDoc = PdfDocumentEntity(
            uri = "content://pdf/imported",
            filename = "Imported.pdf",
            size = 1024L,
            lastModified = 100L,
            dateAdded = 100L,
            isIndividuallyImported = true
        )
        documentDao.upsertPreservingProgress(listOf(importedDoc), folderUri = folderA.uri)

        documentDao.safeRemoveFolder(folderA.uri, folderDao)

        val retrieved = documentDao.getDocumentByUri("content://pdf/imported")
        assertNotNull(retrieved)
        assertTrue(retrieved!!.isIndividuallyImported)
    }

    @Test
    fun individuallyImportedDocuments_remainProtectedAfterFolderScanning() = runBlocking {
        val importedDoc = PdfDocumentEntity(
            uri = "content://pdf/file1",
            filename = "File.pdf",
            size = 1024L,
            lastModified = 100L,
            dateAdded = 100L,
            isIndividuallyImported = true
        )
        documentDao.upsertPreservingProgress(listOf(importedDoc), folderUri = null)

        val folderA = PdfFolderEntity("content://tree/A", "Folder A", 100L, 100L)
        folderDao.insertFolder(folderA)

        val scannedDuplicate = PdfDocumentEntity(
            uri = "content://pdf/file1",
            filename = "File.pdf",
            size = 1024L,
            lastModified = 100L,
            dateAdded = 200L,
            isIndividuallyImported = false
        )
        documentDao.upsertPreservingProgress(listOf(scannedDuplicate), folderUri = folderA.uri)

        documentDao.safeRemoveFolder(folderA.uri, folderDao)

        val retrieved = documentDao.getDocumentByUri("content://pdf/file1")
        assertNotNull(retrieved)
        assertTrue(retrieved!!.isIndividuallyImported)
    }

    @Test
    fun readingProgressAndLastOpened_surviveRescanning() = runBlocking {
        val initial = PdfDocumentEntity(
            uri = "content://pdf/doc1",
            filename = "Doc.pdf",
            size = 1024L,
            lastModified = 100L,
            dateAdded = 100L,
            lastOpenedTimestamp = 8888L,
            lastReadingPage = 25
        )
        documentDao.upsertPreservingProgress(listOf(initial))

        val scanned = PdfDocumentEntity(
            uri = "content://pdf/doc1",
            filename = "Doc.pdf",
            size = 2048L,
            lastModified = 200L,
            dateAdded = 200L,
            lastOpenedTimestamp = 0L,
            lastReadingPage = 1
        )
        documentDao.upsertPreservingProgress(listOf(scanned))

        val retrieved = documentDao.getDocumentByUri("content://pdf/doc1")
        assertNotNull(retrieved)
        assertEquals(25, retrieved!!.lastReadingPage)
        assertEquals(8888L, retrieved.lastOpenedTimestamp)
        assertEquals(2048L, retrieved.size)
    }

    @Test
    fun duplicateFolderDocumentAssociations_arePrevented() = runBlocking {
        val folderA = PdfFolderEntity("content://tree/A", "Folder A", 100L, 100L)
        folderDao.insertFolder(folderA)

        val doc1 = PdfDocumentEntity("content://pdf/1", "File.pdf", 100L, 100L, 100L)
        documentDao.insertIgnore(doc1)

        val crossRef1 = PdfDocumentFolderCrossRef(doc1.uri, folderA.uri)
        val crossRef2 = PdfDocumentFolderCrossRef(doc1.uri, folderA.uri)

        documentDao.insertCrossRef(crossRef1)
        documentDao.insertCrossRef(crossRef2)

        val folderUris = documentDao.getFolderUrisForDocument("content://pdf/1")
        assertEquals(1, folderUris.size)
    }
}
