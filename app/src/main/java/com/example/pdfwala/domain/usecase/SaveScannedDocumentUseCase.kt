package com.example.pdfwala.domain.usecase

import android.net.Uri
import com.example.pdfwala.data.storage.InsufficientStorageException
import com.example.pdfwala.data.storage.InvalidScannedPdfException
import com.example.pdfwala.data.storage.ScannedPdfStore
import com.example.pdfwala.data.storage.SourcePdfUnreadableException
import com.example.pdfwala.data.storage.StagedPdfFile
import com.example.pdfwala.data.storage.StagedPdfMissingException
import com.example.pdfwala.domain.model.PdfDocument
import com.example.pdfwala.domain.repository.PdfRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.firstOrNull
import java.io.IOException

sealed interface SaveScannedPdfResult {
    data class Success(
        val document: PdfDocument,
        val mimeType: String
    ) : SaveScannedPdfResult

    data class Failure(
        val message: String,
        val isRecoverable: Boolean,
        val stagedFile: StagedPdfFile? = null,
        val requiresRescan: Boolean = false
    ) : SaveScannedPdfResult
}

open class SaveScannedDocumentUseCase(
    private val scannedPdfStore: ScannedPdfStore,
    private val pdfRepository: PdfRepository
) {
    open suspend operator fun invoke(
        sourcePdfUri: Uri,
        desiredFilename: String? = null,
        reportedPageCount: Int? = null,
        existingStagedFile: StagedPdfFile? = null
    ): SaveScannedPdfResult {
        val stagedFile: StagedPdfFile = if (
            existingStagedFile != null &&
            scannedPdfStore.existsStagedFile(existingStagedFile.stagedFilePath)
        ) {
            existingStagedFile
        } else {
            if (existingStagedFile != null) {
                return SaveScannedPdfResult.Failure(
                    message = "The temporary scan file is no longer available. Please scan the document again.",
                    isRecoverable = false,
                    stagedFile = null,
                    requiresRescan = true
                )
            }
            if (sourcePdfUri == Uri.EMPTY || sourcePdfUri.toString().isBlank()) {
                return SaveScannedPdfResult.Failure(
                    message = "No scanned PDF file was returned by the scanner.",
                    isRecoverable = false,
                    requiresRescan = true
                )
            }
            if (reportedPageCount != null && reportedPageCount <= 0) {
                return SaveScannedPdfResult.Failure(
                    message = "No pages were captured in the scanned document.",
                    isRecoverable = false,
                    requiresRescan = true
                )
            }

            val staged = try {
                scannedPdfStore.stageScannedPdf(
                    sourceUri = sourcePdfUri,
                    reportedPageCount = reportedPageCount
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: InsufficientStorageException) {
                return SaveScannedPdfResult.Failure(
                    message = e.message ?: "Not enough storage space to save the scanned PDF.",
                    isRecoverable = true,
                    stagedFile = null,
                    requiresRescan = false
                )
            } catch (e: InvalidScannedPdfException) {
                return SaveScannedPdfResult.Failure(
                    message = (e.message ?: "The scanned file is invalid or corrupted.") + " Please scan the document again.",
                    isRecoverable = false,
                    stagedFile = null,
                    requiresRescan = true
                )
            } catch (_: SourcePdfUnreadableException) {
                return SaveScannedPdfResult.Failure(
                    message = "The temporary scan result is no longer accessible. Please scan the document again.",
                    isRecoverable = false,
                    stagedFile = null,
                    requiresRescan = true
                )
            } catch (_: IOException) {
                return SaveScannedPdfResult.Failure(
                    message = "Failed to copy the scanned PDF to local storage. Please try again.",
                    isRecoverable = true,
                    stagedFile = null,
                    requiresRescan = false
                )
            } catch (_: Exception) {
                return SaveScannedPdfResult.Failure(
                    message = "An unexpected error occurred while reading the scanned PDF.",
                    isRecoverable = false,
                    stagedFile = null,
                    requiresRescan = true
                )
            }

            // Durable staging copy is now safely on disk; release ML Kit temporary URI immediately.
            scannedPdfStore.cleanupTemporaryUri(sourcePdfUri)
            staged
        }

        val existingFilenames = runCatching {
            pdfRepository.getAllDocuments().firstOrNull()
                ?.mapTo(hashSetOf()) { it.filename }
                ?: emptySet()
        }.getOrDefault(emptySet())

        val storedFile = try {
            scannedPdfStore.promoteStagedToDurable(
                stagedFile = stagedFile,
                desiredFilename = desiredFilename,
                existingFilenameCheck = { candidate -> candidate in existingFilenames }
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: InsufficientStorageException) {
            return SaveScannedPdfResult.Failure(
                message = e.message ?: "Not enough storage space to finalize the scanned PDF.",
                isRecoverable = true,
                stagedFile = stagedFile,
                requiresRescan = false
            )
        } catch (_: StagedPdfMissingException) {
            return SaveScannedPdfResult.Failure(
                message = "The staged scan file is no longer available. Please scan the document again.",
                isRecoverable = false,
                stagedFile = null,
                requiresRescan = true
            )
        } catch (_: IOException) {
            return SaveScannedPdfResult.Failure(
                message = "Failed to save the scanned PDF to device storage. Please try again.",
                isRecoverable = true,
                stagedFile = stagedFile,
                requiresRescan = false
            )
        } catch (_: Exception) {
            return SaveScannedPdfResult.Failure(
                message = "An unexpected error occurred while saving the scanned PDF.",
                isRecoverable = true,
                stagedFile = stagedFile,
                requiresRescan = false
            )
        }

        val now = System.currentTimeMillis()
        val documentToRegister = PdfDocument(
            uri = storedFile.contentUri,
            filename = storedFile.filename,
            size = storedFile.sizeBytes,
            lastModified = storedFile.lastModifiedMillis,
            dateAdded = now,
            lastOpenedTimestamp = 0L,
            lastReadingPage = 1,
            pageCount = storedFile.pageCount,
            isIndividuallyImported = true
        )

        return try {
            val registered = pdfRepository.registerDocument(documentToRegister)
            scannedPdfStore.deleteStagedFile(stagedFile.stagedFilePath)
            SaveScannedPdfResult.Success(
                document = registered,
                mimeType = storedFile.mimeType
            )
        } catch (e: CancellationException) {
            scannedPdfStore.rollbackDurableToStaging(
                contentUri = storedFile.contentUri,
                stagedFilePath = stagedFile.stagedFilePath
            )
            throw e
        } catch (_: Exception) {
            val stagedRestored = scannedPdfStore.rollbackDurableToStaging(
                contentUri = storedFile.contentUri,
                stagedFilePath = stagedFile.stagedFilePath
            )
            SaveScannedPdfResult.Failure(
                message = if (stagedRestored) {
                    "Could not add the scanned PDF to your library. Please try again."
                } else {
                    "Could not add the scanned PDF to your library. Please scan the document again."
                },
                isRecoverable = stagedRestored,
                stagedFile = if (stagedRestored) stagedFile else null,
                requiresRescan = !stagedRestored
            )
        }
    }

    open suspend fun discardStagedScan(stagedFilePath: String?) {
        if (!stagedFilePath.isNullOrBlank()) {
            scannedPdfStore.deleteStagedFile(stagedFilePath)
        }
    }

    open suspend fun hasStagedScan(stagedFilePath: String?): Boolean {
        return !stagedFilePath.isNullOrBlank() && scannedPdfStore.existsStagedFile(stagedFilePath)
    }

    open suspend fun pruneAbandonedStagingFiles(keepStagedFilePath: String? = null) {
        scannedPdfStore.pruneAbandonedStagingFiles(keepStagedFilePath = keepStagedFilePath)
    }
}
