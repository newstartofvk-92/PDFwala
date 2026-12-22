package com.example.pdfwala.domain.usecase

import android.content.Intent
import android.net.Uri
import com.example.pdfwala.data.sharing.PdfShareFailureReason
import com.example.pdfwala.data.sharing.PdfShareGateway
import com.example.pdfwala.data.sharing.PdfShareResolution
import java.util.concurrent.atomic.AtomicBoolean

sealed interface SharePdfResult {
    data class Ready(
        val shareUri: Uri,
        val filename: String,
        val chooserIntent: Intent
    ) : SharePdfResult

    data object DuplicateSuppressed : SharePdfResult

    data class Error(
        val message: String,
        val reason: PdfShareFailureReason,
        val canReselectDocument: Boolean = false
    ) : SharePdfResult
}

open class SharePdfUseCase(
    private val shareGateway: PdfShareGateway,
    private val clockMs: () -> Long = { System.nanoTime() / 1_000_000L },
    private val duplicateGuardWindowMs: Long = DEFAULT_DUPLICATE_GUARD_WINDOW_MS
) {
    private val isPreparing = AtomicBoolean(false)

    @Volatile
    private var lastLaunchTimestampMs: Long = NO_PREVIOUS_LAUNCH

    open suspend operator fun invoke(
        documentUri: String,
        filename: String
    ): SharePdfResult {
        if (!isPreparing.compareAndSet(false, true)) {
            return SharePdfResult.DuplicateSuppressed
        }

        return try {
            val nowMs = clockMs()
            val lastLaunch = lastLaunchTimestampMs
            if (lastLaunch != NO_PREVIOUS_LAUNCH && (nowMs - lastLaunch) in 0L until duplicateGuardWindowMs) {
                return SharePdfResult.DuplicateSuppressed
            }

            when (val resolution = shareGateway.prepareShare(documentUri, filename)) {
                is PdfShareResolution.Ready -> {
                    lastLaunchTimestampMs = clockMs()
                    SharePdfResult.Ready(
                        shareUri = resolution.shareUri,
                        filename = resolution.filename,
                        chooserIntent = resolution.chooserIntent
                    )
                }
                is PdfShareResolution.Error -> {
                    SharePdfResult.Error(
                        message = resolution.message,
                        reason = resolution.reason,
                        canReselectDocument = resolution.canReselectDocument
                    )
                }
            }
        } finally {
            isPreparing.set(false)
        }
    }

    open fun resetLaunchGuard() {
        lastLaunchTimestampMs = NO_PREVIOUS_LAUNCH
    }

    companion object {
        const val DEFAULT_DUPLICATE_GUARD_WINDOW_MS = 1000L
        private const val NO_PREVIOUS_LAUNCH = Long.MIN_VALUE
    }
}
