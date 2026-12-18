package com.example.pdfwala.data.reader

import android.content.Context
import android.os.ParcelFileDescriptor
import androidx.core.net.toUri
import com.example.pdfwala.domain.model.NormalizedRect
import com.example.pdfwala.domain.model.PdfSearchMatch
import com.example.pdfwala.domain.model.PdfSearchResult
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.Writer
import kotlin.math.abs
import kotlin.math.hypot

interface PdfSearchEngine {
    suspend fun searchDocument(
        context: Context,
        documentUri: String,
        query: String,
        password: String? = null
    ): PdfSearchResult
}

class PdfBoxSearchEngine : PdfSearchEngine {

    private val searchMutex = Mutex()

    override suspend fun searchDocument(
        context: Context,
        documentUri: String,
        query: String,
        password: String?
    ): PdfSearchResult = withContext(Dispatchers.IO) {
        val normalizedQuery = normalizeSearchQuery(query)
        if (normalizedQuery.isBlank()) {
            return@withContext PdfSearchResult(query, 0, emptyList(), 0)
        }

        searchMutex.withLock {
            PDFBoxResourceLoader.init(context.applicationContext)

            val uri = documentUri.toUri()
            val pfd = context.contentResolver.openFileDescriptor(uri, "r")
                ?: return@withContext PdfSearchResult(query, 0, emptyList(), 0)

            val inputStream = ParcelFileDescriptor.AutoCloseInputStream(pfd)
            var pdDocument: PDDocument? = null

            try {
                pdDocument = if (password != null) {
                    PDDocument.load(inputStream, password, MemoryUsageSetting.setupTempFileOnly())
                } else {
                    PDDocument.load(inputStream, MemoryUsageSetting.setupTempFileOnly())
                }

                searchLoadedDocument(pdDocument, query, normalizedQuery)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                PdfSearchResult(query, 0, emptyList(), 0)
            } finally {
                try { pdDocument?.close() } catch (_: Exception) {}
                try { inputStream.close() } catch (_: Exception) {}
            }
        }
    }

    internal suspend fun searchLoadedDocument(
        pdDocument: PDDocument,
        rawQuery: String,
        normalizedQuery: String = normalizeSearchQuery(rawQuery)
    ): PdfSearchResult {
        if (normalizedQuery.isBlank()) {
            return PdfSearchResult(rawQuery, 0, emptyList(), 0)
        }

        val totalPages = pdDocument.numberOfPages
        val matches = mutableListOf<PdfSearchMatch>()
        var globalMatchCounter = 0

        val coroutineCtx = currentCoroutineContext()
        val stripper = PositionCapturingTextStripper(
            cancelCheck = { coroutineCtx.ensureActive() }
        )

        for (pageIndex in 0 until totalPages) {
            coroutineCtx.ensureActive()

            val page = pdDocument.getPage(pageIndex)
            stripper.resetForPage()
            stripper.startPage = pageIndex + 1
            stripper.endPage = pageIndex + 1

            val extracted = try {
                stripper.writeText(pdDocument, NullWriter)
                stripper.snapshot()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }

            if (extracted != null && extracted.text.isNotBlank()) {
                val pageText = extracted.text
                var matchIndexInPage = 0
                var searchStartOffset = 0

                while (searchStartOffset < pageText.length) {
                    coroutineCtx.ensureActive()
                    val foundIndex = pageText.indexOf(normalizedQuery, searchStartOffset, ignoreCase = true)
                    if (foundIndex < 0) break

                    globalMatchCounter++
                    val endOffset = foundIndex + normalizedQuery.length
                    val matchBounds = computeMatchBounds(
                        page = page,
                        charPositions = extracted.charPositions,
                        startOffset = foundIndex,
                        endOffset = endOffset
                    )

                    matches.add(
                        PdfSearchMatch(
                            pageIndex = pageIndex,
                            matchIndexInPage = matchIndexInPage,
                            globalMatchIndex = globalMatchCounter,
                            startOffset = foundIndex,
                            endOffset = endOffset,
                            bounds = matchBounds
                        )
                    )

                    matchIndexInPage++
                    searchStartOffset = endOffset
                }
            }
        }

        return PdfSearchResult(
            query = rawQuery,
            totalMatches = matches.size,
            matches = matches,
            currentMatchIndex = if (matches.isNotEmpty()) 1 else 0
        )
    }

    internal data class ExtractedPageText(
        val text: String,
        val charPositions: List<TextPosition?>
    )

    private class PositionCapturingTextStripper(
        private val cancelCheck: () -> Unit
    ) : PDFTextStripper() {

        private val textBuilder = StringBuilder()
        private val charPositions = ArrayList<TextPosition?>()

        init {
            sortByPosition = true
        }

        fun resetForPage() {
            textBuilder.setLength(0)
            charPositions.clear()
        }

        fun snapshot(): ExtractedPageText {
            var end = textBuilder.length
            while (end > 0 && textBuilder[end - 1] == ' ') {
                end--
            }
            return ExtractedPageText(
                text = textBuilder.substring(0, end),
                charPositions = charPositions.subList(0, end).toList()
            )
        }

        override fun writeString(text: String, textPositions: MutableList<TextPosition>) {
            cancelCheck()
            val len = text.length
            if (len == 0) return
            val posCount = textPositions.size
            for (i in 0 until len) {
                val ch = text[i]
                if (ch.isWhitespace()) {
                    appendNormalizedSpace()
                } else {
                    val tp = if (posCount > 0) {
                        textPositions[(i * posCount) / len]
                    } else {
                        null
                    }
                    textBuilder.append(ch)
                    charPositions.add(tp)
                }
            }
        }

        override fun writeString(text: String) {
            cancelCheck()
            for (ch in text) {
                if (ch.isWhitespace()) {
                    appendNormalizedSpace()
                } else {
                    textBuilder.append(ch)
                    charPositions.add(null)
                }
            }
        }

        override fun writeWordSeparator() {
            appendNormalizedSpace()
        }

        override fun writeLineSeparator() {
            appendNormalizedSpace()
        }

        private fun appendNormalizedSpace() {
            if (textBuilder.isNotEmpty() && textBuilder[textBuilder.length - 1] != ' ') {
                textBuilder.append(' ')
                charPositions.add(null)
            }
        }
    }

    private object NullWriter : Writer() {
        override fun write(cbuf: CharArray, off: Int, len: Int) = Unit
        override fun flush() = Unit
        override fun close() = Unit
    }

    internal companion object {
        private val WHITESPACE_REGEX = Regex("\\s+")

        internal fun normalizeSearchQuery(query: String): String =
            WHITESPACE_REGEX.replace(query.trim(), " ")

        internal fun computeMatchBounds(
            page: PDPage,
            charPositions: List<TextPosition?>,
            startOffset: Int,
            endOffset: Int
        ): List<NormalizedRect> {
            if (startOffset < 0 || endOffset <= startOffset || startOffset >= charPositions.size) {
                return emptyList()
            }
            val safeEnd = endOffset.coerceAtMost(charPositions.size)
            val glyphs = ArrayList<GlyphBox>(safeEnd - startOffset)
            var prevTp: TextPosition? = null

            for (i in startOffset until safeEnd) {
                val tp = charPositions[i] ?: continue
                if (tp === prevTp) continue
                prevTp = tp
                toGlyphBox(tp, page)?.let { glyphs.add(it) }
            }

            return mergeGlyphBoxesByLine(glyphs)
        }

        internal fun toGlyphBox(tp: TextPosition, page: PDPage): GlyphBox? {
            val cropBox = page.cropBox ?: page.mediaBox ?: return null
            val unrotatedW = cropBox.width
            val unrotatedH = cropBox.height
            if (unrotatedW <= 0f || unrotatedH <= 0f) return null

            val rotation = (((page.rotation % 360) + 360) % 360 / 90) * 90
            val renderedW = if (rotation == 90 || rotation == 270) unrotatedH else unrotatedW
            val renderedH = if (rotation == 90 || rotation == 270) unrotatedW else unrotatedH

            val matrix = tp.textMatrix
            val x0 = matrix.translateX
            val y0 = matrix.translateY
            var x1 = tp.endX
            var y1 = tp.endY

            val bx = x1 - x0
            val by = y1 - y0
            val bLen = hypot(bx, by)

            var ux = matrix.shearX
            var uy = matrix.scaleY
            var uLen = hypot(ux, uy)
            if (uLen < 1e-4f && bLen >= 1e-4f) {
                ux = -by / bLen
                uy = bx / bLen
                uLen = 1f
            }
            if (uLen < 1e-4f) return null
            ux /= uLen
            uy /= uLen

            val rawHeight = tp.height
            val glyphHeight = if (rawHeight > 0.5f) {
                rawHeight
            } else {
                maxOf(hypot(matrix.shearX, matrix.scaleY), tp.fontSizeInPt, 1f)
            }

            if (bLen < 1e-4f) {
                val fallbackAdvance = maxOf(tp.width, glyphHeight * 0.5f)
                x1 = x0 + uy * fallbackAdvance
                y1 = y0 - ux * fallbackAdvance
            }

            val ascender = glyphHeight * 1.15f
            val descender = glyphHeight * 0.28f

            val ax = ux * ascender
            val ay = uy * ascender
            val dx = -ux * descender
            val dy = -uy * descender

            var minRx = Float.POSITIVE_INFINITY
            var minRy = Float.POSITIVE_INFINITY
            var maxRx = Float.NEGATIVE_INFINITY
            var maxRy = Float.NEGATIVE_INFINITY

            fun includeUnrotatedPoint(px: Float, py: Float) {
                val rx: Float
                val ry: Float
                when (rotation) {
                    90 -> {
                        rx = py
                        ry = px
                    }
                    180 -> {
                        rx = unrotatedW - px
                        ry = py
                    }
                    270 -> {
                        rx = unrotatedH - py
                        ry = unrotatedW - px
                    }
                    else -> {
                        rx = px
                        ry = unrotatedH - py
                    }
                }
                if (rx < minRx) minRx = rx
                if (ry < minRy) minRy = ry
                if (rx > maxRx) maxRx = rx
                if (ry > maxRy) maxRy = ry
            }

            includeUnrotatedPoint(x0 + dx, y0 + dy)
            includeUnrotatedPoint(x1 + dx, y1 + dy)
            includeUnrotatedPoint(x0 + ax, y0 + ay)
            includeUnrotatedPoint(x1 + ax, y1 + ay)

            if (!minRx.isFinite() || !minRy.isFinite() || !maxRx.isFinite() || !maxRy.isFinite()) {
                return null
            }

            val clampedLeft = minRx.coerceIn(0f, renderedW)
            val clampedTop = minRy.coerceIn(0f, renderedH)
            val clampedRight = maxRx.coerceIn(0f, renderedW)
            val clampedBottom = maxRy.coerceIn(0f, renderedH)

            if (clampedRight <= clampedLeft || clampedBottom <= clampedTop) {
                return null
            }

            val startR = toRenderedPoint(x0, y0, rotation, unrotatedW, unrotatedH)
            val endR = toRenderedPoint(x1, y1, rotation, unrotatedW, unrotatedH)
            val isVerticalInRendered = abs(endR.second - startR.second) > abs(endR.first - startR.first)

            return GlyphBox(
                leftRatio = (clampedLeft / renderedW).coerceIn(0f, 1f),
                topRatio = (clampedTop / renderedH).coerceIn(0f, 1f),
                rightRatio = (clampedRight / renderedW).coerceIn(0f, 1f),
                bottomRatio = (clampedBottom / renderedH).coerceIn(0f, 1f),
                leftPt = clampedLeft,
                topPt = clampedTop,
                rightPt = clampedRight,
                bottomPt = clampedBottom,
                isVerticalInRendered = isVerticalInRendered
            )
        }

        private fun toRenderedPoint(
            px: Float,
            py: Float,
            rotation: Int,
            unrotatedW: Float,
            unrotatedH: Float
        ): Pair<Float, Float> = when (rotation) {
            90 -> py to px
            180 -> (unrotatedW - px) to py
            270 -> (unrotatedH - py) to (unrotatedW - px)
            else -> px to (unrotatedH - py)
        }

        internal fun mergeGlyphBoxesByLine(glyphs: List<GlyphBox>): List<NormalizedRect> {
            if (glyphs.isEmpty()) return emptyList()

            val result = mutableListOf<NormalizedRect>()
            var acc: LineAccumulator? = null

            for (glyph in glyphs) {
                val currentAcc = acc
                if (currentAcc == null) {
                    acc = LineAccumulator.from(glyph)
                } else if (currentAcc.canMerge(glyph)) {
                    currentAcc.merge(glyph)
                } else {
                    result.add(currentAcc.toNormalizedRect())
                    acc = LineAccumulator.from(glyph)
                }
            }
            acc?.let { result.add(it.toNormalizedRect()) }
            return result
        }
    }

    internal data class GlyphBox(
        val leftRatio: Float,
        val topRatio: Float,
        val rightRatio: Float,
        val bottomRatio: Float,
        val leftPt: Float,
        val topPt: Float,
        val rightPt: Float,
        val bottomPt: Float,
        val isVerticalInRendered: Boolean
    )

    private class LineAccumulator(
        var leftRatio: Float,
        var topRatio: Float,
        var rightRatio: Float,
        var bottomRatio: Float,
        var minAlongPt: Float,
        var maxAlongPt: Float,
        var perpCenterSumPt: Float,
        var glyphCount: Int,
        var maxThicknessPt: Float,
        val isVerticalInRendered: Boolean
    ) {
        fun canMerge(glyph: GlyphBox): Boolean {
            if (glyph.isVerticalInRendered != isVerticalInRendered) return false

            val currThickness = if (isVerticalInRendered) {
                glyph.rightPt - glyph.leftPt
            } else {
                glyph.bottomPt - glyph.topPt
            }
            val currPerpCenter = if (isVerticalInRendered) {
                (glyph.leftPt + glyph.rightPt) / 2f
            } else {
                (glyph.topPt + glyph.bottomPt) / 2f
            }
            val avgPerpCenter = perpCenterSumPt / glyphCount
            val effectiveThickness = maxOf(maxThicknessPt, currThickness, 1f)

            if (abs(currPerpCenter - avgPerpCenter) > effectiveThickness * 0.65f) {
                return false
            }

            val currMinAlong = if (isVerticalInRendered) glyph.topPt else glyph.leftPt
            val currMaxAlong = if (isVerticalInRendered) glyph.bottomPt else glyph.rightPt
            val gap = maxOf(0f, currMinAlong - maxAlongPt, minAlongPt - currMaxAlong)

            return gap <= effectiveThickness * 4f
        }

        fun merge(glyph: GlyphBox) {
            leftRatio = minOf(leftRatio, glyph.leftRatio)
            topRatio = minOf(topRatio, glyph.topRatio)
            rightRatio = maxOf(rightRatio, glyph.rightRatio)
            bottomRatio = maxOf(bottomRatio, glyph.bottomRatio)

            val currMinAlong = if (isVerticalInRendered) glyph.topPt else glyph.leftPt
            val currMaxAlong = if (isVerticalInRendered) glyph.bottomPt else glyph.rightPt
            minAlongPt = minOf(minAlongPt, currMinAlong)
            maxAlongPt = maxOf(maxAlongPt, currMaxAlong)

            val currThickness = if (isVerticalInRendered) {
                glyph.rightPt - glyph.leftPt
            } else {
                glyph.bottomPt - glyph.topPt
            }
            val currPerpCenter = if (isVerticalInRendered) {
                (glyph.leftPt + glyph.rightPt) / 2f
            } else {
                (glyph.topPt + glyph.bottomPt) / 2f
            }
            perpCenterSumPt += currPerpCenter
            glyphCount++
            maxThicknessPt = maxOf(maxThicknessPt, currThickness)
        }

        fun toNormalizedRect(): NormalizedRect = NormalizedRect(
            leftRatio = leftRatio,
            topRatio = topRatio,
            rightRatio = rightRatio,
            bottomRatio = bottomRatio
        )

        companion object {
            fun from(glyph: GlyphBox): LineAccumulator {
                val thickness = if (glyph.isVerticalInRendered) {
                    glyph.rightPt - glyph.leftPt
                } else {
                    glyph.bottomPt - glyph.topPt
                }
                val perpCenter = if (glyph.isVerticalInRendered) {
                    (glyph.leftPt + glyph.rightPt) / 2f
                } else {
                    (glyph.topPt + glyph.bottomPt) / 2f
                }
                val minAlong = if (glyph.isVerticalInRendered) glyph.topPt else glyph.leftPt
                val maxAlong = if (glyph.isVerticalInRendered) glyph.bottomPt else glyph.rightPt

                return LineAccumulator(
                    leftRatio = glyph.leftRatio,
                    topRatio = glyph.topRatio,
                    rightRatio = glyph.rightRatio,
                    bottomRatio = glyph.bottomRatio,
                    minAlongPt = minAlong,
                    maxAlongPt = maxAlong,
                    perpCenterSumPt = perpCenter,
                    glyphCount = 1,
                    maxThicknessPt = thickness,
                    isVerticalInRendered = glyph.isVerticalInRendered
                )
            }
        }
    }
}

