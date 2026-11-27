package com.example.pdfwala.data.reader

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PdfRenderEngineTest {

    private lateinit var context: Context
    private lateinit var renderEngine: PdfRenderEngine

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        renderEngine = PdfRenderEngine()
    }

    @After
    fun tearDown() = runBlocking {
        renderEngine.destroy()
    }

    @Test
    fun openDocument_invalidUri_returnsErrorResult() = runBlocking {
        val result = renderEngine.openDocument(context, "content://invalid/uri/doc.pdf")
        assertTrue(result is RenderResult.Error)
        assertFalse(renderEngine.isDocumentLoaded)
    }

    @Test
    fun renderPage_unloadedDocument_returnsErrorResult() = runBlocking {
        val result = renderEngine.renderPage("content://invalid/doc.pdf", 0, 100, 100)
        assertTrue(result is RenderResult.Error)
    }

    @Test
    fun closeDocument_isIdempotentAndLeavesEngineReusable() = runBlocking {
        renderEngine.closeDocument()
        renderEngine.closeDocument()
        assertFalse(renderEngine.isDocumentLoaded)
        assertFalse(renderEngine.destroyed)

        val result = renderEngine.openDocument(context, "content://invalid/another.pdf")
        assertTrue(result is RenderResult.Error)
        assertFalse(renderEngine.destroyed)
    }

    @Test
    fun destroy_isIdempotentAndRejectsSubsequentOperations() = runBlocking {
        assertFalse(renderEngine.destroyed)
        renderEngine.destroy()
        assertTrue(renderEngine.destroyed)

        renderEngine.destroy()
        assertTrue(renderEngine.destroyed)

        val openResult = renderEngine.openDocument(context, "content://invalid/doc.pdf")
        assertTrue(openResult is RenderResult.Error)

        val renderResult = renderEngine.renderPage("content://invalid/doc.pdf", 0, 100, 100)
        assertTrue(renderResult is RenderResult.Error)
    }
}
