package com.example.pdfwala.domain.usecase

import android.content.Intent
import android.net.Uri
import com.example.pdfwala.data.sharing.PdfShareFailureReason
import com.example.pdfwala.data.sharing.PdfShareGateway
import com.example.pdfwala.data.sharing.PdfShareResolution
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

private class FakeShareGateway : PdfShareGateway {
    var calls = 0
    var gate: CompletableDeferred<Unit>? = null
    var nextResolution: ((String, String) -> PdfShareResolution)? = null

    override suspend fun prepareShare(documentUri: String, filename: String): PdfShareResolution {
        calls++
        gate?.await()
        return nextResolution?.invoke(documentUri, filename) ?: PdfShareResolution.Ready(
            shareUri = Uri.parse(documentUri),
            filename = filename,
            chooserIntent = Intent(Intent.ACTION_CHOOSER)
        )
    }
}

@RunWith(RobolectricTestRunner::class)
class SharePdfUseCaseTest {

    @Test
    fun rapidTapsWithinGuardWindow_suppressesDuplicateLaunch() = runTest {
        var nowMs = 5_000L
        val gateway = FakeShareGateway()
        val useCase = SharePdfUseCase(
            shareGateway = gateway,
            clockMs = { nowMs },
            duplicateGuardWindowMs = 1_000L
        )

        val first = useCase("content://pdf/doc.pdf", "doc.pdf")
        assertTrue(first is SharePdfResult.Ready)
        assertEquals(1, gateway.calls)

        nowMs += 400L
        val second = useCase("content://pdf/doc.pdf", "doc.pdf")
        assertEquals(SharePdfResult.DuplicateSuppressed, second)
        assertEquals(1, gateway.calls)

        nowMs += 700L
        val third = useCase("content://pdf/doc.pdf", "doc.pdf")
        assertTrue(third is SharePdfResult.Ready)
        assertEquals(2, gateway.calls)
    }

    @Test
    fun concurrentInFlightCalls_suppressesSecondCaller() = runTest {
        val gateway = FakeShareGateway().apply {
            gate = CompletableDeferred()
        }
        val useCase = SharePdfUseCase(
            shareGateway = gateway,
            clockMs = { 10_000L },
            duplicateGuardWindowMs = 1_000L
        )

        val firstDeferred = async { useCase("content://pdf/doc.pdf", "doc.pdf") }
        testScheduler.runCurrent()

        val secondResult = useCase("content://pdf/doc.pdf", "doc.pdf")
        assertEquals(SharePdfResult.DuplicateSuppressed, secondResult)

        gateway.gate!!.complete(Unit)
        assertTrue(firstDeferred.await() is SharePdfResult.Ready)
        assertEquals(1, gateway.calls)
    }

    @Test
    fun resetLaunchGuard_allowsImmediateRetryAfterLaunchFailure() = runTest {
        val gateway = FakeShareGateway()
        val useCase = SharePdfUseCase(
            shareGateway = gateway,
            clockMs = { 10_000L },
            duplicateGuardWindowMs = 1_000L
        )

        assertTrue(useCase("content://pdf/doc.pdf", "doc.pdf") is SharePdfResult.Ready)
        assertEquals(SharePdfResult.DuplicateSuppressed, useCase("content://pdf/doc.pdf", "doc.pdf"))

        useCase.resetLaunchGuard()
        assertTrue(useCase("content://pdf/doc.pdf", "doc.pdf") is SharePdfResult.Ready)
        assertEquals(2, gateway.calls)
    }

    @Test
    fun gatewayError_doesNotLockDuplicateGuardAndPropagatesErrorDetails() = runTest {
        val gateway = FakeShareGateway().apply {
            nextResolution = { _, _ ->
                PdfShareResolution.Error(
                    message = "Permission revoked",
                    reason = PdfShareFailureReason.PERMISSION_REVOKED,
                    canReselectDocument = true
                )
            }
        }
        val useCase = SharePdfUseCase(
            shareGateway = gateway,
            clockMs = { 10_000L },
            duplicateGuardWindowMs = 1_000L
        )

        val first = useCase("content://pdf/doc.pdf", "doc.pdf")
        assertTrue(first is SharePdfResult.Error)
        first as SharePdfResult.Error
        assertEquals(PdfShareFailureReason.PERMISSION_REVOKED, first.reason)
        assertTrue(first.canReselectDocument)

        val second = useCase("content://pdf/doc.pdf", "doc.pdf")
        assertTrue(second is SharePdfResult.Error)
        assertEquals(2, gateway.calls)
    }
}
