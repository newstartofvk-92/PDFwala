package com.example.pdfwala.data.sharing

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import com.example.pdfwala.data.storage.LocalScannedPdfStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException

enum class PdfShareFailureReason {
    INVALID_URI,
    PERMISSION_REVOKED,
    FILE_NOT_FOUND,
    UNSHAREABLE_SCHEME,
    NO_SHARE_TARGET,
    UNAVAILABLE
}

sealed interface PdfShareResolution {
    data class Ready(
        val shareUri: Uri,
        val filename: String,
        val chooserIntent: Intent
    ) : PdfShareResolution

    data class Error(
        val message: String,
        val reason: PdfShareFailureReason,
        val canReselectDocument: Boolean = false
    ) : PdfShareResolution
}

interface PdfShareGateway {
    suspend fun prepareShare(
        documentUri: String,
        filename: String
    ): PdfShareResolution
}

class AndroidPdfShareGateway(
    private val context: Context,
    private val fileProviderAuthority: String = "${context.applicationContext.packageName}.fileprovider",
    private val scannedPdfDirProvider: () -> File = {
        File(context.applicationContext.filesDir, LocalScannedPdfStore.SCANNED_PDFS_DIR)
    },
    private val fileProviderUriFactory: (File) -> Uri = { file ->
        FileProvider.getUriForFile(
            context.applicationContext,
            fileProviderAuthority,
            file
        )
    },
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : PdfShareGateway {

    override suspend fun prepareShare(
        documentUri: String,
        filename: String
    ): PdfShareResolution = withContext(ioDispatcher) {
        if (documentUri.isBlank()) {
            return@withContext PdfShareResolution.Error(
                message = "No PDF document is available to share.",
                reason = PdfShareFailureReason.INVALID_URI
            )
        }

        val parsedUri = runCatching { documentUri.toUri() }.getOrNull()
        if (parsedUri == null || parsedUri == Uri.EMPTY) {
            return@withContext PdfShareResolution.Error(
                message = "This PDF reference is invalid and cannot be shared.",
                reason = PdfShareFailureReason.INVALID_URI
            )
        }

        val displayName = resolveDisplayName(filename, parsedUri)
        when (parsedUri.scheme?.lowercase()) {
            "file" -> prepareFileSchemeShare(parsedUri, displayName)
            "content" -> prepareContentSchemeShare(parsedUri, displayName)
            else -> PdfShareResolution.Error(
                message = "This PDF reference cannot be shared.",
                reason = PdfShareFailureReason.INVALID_URI
            )
        }
    }

    private fun prepareFileSchemeShare(
        parsedUri: Uri,
        displayName: String
    ): PdfShareResolution {
        val rawPath = parsedUri.path
        if (rawPath.isNullOrBlank()) {
            return PdfShareResolution.Error(
                message = "This PDF path is invalid and cannot be shared.",
                reason = PdfShareFailureReason.INVALID_URI
            )
        }

        val scannedFile = resolveFileInScannedDirectory(File(rawPath))
        if (scannedFile != null) {
            if (!scannedFile.isFile || scannedFile.length() <= 0L) {
                return PdfShareResolution.Error(
                    message = "\"$displayName\" is no longer available on this device.",
                    reason = PdfShareFailureReason.FILE_NOT_FOUND,
                    canReselectDocument = false
                )
            }
            val contentUri = runCatching { fileProviderUriFactory(scannedFile) }.getOrNull()
                ?: return PdfShareResolution.Error(
                    message = "Unable to prepare \"$displayName\" for sharing.",
                    reason = PdfShareFailureReason.UNAVAILABLE
                )
            return PdfShareResolution.Ready(
                shareUri = contentUri,
                filename = displayName,
                chooserIntent = buildShareChooserIntent(contentUri, displayName)
            )
        }

        // Do not expose raw file:// URIs or copy large external files unnecessarily.
        return PdfShareResolution.Error(
            message = "This local file cannot be shared directly. Select it using 'Select PDF' to share safely.",
            reason = PdfShareFailureReason.UNSHAREABLE_SCHEME,
            canReselectDocument = true
        )
    }

    private fun prepareContentSchemeShare(
        parsedUri: Uri,
        displayName: String
    ): PdfShareResolution {
        if (parsedUri.authority == fileProviderAuthority) {
            val resolvedScannedFile = resolveAppPrivateScannedFile(parsedUri)
            if (resolvedScannedFile != null) {
                if (!resolvedScannedFile.isFile || resolvedScannedFile.length() <= 0L) {
                    return PdfShareResolution.Error(
                        message = "\"$displayName\" is no longer available on this device.",
                        reason = PdfShareFailureReason.FILE_NOT_FOUND,
                        canReselectDocument = false
                    )
                }
                val contentUri = runCatching { fileProviderUriFactory(resolvedScannedFile) }.getOrNull()
                    ?: return PdfShareResolution.Error(
                        message = "Unable to prepare \"$displayName\" for sharing.",
                        reason = PdfShareFailureReason.UNAVAILABLE
                    )
                return PdfShareResolution.Ready(
                    shareUri = contentUri,
                    filename = displayName,
                    chooserIntent = buildShareChooserIntent(contentUri, displayName)
                )
            }

            val accessError = verifyContentUriReadable(parsedUri, displayName, isAppPrivate = true)
            if (accessError != null) return accessError

            return PdfShareResolution.Ready(
                shareUri = parsedUri,
                filename = displayName,
                chooserIntent = buildShareChooserIntent(parsedUri, displayName)
            )
        }

        val accessError = verifyContentUriReadable(parsedUri, displayName, isAppPrivate = false)
        if (accessError != null) return accessError

        return PdfShareResolution.Ready(
            shareUri = parsedUri,
            filename = displayName,
            chooserIntent = buildShareChooserIntent(parsedUri, displayName)
        )
    }

    private fun verifyContentUriReadable(
        uri: Uri,
        displayName: String,
        isAppPrivate: Boolean
    ): PdfShareResolution.Error? {
        val resolver = context.applicationContext.contentResolver
        return try {
            val afd = try {
                resolver.openAssetFileDescriptor(uri, "r")
            } catch (_: FileNotFoundException) {
                null
            }
            if (afd != null) {
                afd.close()
                null
            } else {
                val stream = resolver.openInputStream(uri)
                if (stream != null) {
                    stream.close()
                    null
                } else {
                    PdfShareResolution.Error(
                        message = "\"$displayName\" is no longer available at its saved location.",
                        reason = PdfShareFailureReason.FILE_NOT_FOUND,
                        canReselectDocument = !isAppPrivate
                    )
                }
            }
        } catch (_: SecurityException) {
            PdfShareResolution.Error(
                message = "Permission to access \"$displayName\" was revoked or is no longer available. Re-select it using 'Select PDF' or rescan its folder.",
                reason = PdfShareFailureReason.PERMISSION_REVOKED,
                canReselectDocument = !isAppPrivate
            )
        } catch (_: FileNotFoundException) {
            PdfShareResolution.Error(
                message = "\"$displayName\" could not be found. It may have been moved or deleted.",
                reason = PdfShareFailureReason.FILE_NOT_FOUND,
                canReselectDocument = !isAppPrivate
            )
        } catch (_: IllegalArgumentException) {
            PdfShareResolution.Error(
                message = "\"$displayName\" is no longer accessible.",
                reason = PdfShareFailureReason.UNAVAILABLE,
                canReselectDocument = !isAppPrivate
            )
        } catch (_: IllegalStateException) {
            PdfShareResolution.Error(
                message = "\"$displayName\" is currently unavailable.",
                reason = PdfShareFailureReason.UNAVAILABLE,
                canReselectDocument = !isAppPrivate
            )
        } catch (_: IOException) {
            PdfShareResolution.Error(
                message = "Unable to read \"$displayName\" for sharing. Please try again.",
                reason = PdfShareFailureReason.UNAVAILABLE,
                canReselectDocument = !isAppPrivate
            )
        } catch (_: Exception) {
            PdfShareResolution.Error(
                message = "Unable to share \"$displayName\" right now.",
                reason = PdfShareFailureReason.UNAVAILABLE,
                canReselectDocument = !isAppPrivate
            )
        }
    }

    private fun resolveAppPrivateScannedFile(uri: Uri): File? {
        val segments = uri.pathSegments
        if (segments.size < 2 || segments[0] != LocalScannedPdfStore.SCANNED_PDFS_DIR) {
            return null
        }
        val relativePath = segments.drop(1).joinToString(File.separator)
        if (relativePath.isBlank()) return null
        return resolveFileInScannedDirectory(File(scannedPdfDirProvider(), relativePath))
    }

    private fun resolveFileInScannedDirectory(candidate: File): File? {
        return runCatching {
            val scannedRoot = scannedPdfDirProvider().canonicalFile
            val canonicalCandidate = candidate.canonicalFile
            if (canonicalCandidate.parentFile == scannedRoot) {
                canonicalCandidate
            } else {
                null
            }
        }.getOrNull()
    }

    private fun resolveDisplayName(filename: String, uri: Uri): String {
        val trimmed = filename.trim()
        if (trimmed.isNotEmpty()) return trimmed
        val lastSegment = uri.lastPathSegment?.trim().orEmpty()
        return if (lastSegment.isNotEmpty()) lastSegment else DEFAULT_SHARE_FILENAME
    }

    companion object {
        const val PDF_MIME_TYPE = "application/pdf"
        const val DEFAULT_SHARE_FILENAME = "document.pdf"
        const val CHOOSER_TITLE = "Share PDF"

        fun buildShareChooserIntent(
            shareUri: Uri,
            filename: String
        ): Intent {
            val subject = filename.trim().ifEmpty { DEFAULT_SHARE_FILENAME }
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = PDF_MIME_TYPE
                putExtra(Intent.EXTRA_STREAM, shareUri)
                putExtra(Intent.EXTRA_SUBJECT, subject)
                clipData = ClipData(
                    subject,
                    arrayOf(PDF_MIME_TYPE),
                    ClipData.Item(shareUri)
                )
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            return Intent.createChooser(sendIntent, CHOOSER_TITLE).apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
    }
}
