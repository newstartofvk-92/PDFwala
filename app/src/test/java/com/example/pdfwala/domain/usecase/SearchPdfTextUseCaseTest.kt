package com.example.pdfwala.domain.usecase

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.pdfwala.data.reader.PdfSearchEngine
import com.example.pdfwala.domain.model.PdfSearchMatch
import com.example.pdfwala.domain.model.PdfSearchResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

class FakePdfSearchEngine : PdfSearchEngine {
    override suspend fun searchDocument(
        context: Context,
        documentUri: String,
        query: String,
        password: String?
    ): PdfSearchResult {
        if (query.equals("nonexistent", ignoreCase = true)) {
            return PdfSearchResult(query, 0, emptyList(), 0)
        }
        val matches = listOf(
            PdfSearchMatch(pageIndex = 0, matchIndexInPage = 0, globalMatchIndex = 1, startOffset = 5, endOffset = 9),
            PdfSearchMatch(pageIndex = 0, matchIndexInPage = 1, globalMatchIndex = 2, startOffset = 20, endOffset = 24),
            PdfSearchMatch(pageIndex = 2, matchIndexInPage = 0, globalMatchIndex = 3, startOffset = 10, endOffset = 14)
        )
        return PdfSearchResult(
            query = query,
            totalMatches = matches.size,
            matches = matches,
            currentMatchIndex = 1
        )
    }
}

@RunWith(RobolectricTestRunner::class)
class SearchPdfTextUseCaseTest {

    private lateinit var context: Context
    private lateinit var fakeSearchEngine: FakePdfSearchEngine
    private lateinit var useCase: SearchPdfTextUseCase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        fakeSearchEngine = FakePdfSearchEngine()
        useCase = SearchPdfTextUseCase(fakeSearchEngine)
    }

    @Test
    fun invoke_blankQuery_returnsEmptySearchResult() = runBlocking {
        val result = useCase(context, "content://pdf/sample.pdf", "   ")
        assertEquals("", result.query)
        assertEquals(0, result.totalMatches)
        assertEquals(0, result.matches.size)
        assertEquals(0, result.currentMatchIndex)
    }

    @Test
    fun invoke_validQuery_returnsSearchResultsAndMatches() = runBlocking {
        val result = useCase(context, "content://pdf/sample.pdf", "test")
        assertEquals("test", result.query)
        assertEquals(3, result.totalMatches)
        assertEquals(3, result.matches.size)
        assertEquals(1, result.currentMatchIndex)

        assertEquals(0, result.matches[0].pageIndex)
        assertEquals(0, result.matches[1].pageIndex)
        assertEquals(2, result.matches[2].pageIndex)
    }
}
