package com.example.pdfwala.presentation.reader

import com.example.pdfwala.domain.model.NormalizedRect
import com.example.pdfwala.domain.model.PdfSearchMatch
import com.example.pdfwala.domain.model.PdfSearchResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchHighlightCalculatorTest {

    @Test
    fun resolveHighlightStyle_activeGreenDistinctFromInactiveYellow() {
        listOf(false, true).forEach { isDark ->
            val style = SearchHighlightCalculator.resolveHighlightStyle(isDark)
            assertNotEquals(style.activeFillColorArgb, style.inactiveFillColorArgb)
            assertTrue(style.activeFillAlpha in 0.1f..0.75f)
            assertTrue(style.inactiveFillAlpha in 0.1f..0.75f)
            // Active fill has higher green channel than red; inactive yellow has high red & green
            val activeGreen = (style.activeFillColorArgb ushr 8) and 0xFF
            val activeRed = (style.activeFillColorArgb ushr 16) and 0xFF
            assertTrue(activeGreen > activeRed)

            val inactiveRed = (style.inactiveFillColorArgb ushr 16) and 0xFF
            val inactiveGreen = (style.inactiveFillColorArgb ushr 8) and 0xFF
            assertTrue(inactiveRed > 200 && inactiveGreen > 200)
        }
    }

    @Test
    fun buildHighlightRects_multipleMatchesOnPage_marksOnlyActiveMatchAndDrawsItLast() {
        val matches = listOf(
            PdfSearchMatch(
                pageIndex = 0,
                matchIndexInPage = 0,
                globalMatchIndex = 1,
                startOffset = 0,
                endOffset = 5,
                bounds = listOf(NormalizedRect(0.1f, 0.1f, 0.2f, 0.13f))
            ),
            PdfSearchMatch(
                pageIndex = 0,
                matchIndexInPage = 1,
                globalMatchIndex = 2,
                startOffset = 10,
                endOffset = 15,
                bounds = listOf(NormalizedRect(0.3f, 0.1f, 0.4f, 0.13f))
            ),
            PdfSearchMatch(
                pageIndex = 0,
                matchIndexInPage = 2,
                globalMatchIndex = 3,
                startOffset = 20,
                endOffset = 25,
                bounds = listOf(NormalizedRect(0.1f, 0.2f, 0.2f, 0.23f))
            )
        )
        val result = PdfSearchResult(
            query = "match",
            totalMatches = 3,
            matches = matches,
            currentMatchIndex = 2
        )
        val matchesByPage = SearchHighlightCalculator.groupMatchesByPage(result)
        val visiblePages = listOf(
            VisiblePageBounds(pageIndex = 0, leftPx = 0f, topPx = 0f, rightPx = 1000f, bottomPx = 1400f)
        )

        val rects = SearchHighlightCalculator.buildHighlightRects(
            matchesByPage = matchesByPage,
            currentMatchIndex = 2,
            visiblePages = visiblePages,
            viewportWidthPx = 1080f,
            viewportHeightPx = 2000f
        )

        assertEquals(3, rects.size)
        // Inactive rects drawn first, active rect drawn last on top
        assertFalse(rects[0].isActive)
        assertFalse(rects[1].isActive)
        assertTrue(rects[2].isActive)
        assertEquals(2, rects[2].globalMatchIndex)

        // Next match: match 2 becomes inactive yellow, match 3 becomes active green
        val rectsAfterNext = SearchHighlightCalculator.buildHighlightRects(
            matchesByPage = matchesByPage,
            currentMatchIndex = 3,
            visiblePages = visiblePages,
            viewportWidthPx = 1080f,
            viewportHeightPx = 2000f
        )
        assertFalse(rectsAfterNext.first { it.globalMatchIndex == 2 }.isActive)
        assertTrue(rectsAfterNext.last().isActive)
        assertEquals(3, rectsAfterNext.last().globalMatchIndex)
    }

    @Test
    fun buildHighlightRects_zoomAndScrollOffsets_transformsMixedPageDimensionsAccurately() {
        val result = PdfSearchResult(
            query = "pdf",
            totalMatches = 3,
            matches = listOf(
                PdfSearchMatch(
                    pageIndex = 0,
                    matchIndexInPage = 0,
                    globalMatchIndex = 1,
                    startOffset = 0,
                    endOffset = 3,
                    bounds = listOf(NormalizedRect(0.25f, 0.2f, 0.5f, 0.25f))
                ),
                PdfSearchMatch(
                    pageIndex = 0,
                    matchIndexInPage = 1,
                    globalMatchIndex = 2,
                    startOffset = 10,
                    endOffset = 13,
                    bounds = listOf(NormalizedRect(0.25f, 0.7f, 0.5f, 0.75f))
                ),
                PdfSearchMatch(
                    pageIndex = 1,
                    matchIndexInPage = 0,
                    globalMatchIndex = 3,
                    startOffset = 0,
                    endOffset = 3,
                    bounds = listOf(
                        NormalizedRect(0.55f, 0.2f, 0.70f, 0.24f),
                        NormalizedRect(0.10f, 0.25f, 0.25f, 0.29f)
                    )
                )
            ),
            currentMatchIndex = 3
        )

        // Simulate zoom = 2.0f and scrolled position across two different page sizes:
        // Page 0: 500x700 -> zoomed 1000x1400 at (-100, -900) -> visible bottom at +500
        // Page 1: 800x600 -> zoomed 1600x1200 at (-100, 520)
        val visiblePages = listOf(
            VisiblePageBounds(pageIndex = 0, leftPx = -100f, topPx = -900f, rightPx = 900f, bottomPx = 500f),
            VisiblePageBounds(pageIndex = 1, leftPx = -100f, topPx = 520f, rightPx = 1500f, bottomPx = 1720f)
        )

        val rects = SearchHighlightCalculator.buildHighlightRects(
            matchesByPage = SearchHighlightCalculator.groupMatchesByPage(result),
            currentMatchIndex = 3,
            visiblePages = visiblePages,
            viewportWidthPx = 1080f,
            viewportHeightPx = 2000f
        )

        // Match 1 on page 0 is scrolled above viewport (top=-620, bottom=-550) -> culled.
        // Match 2 on page 0 is visible at left=150, top=80, right=400, bottom=150.
        // Match 3 on page 1 has 2 line rects visible on screen.
        assertEquals(3, rects.size)
        val p0Rect = rects.single { it.pageIndex == 0 }
        assertFalse(p0Rect.isActive)
        assertEquals(150f, p0Rect.leftPx, 0.01f)
        assertEquals(80f, p0Rect.topPx, 0.01f)
        assertEquals(400f, p0Rect.rightPx, 0.01f)
        assertEquals(150f, p0Rect.bottomPx, 0.01f)

        val p1Rects = rects.filter { it.pageIndex == 1 }
        assertEquals(2, p1Rects.size)
        assertTrue(p1Rects.all { it.isActive })
        assertEquals(-100f + 0.55f * 1600f, p1Rects[0].leftPx, 0.01f)
        assertEquals(520f + 0.2f * 1200f, p1Rects[0].topPx, 0.01f)
        assertEquals(-100f + 0.10f * 1600f, p1Rects[1].leftPx, 0.01f)
        assertEquals(520f + 0.25f * 1200f, p1Rects[1].topPx, 0.01f)
    }

    @Test
    fun buildHighlightRects_multiLineMatch_producesSeparateRectsAtScaledPositions() {
        val result = PdfSearchResult(
            query = "annual report",
            totalMatches = 1,
            matches = listOf(
                PdfSearchMatch(
                    pageIndex = 0,
                    matchIndexInPage = 0,
                    globalMatchIndex = 1,
                    startOffset = 0,
                    endOffset = 13,
                    bounds = listOf(
                        NormalizedRect(0.7f, 0.2f, 0.9f, 0.23f),
                        NormalizedRect(0.1f, 0.24f, 0.25f, 0.27f)
                    )
                )
            ),
            currentMatchIndex = 1
        )
        val visiblePages = listOf(
            VisiblePageBounds(pageIndex = 0, leftPx = 40f, topPx = 100f, rightPx = 1040f, bottomPx = 1500f)
        )

        val rects = SearchHighlightCalculator.buildHighlightRects(
            matchesByPage = SearchHighlightCalculator.groupMatchesByPage(result),
            currentMatchIndex = 1,
            visiblePages = visiblePages,
            viewportWidthPx = 1080f,
            viewportHeightPx = 2000f
        )

        assertEquals(2, rects.size)
        assertTrue(rects.all { it.isActive })

        assertEquals(40f + 0.7f * 1000f, rects[0].leftPx, 0.01f)
        assertEquals(100f + 0.2f * 1400f, rects[0].topPx, 0.01f)
        assertEquals(40f + 0.1f * 1000f, rects[1].leftPx, 0.01f)
        assertEquals(100f + 0.24f * 1400f, rects[1].topPx, 0.01f)
    }

    @Test
    fun buildHighlightRects_clearedOrEmptySearch_returnsEmptyList() {
        val visiblePages = listOf(
            VisiblePageBounds(pageIndex = 0, leftPx = 0f, topPx = 0f, rightPx = 1000f, bottomPx = 1400f)
        )
        val emptyMap = SearchHighlightCalculator.groupMatchesByPage(null)
        assertTrue(emptyMap.isEmpty())

        assertTrue(
            SearchHighlightCalculator.buildHighlightRects(
                matchesByPage = emptyMap,
                currentMatchIndex = 0,
                visiblePages = visiblePages,
                viewportWidthPx = 1080f,
                viewportHeightPx = 2000f
            ).isEmpty()
        )
    }

    @Test
    fun resolveActiveMatchScrollTarget_computesPdfPointCenterFromFirstBound() {
        val match = PdfSearchMatch(
            pageIndex = 4,
            matchIndexInPage = 0,
            globalMatchIndex = 7,
            startOffset = 10,
            endOffset = 18,
            bounds = listOf(
                NormalizedRect(0.20f, 0.40f, 0.60f, 0.50f),
                NormalizedRect(0.05f, 0.52f, 0.15f, 0.55f)
            )
        )

        val target = SearchHighlightCalculator.resolveActiveMatchScrollTarget(
            match = match,
            pageWidthPt = 600,
            pageHeightPt = 800
        )

        assertEquals(4, target?.pageIndex)
        assertEquals(240f, target?.xPdfPt ?: 0f, 0.01f)
        assertEquals(360f, target?.yPdfPt ?: 0f, 0.01f)

        assertNull(
            SearchHighlightCalculator.resolveActiveMatchScrollTarget(
                match = match.copy(bounds = emptyList()),
                pageWidthPt = 600,
                pageHeightPt = 800
            )
        )
    }
}
