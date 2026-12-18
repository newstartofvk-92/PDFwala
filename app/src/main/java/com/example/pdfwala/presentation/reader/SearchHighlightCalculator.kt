package com.example.pdfwala.presentation.reader

import com.example.pdfwala.domain.model.NormalizedRect
import com.example.pdfwala.domain.model.PdfSearchMatch
import com.example.pdfwala.domain.model.PdfSearchResult

data class SearchHighlightStyle(
    val activeFillColorArgb: Int,
    val activeFillAlpha: Float,
    val activeBorderColorArgb: Int,
    val activeBorderAlpha: Float,
    val inactiveFillColorArgb: Int,
    val inactiveFillAlpha: Float,
    val inactiveBorderColorArgb: Int,
    val inactiveBorderAlpha: Float
)

data class SearchHighlightRenderRect(
    val pageIndex: Int,
    val globalMatchIndex: Int,
    val isActive: Boolean,
    val leftPx: Float,
    val topPx: Float,
    val rightPx: Float,
    val bottomPx: Float
) {
    val widthPx: Float
        get() = rightPx - leftPx

    val heightPx: Float
        get() = bottomPx - topPx
}

data class SearchScrollTarget(
    val pageIndex: Int,
    val xPdfPt: Float,
    val yPdfPt: Float
)

object SearchHighlightCalculator {

    fun resolveHighlightStyle(isDarkSurface: Boolean): SearchHighlightStyle =
        if (isDarkSurface) {
            SearchHighlightStyle(
                activeFillColorArgb = 0xFF00E676.toInt(),
                activeFillAlpha = 0.42f,
                activeBorderColorArgb = 0xFF69F0AE.toInt(),
                activeBorderAlpha = 0.92f,
                inactiveFillColorArgb = 0xFFFFEE58.toInt(),
                inactiveFillAlpha = 0.36f,
                inactiveBorderColorArgb = 0xFFFDD835.toInt(),
                inactiveBorderAlpha = 0.65f
            )
        } else {
            SearchHighlightStyle(
                activeFillColorArgb = 0xFF00C853.toInt(),
                activeFillAlpha = 0.40f,
                activeBorderColorArgb = 0xFF1B5E20.toInt(),
                activeBorderAlpha = 0.90f,
                inactiveFillColorArgb = 0xFFFFEA00.toInt(),
                inactiveFillAlpha = 0.38f,
                inactiveBorderColorArgb = 0xFFF9A825.toInt(),
                inactiveBorderAlpha = 0.65f
            )
        }

    fun groupMatchesByPage(searchResult: PdfSearchResult?): Map<Int, List<PdfSearchMatch>> {
        val matches = searchResult?.matches ?: return emptyMap()
        if (matches.isEmpty()) return emptyMap()
        return matches.groupBy { it.pageIndex }
    }

    fun buildHighlightRects(
        matchesByPage: Map<Int, List<PdfSearchMatch>>,
        currentMatchIndex: Int,
        visiblePages: List<VisiblePageBounds>,
        viewportWidthPx: Float,
        viewportHeightPx: Float,
        paddingPx: Float = 0f
    ): List<SearchHighlightRenderRect> {
        if (
            matchesByPage.isEmpty() ||
            visiblePages.isEmpty() ||
            viewportWidthPx <= 0f ||
            viewportHeightPx <= 0f
        ) {
            return emptyList()
        }

        val safePadding = paddingPx.coerceAtLeast(0f)
        val inactiveRects = mutableListOf<SearchHighlightRenderRect>()
        val activeRects = mutableListOf<SearchHighlightRenderRect>()

        for (page in visiblePages) {
            val pageWidth = page.rightPx - page.leftPx
            val pageHeight = page.bottomPx - page.topPx
            if (pageWidth <= 0f || pageHeight <= 0f) continue

            val pageMatches = matchesByPage[page.pageIndex] ?: continue
            for (match in pageMatches) {
                if (match.bounds.isEmpty()) continue
                val isActive = currentMatchIndex > 0 && match.globalMatchIndex == currentMatchIndex
                val targetList = if (isActive) activeRects else inactiveRects

                for (normRect in match.bounds) {
                    val renderRect = toRenderRectOrNull(
                        normRect = normRect,
                        page = page,
                        pageWidth = pageWidth,
                        pageHeight = pageHeight,
                        viewportWidthPx = viewportWidthPx,
                        viewportHeightPx = viewportHeightPx,
                        paddingPx = safePadding,
                        globalMatchIndex = match.globalMatchIndex,
                        isActive = isActive
                    )
                    if (renderRect != null) {
                        targetList.add(renderRect)
                    }
                }
            }
        }

        if (inactiveRects.isEmpty() && activeRects.isEmpty()) return emptyList()
        return ArrayList<SearchHighlightRenderRect>(inactiveRects.size + activeRects.size).apply {
            addAll(inactiveRects)
            addAll(activeRects)
        }
    }

    fun resolveActiveMatchScrollTarget(
        match: PdfSearchMatch?,
        pageWidthPt: Int?,
        pageHeightPt: Int?
    ): SearchScrollTarget? {
        if (match == null || pageWidthPt == null || pageHeightPt == null) return null
        if (pageWidthPt <= 0 || pageHeightPt <= 0) return null
        val anchor = match.bounds.firstOrNull() ?: return null

        val centerXRatio = ((anchor.leftRatio + anchor.rightRatio) / 2f).coerceIn(0f, 1f)
        val centerYRatio = ((anchor.topRatio + anchor.bottomRatio) / 2f).coerceIn(0f, 1f)

        return SearchScrollTarget(
            pageIndex = match.pageIndex,
            xPdfPt = centerXRatio * pageWidthPt,
            yPdfPt = centerYRatio * pageHeightPt
        )
    }

    private fun toRenderRectOrNull(
        normRect: NormalizedRect,
        page: VisiblePageBounds,
        pageWidth: Float,
        pageHeight: Float,
        viewportWidthPx: Float,
        viewportHeightPx: Float,
        paddingPx: Float,
        globalMatchIndex: Int,
        isActive: Boolean
    ): SearchHighlightRenderRect? {
        val normLeft = normRect.leftRatio.coerceIn(0f, 1f)
        val normTop = normRect.topRatio.coerceIn(0f, 1f)
        val normRight = normRect.rightRatio.coerceIn(0f, 1f)
        val normBottom = normRect.bottomRatio.coerceIn(0f, 1f)

        if (normRight <= normLeft || normBottom <= normTop) return null

        val rawLeft = page.leftPx + normLeft * pageWidth - paddingPx
        val rawTop = page.topPx + normTop * pageHeight - paddingPx
        val rawRight = page.leftPx + normRight * pageWidth + paddingPx
        val rawBottom = page.topPx + normBottom * pageHeight + paddingPx

        val clippedToPageLeft = rawLeft.coerceIn(page.leftPx, page.rightPx)
        val clippedToPageTop = rawTop.coerceIn(page.topPx, page.bottomPx)
        val clippedToPageRight = rawRight.coerceIn(page.leftPx, page.rightPx)
        val clippedToPageBottom = rawBottom.coerceIn(page.topPx, page.bottomPx)

        if (clippedToPageRight <= clippedToPageLeft || clippedToPageBottom <= clippedToPageTop) {
            return null
        }

        if (
            clippedToPageRight <= 0f ||
            clippedToPageLeft >= viewportWidthPx ||
            clippedToPageBottom <= 0f ||
            clippedToPageTop >= viewportHeightPx
        ) {
            return null
        }

        return SearchHighlightRenderRect(
            pageIndex = page.pageIndex,
            globalMatchIndex = globalMatchIndex,
            isActive = isActive,
            leftPx = clippedToPageLeft,
            topPx = clippedToPageTop,
            rightPx = clippedToPageRight,
            bottomPx = clippedToPageBottom
        )
    }
}
