package com.example.pdfwala.data.sharing

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.core.content.IntentCompat
import androidx.test.core.app.ApplicationProvider
import com.example.pdfwala.data.storage.LocalScannedPdfStore
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileNotFoundException

private class FakeSafContentProvider : ContentProvider() {
    enum class Mode {
        READABLE,
        SECURITY_EXCEPTION,
        FILE_NOT_FOUND
    }

    var mode: Mode = Mode.READABLE
    var backingFile: File? = null

    override fun onCreate(): Boolean = true

    override fun openAssetFile(uri: Uri, mode: String): android.content.res.AssetFileDescriptor? {
        return when (this.mode) {
            Mode.READABLE -> {
                val file = backingFile ?: throw FileNotFoundException("Missing test file")
                val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                android.content.res.AssetFileDescriptor(pfd, 0, file.length())
            }
            Mode.SECURITY_EXCEPTION -> throw SecurityException("Permission revoked for $uri")
            Mode.FILE_NOT_FOUND -> throw FileNotFoundException("Document missing for $uri")
        }
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? = null

    override fun getType(uri: Uri): String = "application/pdf"
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?
    ): Int = 0
}

@RunWith(RobolectricTestRunner::class)
class AndroidPdfShareGatewayTest {

    private lateinit var context: Context
    private lateinit var scannedDir: File
    private lateinit var tempRoot: File
    private lateinit var gateway: AndroidPdfShareGateway
    private lateinit var authority: String

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        authority = "${context.packageName}.fileprovider"
        tempRoot = File(context.filesDir, "test_share_root_${System.nanoTime()}").apply { mkdirs() }
        scannedDir = File(tempRoot, LocalScannedPdfStore.SCANNED_PDFS_DIR).apply { mkdirs() }
        gateway = AndroidPdfShareGateway(
            context = context,
            fileProviderAuthority = authority,
            scannedPdfDirProvider = { scannedDir },
            fileProviderUriFactory = { file ->
                Uri.parse("content://$authority/${LocalScannedPdfStore.SCANNED_PDFS_DIR}/${file.name}")
            }
        )
    }

    @After
    fun tearDown() {
        tempRoot.deleteRecursively()
    }

    @Test
    fun prepareShare_scannedPdfContentUri_buildsChooserWithFileProviderUriAndReadGrant() = runTest {
        val pdfFile = File(scannedDir, "Scan_2026.pdf").apply {
            writeBytes("%PDF-1.4\n%test\n".toByteArray())
        }
        val storedContentUri = "content://$authority/${LocalScannedPdfStore.SCANNED_PDFS_DIR}/${pdfFile.name}"

        val resolution = gateway.prepareShare(storedContentUri, "Scan_2026.pdf")

        assertTrue(resolution is PdfShareResolution.Ready)
        val ready = resolution as PdfShareResolution.Ready
        assertEquals(Uri.parse(storedContentUri), ready.shareUri)
        assertEquals("Scan_2026.pdf", ready.filename)

        val chooser = ready.chooserIntent
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        assertTrue((chooser.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)

        val targetSendIntent = IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java)
        assertNotNull(targetSendIntent)
        targetSendIntent!!
        assertEquals(Intent.ACTION_SEND, targetSendIntent.action)
        assertEquals(AndroidPdfShareGateway.PDF_MIME_TYPE, targetSendIntent.type)
        assertEquals("Scan_2026.pdf", targetSendIntent.getStringExtra(Intent.EXTRA_SUBJECT))
        assertTrue((targetSendIntent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)

        val streamUri = IntentCompat.getParcelableExtra(targetSendIntent, Intent.EXTRA_STREAM, Uri::class.java)
        assertEquals(Uri.parse(storedContentUri), streamUri)

        val clipData = targetSendIntent.clipData
        assertNotNull(clipData)
        assertTrue(clipData!!.description.hasMimeType(AndroidPdfShareGateway.PDF_MIME_TYPE))
        assertEquals(Uri.parse(storedContentUri), clipData.getItemAt(0).uri)
    }

    @Test
    fun prepareShare_scannedPdfFileUri_convertsToFileProviderContentUri() = runTest {
        val pdfFile = File(scannedDir, "Scan_local.pdf").apply {
            writeBytes("%PDF-1.4\n%content\n".toByteArray())
        }
        val fileUri = Uri.fromFile(pdfFile).toString()

        val resolution = gateway.prepareShare(fileUri, "Scan_local.pdf")

        assertTrue(resolution is PdfShareResolution.Ready)
        val ready = resolution as PdfShareResolution.Ready
        assertEquals("content", ready.shareUri.scheme)
        assertEquals(authority, ready.shareUri.authority)
        assertEquals(
            "content://$authority/${LocalScannedPdfStore.SCANNED_PDFS_DIR}/Scan_local.pdf",
            ready.shareUri.toString()
        )
    }

    @Test
    fun prepareShare_safContentUriReadable_preservesOriginalUriWithoutCopying() = runTest {
        val safUri = Uri.parse("content://com.android.externalstorage.documents/document/primary%3Areport.pdf")
        shadowOf(context.contentResolver).registerInputStream(
            safUri,
            ByteArrayInputStream("%PDF-1.4\n%saf\n".toByteArray())
        )

        val resolution = gateway.prepareShare(safUri.toString(), "report.pdf")

        assertTrue(resolution is PdfShareResolution.Ready)
        val ready = resolution as PdfShareResolution.Ready
        assertEquals(safUri, ready.shareUri)

        val targetSend = IntentCompat.getParcelableExtra(ready.chooserIntent, Intent.EXTRA_INTENT, Intent::class.java)!!
        assertEquals(Intent.ACTION_SEND, targetSend.action)
        assertEquals("application/pdf", targetSend.type)
        assertEquals(safUri, IntentCompat.getParcelableExtra(targetSend, Intent.EXTRA_STREAM, Uri::class.java))
        assertTrue((targetSend.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
    }

    @Test
    fun prepareShare_revokedSafPermission_returnsPermissionRevokedWithRecovery() = runTest {
        val authorityName = "com.example.test.revoked.provider"
        val providerInfo = ProviderInfo().apply { authority = authorityName }
        val controller = Robolectric.buildContentProvider(FakeSafContentProvider::class.java)
            .create(providerInfo)
        controller.get().mode = FakeSafContentProvider.Mode.SECURITY_EXCEPTION

        val safUri = Uri.parse("content://$authorityName/document/secret.pdf")
        val resolution = gateway.prepareShare(safUri.toString(), "secret.pdf")

        assertTrue(resolution is PdfShareResolution.Error)
        val error = resolution as PdfShareResolution.Error
        assertEquals(PdfShareFailureReason.PERMISSION_REVOKED, error.reason)
        assertTrue(error.canReselectDocument)
        assertTrue(error.message.contains("revoked", ignoreCase = true))
    }

    @Test
    fun prepareShare_missingSafDocument_returnsFileNotFoundWithRecovery() = runTest {
        val authorityName = "com.example.test.missing.provider"
        val providerInfo = ProviderInfo().apply { authority = authorityName }
        val controller = Robolectric.buildContentProvider(FakeSafContentProvider::class.java)
            .create(providerInfo)
        controller.get().mode = FakeSafContentProvider.Mode.FILE_NOT_FOUND

        val safUri = Uri.parse("content://$authorityName/document/deleted.pdf")
        val resolution = gateway.prepareShare(safUri.toString(), "deleted.pdf")

        assertTrue(resolution is PdfShareResolution.Error)
        val error = resolution as PdfShareResolution.Error
        assertEquals(PdfShareFailureReason.FILE_NOT_FOUND, error.reason)
        assertTrue(error.canReselectDocument)
    }

    @Test
    fun prepareShare_deletedScannedPdfFile_returnsFileNotFoundWithoutReselect() = runTest {
        val missingContentUri = "content://$authority/${LocalScannedPdfStore.SCANNED_PDFS_DIR}/deleted_scan.pdf"

        val resolution = gateway.prepareShare(missingContentUri, "deleted_scan.pdf")

        assertTrue(resolution is PdfShareResolution.Error)
        val error = resolution as PdfShareResolution.Error
        assertEquals(PdfShareFailureReason.FILE_NOT_FOUND, error.reason)
        assertFalse(error.canReselectDocument)
    }

    @Test
    fun prepareShare_externalFileUri_isRejectedInsteadOfExposingFilesystemPath() = runTest {
        val externalFile = File(tempRoot, "external_unshared.pdf").apply {
            writeBytes("%PDF-1.4\n".toByteArray())
        }
        val resolution = gateway.prepareShare(Uri.fromFile(externalFile).toString(), "external_unshared.pdf")

        assertTrue(resolution is PdfShareResolution.Error)
        val error = resolution as PdfShareResolution.Error
        assertEquals(PdfShareFailureReason.UNSHAREABLE_SCHEME, error.reason)
        assertTrue(error.canReselectDocument)
    }

    @Test
    fun prepareShare_blankUri_returnsInvalidUriError() = runTest {
        val resolution = gateway.prepareShare("   ", "blank.pdf")

        assertTrue(resolution is PdfShareResolution.Error)
        assertEquals(PdfShareFailureReason.INVALID_URI, (resolution as PdfShareResolution.Error).reason)
    }
}
