package com.example.pdfwala.presentation.reader

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ActivePageCalculatorTest {

    @Test
    fun restoringPage5_withPage4PartiallyVisibleAtTop_selectsPage5NotPage4() {
        // Simulates a 5-page PDF scrolled to bottom/page 5 on a 2096px viewport (centre = 1048px)
        val visiblePages = listOf(
            VisiblePageBounds(pageIndex = 3, leftPx = 0f, topPx = -988f, rightPx = 1080f, bottomPx = 539f),
            VisiblePageBounds(pageIndex = 4, leftPx = 0f, topPx = 569f, rightPx = 1080f, bottomPx = 2096f)
        )

        val activePage = ActivePageCalculator.calculateActivePage(
            viewportHeightPx = 2096f,
            visiblePages = visiblePages,
            totalPages = 5
        )

        assertEquals(5, activePage)
    }

    @Test
    fun restoringPage44_withPage43PartiallyVisibleAtTop_selectsPage44() {
        // Exact Moto G64 geometry observed when scrollToPage(43) centers page 44 in a 96-page PDF
        val visiblePages = listOf(
            VisiblePageBounds(pageIndex = 42, leftPx = 0f, topPx = -1272f, rightPx = 1080f, bottomPx = 254f),
            VisiblePageBounds(pageIndex = 43, leftPx = 0f, topPx = 285f, rightPx = 1080f, bottomPx = 1811f),
            VisiblePageBounds(pageIndex = 44, leftPx = 0f, topPx = 1842f, rightPx = 1080f, bottomPx = 3368f)
        )

        val activePage = ActivePageCalculator.calculateActivePage(
            viewportHeightPx = 2096f,
            visiblePages = visiblePages,
            totalPages = 96
        )

        assertEquals(44, activePage)
    }

    @Test
    fun restoringPage223_withPage222PartiallyVisibleAtTop_selectsPage223() {
        // Exact Moto G64 geometry observed when scrollToPage(222) centers page 223 in a 321-page PDF
        val visiblePages = listOf(
            VisiblePageBounds(pageIndex = 221, leftPx = 0f, topPx = -1077f, rightPx = 1080f, bottomPx = 320f),
            VisiblePageBounds(pageIndex = 222, leftPx = 0f, topPx = 350f, rightPx = 1080f, bottomPx = 1747f),
            VisiblePageBounds(pageIndex = 223, leftPx = 0f, topPx = 1777f, rightPx = 1080f, bottomPx = 3174f)
        )

        val activePage = ActivePageCalculator.calculateActivePage(
            viewportHeightPx = 2096f,
            visiblePages = visiblePages,
            totalPages = 321
        )

        assertEquals(223, activePage)
    }

    @Test
    fun twoPagesVisible_viewportCentreDeterminesActivePage() {
        val visiblePages = listOf(
            VisiblePageBounds(pageIndex = 0, leftPx = 0f, topPx = -400f, rightPx = 1080f, bottomPx = 950f),
            VisiblePageBounds(pageIndex = 1, leftPx = 0f, topPx = 980f, rightPx = 1080f, bottomPx = 2330f)
        )

        // Viewport height 1800 -> centre 900 lies inside page 0 (1-based: 1)
        assertEquals(
            1,
            ActivePageCalculator.calculateActivePage(
                viewportHeightPx = 1800f,
                visiblePages = visiblePages,
                totalPages = 10
            )
        )

        // Viewport height 2000 -> centre 1000 lies inside page 1 (1-based: 2)
        assertEquals(
            2,
            ActivePageCalculator.calculateActivePage(
                viewportHeightPx = 2000f,
                visiblePages = visiblePages,
                totalPages = 10
            )
        )
    }

    @Test
    fun viewportCentreInGapBetweenPages_selectsNearestVisiblePage() {
        // Gap is [990f, 1020f]; viewport centre is 1000f -> 10px from page 4, 20px from page 5
        val closerToPrevious = listOf(
            VisiblePageBounds(pageIndex = 3, leftPx = 0f, topPx = -200f, rightPx = 1080f, bottomPx = 990f),
            VisiblePageBounds(pageIndex = 4, leftPx = 0f, topPx = 1020f, rightPx = 1080f, bottomPx = 2210f)
        )
        assertEquals(
            4,
            ActivePageCalculator.calculateActivePage(
                viewportHeightPx = 2000f,
                visiblePages = closerToPrevious,
                totalPages = 10
            )
        )

        // Gap is [970f, 1006f]; viewport centre is 1000f -> 30px from page 4, 6px from page 5
        val closerToNext = listOf(
            VisiblePageBounds(pageIndex = 3, leftPx = 0f, topPx = -220f, rightPx = 1080f, bottomPx = 970f),
            VisiblePageBounds(pageIndex = 4, leftPx = 0f, topPx = 1006f, rightPx = 1080f, bottomPx = 2196f)
        )
        assertEquals(
            5,
            ActivePageCalculator.calculateActivePage(
                viewportHeightPx = 2000f,
                visiblePages = closerToNext,
                totalPages = 10
            )
        )
    }

    @Test
    fun emptyOrZeroViewport_returnsNullInsteadOfFallingBackToFirstPage() {
        val visiblePages = listOf(
            VisiblePageBounds(pageIndex = 3, leftPx = 0f, topPx = 0f, rightPx = 1080f, bottomPx = 1000f)
        )

        assertNull(ActivePageCalculator.calculateActivePage(0f, visiblePages, totalPages = 5))
        assertNull(ActivePageCalculator.calculateActivePage(2000f, emptyList(), totalPages = 5))
        assertNull(ActivePageCalculator.calculateActivePage(2000f, visiblePages, totalPages = 0))
    }

    @Test
    fun restorationCoordinator_doesNotRunBeforeFirstContentLoad() = runTest {
        var scrolledTo: Int? = null
        var completed = false

        val executed = InitialRestorationCoordinator.restoreIfNeeded(
            sessionId = 1L,
            targetPageNumber = 44,
            totalPages = 96,
            firstContentLoaded = false,
            alreadyRestored = false,
            scrollToPage = { scrolledTo = it },
            awaitSettled = { _, _ -> },
            onRestorationCompleted = { completed = true }
        )

        assertFalse(executed)
        assertNull(scrolledTo)
        assertFalse(completed)
    }

    @Test
    fun restorationCoordinator_doesNotRunDuplicateRestorationWhenAlreadyRestored() = runTest {
        var scrollCount = 0
        var completedCount = 0

        val firstRun = InitialRestorationCoordinator.restoreIfNeeded(
            sessionId = 1L,
            targetPageNumber = 223,
            totalPages = 321,
            firstContentLoaded = true,
            alreadyRestored = false,
            scrollToPage = { scrollCount++ },
            awaitSettled = { _, _ -> },
            onRestorationCompleted = { completedCount++ }
        )
        val recomposedRun = InitialRestorationCoordinator.restoreIfNeeded(
            sessionId = 1L,
            targetPageNumber = 223,
            totalPages = 321,
            firstContentLoaded = true,
            alreadyRestored = true,
            scrollToPage = { scrollCount++ },
            awaitSettled = { _, _ -> },
            onRestorationCompleted = { completedCount++ }
        )

        assertTrue(firstRun)
        assertFalse(recomposedRun)
        assertEquals(1, scrollCount)
        assertEquals(1, completedCount)
    }

    @Test
    fun restorationCoordinator_clampsInvalidSavedPagesAndWaitsUntilSettled() = runTest {
        val events = mutableListOf<String>()

        InitialRestorationCoordinator.restoreIfNeeded(
            sessionId = 7L,
            targetPageNumber = 999,
            totalPages = 5,
            firstContentLoaded = true,
            alreadyRestored = false,
            scrollToPage = { idx -> events.add("scroll:$idx") },
            awaitSettled = { idx, page -> events.add("settled:$idx:$page") },
            onRestorationCompleted = { id -> events.add("done:$id") }
        )

        assertEquals(listOf("scroll:4", "settled:4:5", "done:7"), events)

        val zeroEvents = mutableListOf<String>()
        InitialRestorationCoordinator.restoreIfNeeded(
            sessionId = 8L,
            targetPageNumber = -3,
            totalPages = 5,
            firstContentLoaded = true,
            alreadyRestored = false,
            scrollToPage = { idx -> zeroEvents.add("scroll:$idx") },
            awaitSettled = { idx, page -> zeroEvents.add("settled:$idx:$page") },
            onRestorationCompleted = { id -> zeroEvents.add("done:$id") }
        )

        // Clamped to page 1 -> completes without scrolling
        assertEquals(listOf("done:8"), zeroEvents)
    }

    @Test
    fun calculateBorderRect_insetsByHalfStrokeAndRejectsDegenerateBounds() {
        val bounds = VisiblePageBounds(
            pageIndex = 2,
            leftPx = 0f,
            topPx = 100f,
            rightPx = 1080f,
            bottomPx = 1600f
        )

        val rect = ActivePageCalculator.calculateBorderRect(bounds, strokeWidthPx = 6f)
        assertEquals(PageBorderRect(leftPx = 3f, topPx = 103f, widthPx = 1074f, heightPx = 1494f), rect)

        val degenerate = ActivePageCalculator.calculateBorderRect(
            bounds.copy(rightPx = 4f),
            strokeWidthPx = 6f
        )
        assertEquals(null, degenerate)
    }

    @Test
    fun resolveHighlightStyle_keepsSubtleEdgeFadingTintAndReadableOpacityInLightAndDark() {
        val lightStyle = ActivePageCalculator.resolveHighlightStyle(isDarkSurface = false)
        val darkStyle = ActivePageCalculator.resolveHighlightStyle(isDarkSurface = true)

        // Subtle center tint keeps PDF content highly readable (< 12% opacity) and fades to 0 at edges
        assertTrue(lightStyle.tintCenterAlpha in 0.03f..0.10f)
        assertTrue(lightStyle.tintMidAlpha > 0.01f && lightStyle.tintMidAlpha < lightStyle.tintCenterAlpha)
        assertEquals(0f, lightStyle.tintEdgeAlpha, 0f)
        assertTrue(lightStyle.borderAlpha >= 0.70f)

        assertTrue(darkStyle.tintCenterAlpha in 0.03f..0.12f)
        assertTrue(darkStyle.tintMidAlpha > 0.01f && darkStyle.tintMidAlpha < darkStyle.tintCenterAlpha)
        assertEquals(0f, darkStyle.tintEdgeAlpha, 0f)
        assertTrue(darkStyle.borderAlpha >= 0.70f)
    }

    @Test
    fun buildHighlightRenderItems_preservesCrossFadingVisiblePagesAndDropsFadedOutPages() {
        val visiblePages = listOf(
            VisiblePageBounds(pageIndex = 3, leftPx = 0f, topPx = -200f, rightPx = 1080f, bottomPx = 900f),
            VisiblePageBounds(pageIndex = 4, leftPx = 0f, topPx = 930f, rightPx = 1080f, bottomPx = 2030f)
        )
        val opacities = mapOf(
            2 to 0.8f,   // Offscreen page must not be emitted
            3 to 0.35f,  // Outgoing page mid fade-out
            4 to 0.65f,  // Incoming active page mid fade-in
            5 to 0.002f  // Negligible opacity should be dropped
        )

        val items = ActivePageCalculator.buildHighlightRenderItems(
            visiblePages = visiblePages,
            pageOpacities = opacities,
            strokeWidthPx = 6f
        )

        assertEquals(2, items.size)
        assertEquals(3, items[0].pageIndex)
        assertEquals(0.35f, items[0].opacity, 0.0001f)
        assertEquals(PageBorderRect(3f, -197f, 1074f, 1094f), items[0].borderRect)

        assertEquals(4, items[1].pageIndex)
        assertEquals(0.65f, items[1].opacity, 0.0001f)
        assertEquals(PageBorderRect(3f, 933f, 1074f, 1094f), items[1].borderRect)
    }
}
