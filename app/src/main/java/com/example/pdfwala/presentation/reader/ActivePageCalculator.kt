package com.example.pdfwala.presentation.reader

import kotlin.math.abs

data class VisiblePageBounds(
    val pageIndex: Int,
    val leftPx: Float,
    val topPx: Float,
    val rightPx: Float,
    val bottomPx: Float
) {
    val verticalCenterPx: Float
        get() = (topPx + bottomPx) / 2f
}

data class PageBorderRect(
    val leftPx: Float,
    val topPx: Float,
    val widthPx: Float,
    val heightPx: Float
)

data class PageHighlightStyle(
    val borderColorArgb: Int,
    val borderAlpha: Float,
    val tintColorArgb: Int,
    val tintCenterAlpha: Float,
    val tintMidAlpha: Float,
    val tintEdgeAlpha: Float
)

data class ActivePageHighlightRenderItem(
    val pageIndex: Int,
    val borderRect: PageBorderRect,
    val opacity: Float
)

object ActivePageCalculator {

    private const val MIN_VISIBLE_HIGHLIGHT_OPACITY = 0.005f

    fun findActivePageBounds(
        viewportHeightPx: Float,
        visiblePages: List<VisiblePageBounds>
    ): VisiblePageBounds? {
        if (viewportHeightPx <= 0f || visiblePages.isEmpty()) {
            return null
        }

        val viewportCenterY = viewportHeightPx / 2f
        return visiblePages.minWithOrNull(
            compareBy<VisiblePageBounds>(
                { verticalDistanceToCenter(it, viewportCenterY) },
                { abs(it.verticalCenterPx - viewportCenterY) },
                { it.pageIndex }
            )
        )
    }

    fun calculateActivePage(
        viewportHeightPx: Float,
        visiblePages: List<VisiblePageBounds>,
        totalPages: Int
    ): Int? {
        if (totalPages <= 0) return null
        val activeBounds = findActivePageBounds(viewportHeightPx, visiblePages) ?: return null
        return (activeBounds.pageIndex + 1).coerceIn(1, totalPages)
    }

    fun calculateBorderRect(
        bounds: VisiblePageBounds,
        strokeWidthPx: Float
    ): PageBorderRect? {
        if (strokeWidthPx < 0f) return null
        val rawWidth = bounds.rightPx - bounds.leftPx
        val rawHeight = bounds.bottomPx - bounds.topPx
        if (rawWidth <= strokeWidthPx || rawHeight <= strokeWidthPx) {
            return null
        }
        val halfStroke = strokeWidthPx / 2f
        return PageBorderRect(
            leftPx = bounds.leftPx + halfStroke,
            topPx = bounds.topPx + halfStroke,
            widthPx = rawWidth - strokeWidthPx,
            heightPx = rawHeight - strokeWidthPx
        )
    }

    fun resolveHighlightStyle(isDarkSurface: Boolean): PageHighlightStyle =
        if (isDarkSurface) {
            PageHighlightStyle(
                borderColorArgb = 0xFF66BB6A.toInt(),
                borderAlpha = 0.82f,
                tintColorArgb = 0xFF66BB6A.toInt(),
                tintCenterAlpha = 0.085f,
                tintMidAlpha = 0.032f,
                tintEdgeAlpha = 0f
            )
        } else {
            PageHighlightStyle(
                borderColorArgb = 0xFF2E7D32.toInt(),
                borderAlpha = 0.78f,
                tintColorArgb = 0xFF2E7D32.toInt(),
                tintCenterAlpha = 0.065f,
                tintMidAlpha = 0.024f,
                tintEdgeAlpha = 0f
            )
        }

    fun buildHighlightRenderItems(
        visiblePages: List<VisiblePageBounds>,
        pageOpacities: Map<Int, Float>,
        strokeWidthPx: Float
    ): List<ActivePageHighlightRenderItem> {
        if (visiblePages.isEmpty() || pageOpacities.isEmpty() || strokeWidthPx < 0f) {
            return emptyList()
        }
        return visiblePages.mapNotNull { bounds ->
            val rawOpacity = pageOpacities[bounds.pageIndex] ?: return@mapNotNull null
            val opacity = rawOpacity.coerceIn(0f, 1f)
            if (opacity <= MIN_VISIBLE_HIGHLIGHT_OPACITY) return@mapNotNull null
            val rect = calculateBorderRect(bounds, strokeWidthPx) ?: return@mapNotNull null
            ActivePageHighlightRenderItem(
                pageIndex = bounds.pageIndex,
                borderRect = rect,
                opacity = opacity
            )
        }
    }

    private fun verticalDistanceToCenter(page: VisiblePageBounds, centerY: Float): Float =
        when {
            centerY < page.topPx -> page.topPx - centerY
            centerY > page.bottomPx -> centerY - page.bottomPx
            else -> 0f
        }
}

object InitialRestorationCoordinator {

    suspend fun restoreIfNeeded(
        sessionId: Long,
        targetPageNumber: Int,
        totalPages: Int,
        firstContentLoaded: Boolean,
        alreadyRestored: Boolean,
        scrollToPage: suspend (pageIndex: Int) -> Unit,
        awaitSettled: suspend (targetPageIndex: Int, targetPageNumber: Int) -> Unit,
        onRestorationCompleted: (Long) -> Unit
    ): Boolean {
        if (!firstContentLoaded || alreadyRestored || totalPages <= 0) {
            return false
        }

        val clampedPageNumber = targetPageNumber.coerceIn(1, totalPages)
        if (clampedPageNumber <= 1) {
            onRestorationCompleted(sessionId)
            return true
        }

        val targetPageIndex = clampedPageNumber - 1
        scrollToPage(targetPageIndex)
        awaitSettled(targetPageIndex, clampedPageNumber)
        onRestorationCompleted(sessionId)
        return true
    }
}
