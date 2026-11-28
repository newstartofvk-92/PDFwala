package com.example.pdfwala.data.reader

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PdfTextSelectionEngineTest {

    private lateinit var context: Context
    private lateinit var engine: PdfBoxTextSelectionEngine

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        engine = PdfBoxTextSelectionEngine()
    }

    @Test
    fun hitTestWord_nonExistentUri_returnsNullSafely() = runBlocking {
        val result = engine.hitTestWord(context, "content://nonexistent/pdf.pdf", 0, 0.5f, 0.5f)
        assertNull(result)
    }

    @Test
    fun selectRange_nonExistentUri_returnsNullSafely() = runBlocking {
        val result = engine.selectRange(context, "content://nonexistent/pdf.pdf", 0, 0, 10)
        assertNull(result)
    }
}
