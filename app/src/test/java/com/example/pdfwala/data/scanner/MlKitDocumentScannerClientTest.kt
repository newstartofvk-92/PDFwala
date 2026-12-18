package com.example.pdfwala.data.scanner

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Status
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MlKitDocumentScannerClientTest {

    @Test
    fun buildDefaultOptions_usesFullModePdfOnlyAndNoGalleryImport() {
        val expected = GmsDocumentScannerOptions.Builder()
            .setGalleryImportAllowed(false)
            .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_PDF)
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
            .build()

        assertEquals(expected, MlKitDocumentScannerClient.buildDefaultOptions())
    }

    @Test
    fun parseActivityResult_cancelled_returnsCancelled() {
        val client = MlKitDocumentScannerClient()
        val result = client.parseActivityResult(Activity.RESULT_CANCELED, null)
        assertEquals(ScannerActivityResult.Cancelled, result)
    }

    @Test
    fun parseActivityResult_nonOkResultCode_returnsError() {
        val client = MlKitDocumentScannerClient()
        val result = client.parseActivityResult(Activity.RESULT_FIRST_USER, null)
        assertTrue(result is ScannerActivityResult.Error)
    }

    @Test
    fun parseActivityResult_missingScanResult_returnsError() {
        val client = MlKitDocumentScannerClient(resultExtractor = { null })
        val result = client.parseActivityResult(Activity.RESULT_OK, Intent())
        assertTrue(result is ScannerActivityResult.Error)
    }

    @Test
    fun parseActivityResult_zeroPagesOrEmptyUri_returnsError() {
        val zeroPagesClient = MlKitDocumentScannerClient(
            resultExtractor = { ExtractedScanPdf(Uri.parse("content://scan/1.pdf"), 0) }
        )
        assertTrue(zeroPagesClient.parseActivityResult(Activity.RESULT_OK, Intent()) is ScannerActivityResult.Error)

        val emptyUriClient = MlKitDocumentScannerClient(
            resultExtractor = { ExtractedScanPdf(Uri.EMPTY, 2) }
        )
        assertTrue(emptyUriClient.parseActivityResult(Activity.RESULT_OK, Intent()) is ScannerActivityResult.Error)
    }

    @Test
    fun parseActivityResult_validPdf_returnsSuccess() {
        val expectedUri = Uri.parse("content://com.google.android.gms.mlkit/scan_99.pdf")
        val client = MlKitDocumentScannerClient(
            resultExtractor = { ExtractedScanPdf(expectedUri, 5) }
        )

        val result = client.parseActivityResult(Activity.RESULT_OK, Intent())
        assertEquals(ScannerActivityResult.Success(expectedUri, 5), result)
    }

    @Test
    fun prepareScanIntent_whenPlayServicesMissingOrOutdated_returnsUnavailable() = runBlocking {
        val activity = Robolectric.buildActivity(Activity::class.java).create().get()

        val missingClient = MlKitDocumentScannerClient(
            playServicesAvailabilityCheck = { ConnectionResult.SERVICE_MISSING }
        )
        val missingResult = missingClient.prepareScanIntent(activity)
        assertTrue(missingResult is ScannerPrepareResult.Unavailable)
        assertTrue((missingResult as ScannerPrepareResult.Unavailable).message.contains("Google Play services"))

        val updateClient = MlKitDocumentScannerClient(
            playServicesAvailabilityCheck = { ConnectionResult.SERVICE_VERSION_UPDATE_REQUIRED }
        )
        val updateResult = updateClient.prepareScanIntent(activity)
        assertTrue(updateResult is ScannerPrepareResult.Unavailable)
        assertTrue((updateResult as ScannerPrepareResult.Unavailable).message.contains("update"))
    }

    @Test
    fun mapLaunchError_mapsKnownErrorsWithoutExposingRawExceptionDetails() {
        val client = MlKitDocumentScannerClient()

        val unsupportedMsg = client.mapLaunchError(MlKitException("internal stack detail", MlKitException.UNSUPPORTED))
        assertTrue(unsupportedMsg.contains("not supported", ignoreCase = true))
        assertFalse(unsupportedMsg.contains("internal stack detail"))

        val networkMsg = client.mapLaunchError(MlKitException("secret", MlKitException.NETWORK_ISSUE))
        assertTrue(networkMsg.contains("internet connection", ignoreCase = true))

        val storageMsg = client.mapLaunchError(MlKitException("secret", MlKitException.NOT_ENOUGH_SPACE))
        assertTrue(storageMsg.contains("storage", ignoreCase = true))

        val apiMsg = client.mapLaunchError(ApiException(Status(CommonStatusCodes.API_NOT_CONNECTED)))
        assertTrue(apiMsg.contains("unavailable", ignoreCase = true))

        val activityMissingMsg = client.mapLaunchError(ActivityNotFoundException("raw class"))
        assertFalse(activityMissingMsg.contains("raw class"))
    }
}
