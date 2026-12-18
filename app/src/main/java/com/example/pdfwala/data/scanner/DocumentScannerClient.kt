package com.example.pdfwala.data.scanner

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.net.Uri
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

data class ExtractedScanPdf(
    val pdfUri: Uri?,
    val pageCount: Int
)

sealed interface ScannerPrepareResult {
    data class Ready(val intentSender: IntentSender) : ScannerPrepareResult
    data object Cancelled : ScannerPrepareResult
    data class Unavailable(val message: String) : ScannerPrepareResult
}

sealed interface ScannerActivityResult {
    data class Success(
        val pdfUri: Uri,
        val pageCount: Int
    ) : ScannerActivityResult

    data object Cancelled : ScannerActivityResult
    data class Error(val message: String) : ScannerActivityResult
}

interface DocumentScannerClient {
    suspend fun prepareScanIntent(activity: Activity): ScannerPrepareResult
    fun parseActivityResult(resultCode: Int, data: Intent?): ScannerActivityResult
    fun mapLaunchError(throwable: Throwable): String
}

class MlKitDocumentScannerClient(
    private val playServicesAvailabilityCheck: (Context) -> Int = { context ->
        GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context)
    },
    private val resultExtractor: (Intent?) -> ExtractedScanPdf? = { intent ->
        val scanningResult = GmsDocumentScanningResult.fromActivityResultIntent(intent)
        val pdf = scanningResult?.pdf
        if (scanningResult == null) {
            null
        } else {
            ExtractedScanPdf(
                pdfUri = pdf?.uri,
                pageCount = pdf?.pageCount ?: 0
            )
        }
    }
) : DocumentScannerClient {

    private val scannerOptions: GmsDocumentScannerOptions by lazy {
        buildDefaultOptions()
    }

    override suspend fun prepareScanIntent(activity: Activity): ScannerPrepareResult {
        val playServicesStatus = runCatching {
            playServicesAvailabilityCheck(activity.applicationContext)
        }.getOrElse {
            return ScannerPrepareResult.Unavailable(
                "Unable to verify Google Play services availability."
            )
        }

        if (playServicesStatus != ConnectionResult.SUCCESS) {
            return ScannerPrepareResult.Unavailable(mapPlayServicesStatus(playServicesStatus))
        }

        val scanner = try {
            GmsDocumentScanning.getClient(scannerOptions)
        } catch (t: Throwable) {
            return ScannerPrepareResult.Unavailable(mapLaunchError(t))
        }

        return suspendCancellableCoroutine { continuation ->
            scanner.getStartScanIntent(activity)
                .addOnSuccessListener { intentSender ->
                    if (continuation.isActive) {
                        continuation.resume(ScannerPrepareResult.Ready(intentSender))
                    }
                }
                .addOnFailureListener { exception ->
                    if (continuation.isActive) {
                        if (isCancellationException(exception)) {
                            continuation.resume(ScannerPrepareResult.Cancelled)
                        } else {
                            continuation.resume(
                                ScannerPrepareResult.Unavailable(mapLaunchError(exception))
                            )
                        }
                    }
                }
                .addOnCanceledListener {
                    if (continuation.isActive) {
                        continuation.resume(ScannerPrepareResult.Cancelled)
                    }
                }
        }
    }

    override fun parseActivityResult(resultCode: Int, data: Intent?): ScannerActivityResult {
        if (resultCode == Activity.RESULT_CANCELED) {
            return ScannerActivityResult.Cancelled
        }
        if (resultCode != Activity.RESULT_OK) {
            return ScannerActivityResult.Error(
                "Document scanning did not complete. Please try again."
            )
        }

        val extracted = try {
            resultExtractor(data)
        } catch (_: Throwable) {
            return ScannerActivityResult.Error(
                "Unable to read the scanned document result."
            )
        } ?: return ScannerActivityResult.Error(
            "No scan result was returned by the document scanner."
        )

        val pdfUri = extracted.pdfUri
        if (pdfUri == null || pdfUri == Uri.EMPTY || pdfUri.toString().isBlank()) {
            return ScannerActivityResult.Error(
                "No PDF document was generated. Please scan at least one page."
            )
        }

        if (extracted.pageCount <= 0) {
            return ScannerActivityResult.Error(
                "No pages were captured. Please scan at least one page."
            )
        }

        return ScannerActivityResult.Success(
            pdfUri = pdfUri,
            pageCount = extracted.pageCount
        )
    }

    override fun mapLaunchError(throwable: Throwable): String {
        return when (throwable) {
            is MlKitException -> mapMlKitErrorCode(throwable.errorCode)
            is ApiException -> mapApiExceptionCode(throwable.statusCode)
            is ActivityNotFoundException ->
                "Document scanner UI is not available on this device."
            is SecurityException ->
                "Scanner permission was denied by the system."
            else ->
                "Unable to start the document scanner. Please try again."
        }
    }

    private fun isCancellationException(throwable: Throwable): Boolean {
        return when (throwable) {
            is MlKitException ->
                throwable.errorCode == MlKitException.CANCELLED ||
                    throwable.errorCode == MlKitException.CODE_SCANNER_CANCELLED
            is ApiException ->
                throwable.statusCode == CommonStatusCodes.CANCELED
            else -> false
        }
    }

    private fun mapPlayServicesStatus(status: Int): String = when (status) {
        ConnectionResult.SERVICE_UPDATING ->
            "Google Play services is currently updating. Please try again in a moment."
        ConnectionResult.SERVICE_VERSION_UPDATE_REQUIRED ->
            "Please update Google Play services to use the document scanner."
        ConnectionResult.SERVICE_MISSING,
        ConnectionResult.SERVICE_DISABLED,
        ConnectionResult.SERVICE_INVALID ->
            "Google Play services is required to use the document scanner."
        else ->
            "Google Play services is currently unavailable. Please try again later."
    }

    private fun mapMlKitErrorCode(errorCode: Int): String = when (errorCode) {
        MlKitException.UNSUPPORTED ->
            "Document scanner is not supported on this device."
        MlKitException.NOT_ENOUGH_SPACE ->
            "Not enough storage space to start the document scanner."
        MlKitException.NETWORK_ISSUE ->
            "An internet connection is needed for first-time scanner setup."
        MlKitException.DEADLINE_EXCEEDED ->
            "Scanner initialization timed out. Please try again."
        MlKitException.UNAVAILABLE,
        MlKitException.CODE_SCANNER_UNAVAILABLE,
        MlKitException.CODE_SCANNER_PIPELINE_INITIALIZATION_ERROR ->
            "Document scanner is currently unavailable. Please try again."
        MlKitException.CODE_SCANNER_GOOGLE_PLAY_SERVICES_VERSION_TOO_OLD ->
            "Please update Google Play services to use the document scanner."
        MlKitException.CODE_SCANNER_CAMERA_PERMISSION_NOT_GRANTED,
        MlKitException.PERMISSION_DENIED ->
            "Camera access was denied for the scanner service."
        MlKitException.CODE_SCANNER_TASK_IN_PROGRESS ->
            "A scan is already in progress."
        MlKitException.MODEL_HASH_MISMATCH,
        MlKitException.MODEL_INCOMPATIBLE_WITH_TFLITE ->
            "Scanner resources need to re-download. Please try again when online."
        else ->
            "Unable to start the document scanner. Please try again."
    }

    private fun mapApiExceptionCode(statusCode: Int): String = when (statusCode) {
        CommonStatusCodes.NETWORK_ERROR ->
            "An internet connection is needed for first-time scanner setup."
        CommonStatusCodes.TIMEOUT ->
            "Scanner initialization timed out. Please try again."
        CommonStatusCodes.API_NOT_CONNECTED,
        CommonStatusCodes.DEVELOPER_ERROR ->
            "Google Play services scanner module is unavailable on this device."
        CommonStatusCodes.RESOLUTION_REQUIRED ->
            "Google Play services needs attention before starting the document scanner."
        else ->
            "Unable to start the document scanner. Please try again."
    }

    companion object {
        fun buildDefaultOptions(): GmsDocumentScannerOptions =
            GmsDocumentScannerOptions.Builder()
                .setGalleryImportAllowed(false)
                .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_PDF)
                .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
                .build()
    }
}
