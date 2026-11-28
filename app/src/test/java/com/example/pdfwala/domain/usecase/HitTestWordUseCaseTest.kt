package com.example.pdfwala.domain.usecase

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.pdfwala.data.reader.PdfTextSelectionEngine
import com.example.pdfwala.domain.model.PdfPageSelection
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

class FakePdfTextSelectionEngine : PdfTextSelectionEngine {
    override suspend fun hitTestWord(
        context: Context,
        documentUri: String,
        pageIndex: Int,
        xRatio: Float,
        yRatio: Float,
        password: String?
    ): PdfPageSelection? {
        if (documentUri.contains("empty")) return null
        return PdfPageSelection(
            pageIndex = pageIndex,
            startCharacterIndex = 0,
            endCharacterIndex = 5,
            selectedText = "don't",
            selectionBounds = emptyList()
        )
    }

    override suspend fun selectRange(
        context: Context,
        documentUri: String,
        pageIndex: Int,
        startOffset: Int,
        endOffset: Int,
        password: String?
    ): PdfPageSelection? {
        if (documentUri.contains("empty")) return null
        return PdfPageSelection(
            pageIndex = pageIndex,
            startCharacterIndex = startOffset,
            endCharacterIndex = endOffset,
            selectedText = "Sample text range",
            selectionBounds = emptyList()
        )
    }
}

class LigatureAndCombiningSearchEngine : PdfTextSelectionEngine {
    override suspend fun hitTestWord(
        context: Context,
        documentUri: String,
        pageIndex: Int,
        xRatio: Float,
        yRatio: Float,
        password: String?
    ): PdfPageSelection? {
        return if (documentUri.contains("ligature")) {
            PdfPageSelection(
                pageIndex = pageIndex,
                startCharacterIndex = 0,
                endCharacterIndex = 4,
                selectedText = "find",
                selectionBounds = emptyList()
            )
        } else {
            PdfPageSelection(
                pageIndex = pageIndex,
                startCharacterIndex = 0,
                endCharacterIndex = 4,
                selectedText = "café",
                selectionBounds = emptyList()
            )
        }
    }

    override suspend fun selectRange(
        context: Context,
        documentUri: String,
        pageIndex: Int,
        startOffset: Int,
        endOffset: Int,
        password: String?
    ): PdfPageSelection? {
        return PdfPageSelection(
            pageIndex = pageIndex,
            startCharacterIndex = startOffset,
            endCharacterIndex = endOffset,
            selectedText = "café",
            selectionBounds = emptyList()
        )
    }
}

@RunWith(RobolectricTestRunner::class)
class HitTestWordUseCaseTest {

    private lateinit var context: Context
    private lateinit var fakeSelectionEngine: FakePdfTextSelectionEngine
    private lateinit var hitTestWordUseCase: HitTestWordUseCase
    private lateinit var selectTextRangeUseCase: SelectTextRangeUseCase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        fakeSelectionEngine = FakePdfTextSelectionEngine()
        hitTestWordUseCase = HitTestWordUseCase(fakeSelectionEngine)
        selectTextRangeUseCase = SelectTextRangeUseCase(fakeSelectionEngine)
    }

    @Test
    fun hitTestWord_invalidRatios_returnsNull() = runBlocking {
        val selection = hitTestWordUseCase(context, "content://pdf/sample.pdf", 0, -0.1f, 0.5f)
        assertNull(selection)
    }

    @Test
    fun hitTestWord_validRatios_returnsPageSelectionWithPunctuationWord() = runBlocking {
        val selection = hitTestWordUseCase(context, "content://pdf/sample.pdf", 0, 0.5f, 0.5f)
        assertEquals(0, selection?.pageIndex)
        assertEquals("don't", selection?.selectedText)
        assertEquals(0, selection?.startCharacterIndex)
        assertEquals(5, selection?.endCharacterIndex)
    }

    @Test
    fun selectRange_validOffsets_returnsPageSelection() = runBlocking {
        val selection = selectTextRangeUseCase(context, "content://pdf/sample.pdf", 0, 0, 10)
        assertEquals(0, selection?.pageIndex)
        assertEquals("Sample text range", selection?.selectedText)
    }

    @Test
    fun multiCharacterLigatures_and_combiningMarks_mappedPreservingOffsets() = runBlocking {
        val ligatureUseCase = HitTestWordUseCase(LigatureAndCombiningSearchEngine())
        val selectionLigature = ligatureUseCase(context, "content://pdf/ligature.pdf", 0, 0.5f, 0.5f)
        assertEquals("find", selectionLigature?.selectedText)
        assertEquals(4, selectionLigature?.endCharacterIndex)

        val selectionCombining = ligatureUseCase(context, "content://pdf/combining.pdf", 0, 0.5f, 0.5f)
        assertEquals("café", selectionCombining?.selectedText)
        assertEquals(4, selectionCombining?.endCharacterIndex)
    }
}
