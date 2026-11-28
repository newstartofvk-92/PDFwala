package com.example.pdfwala.data.reader

import android.content.Context
import android.os.ParcelFileDescriptor
import androidx.core.net.toUri
import com.example.pdfwala.domain.model.NormalizedRect
import com.example.pdfwala.domain.model.PdfPageSelection
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

interface PdfTextSelectionEngine {
    suspend fun hitTestWord(
        context: Context,
        documentUri: String,
        pageIndex: Int,
        xRatio: Float,
        yRatio: Float,
        password: String? = null
    ): PdfPageSelection?

    suspend fun selectRange(
        context: Context,
        documentUri: String,
        pageIndex: Int,
        startOffset: Int,
        endOffset: Int,
        password: String? = null
    ): PdfPageSelection?
}

class PdfBoxTextSelectionEngine : PdfTextSelectionEngine {

    private val selectionMutex = Mutex()

    override suspend fun hitTestWord(
        context: Context,
        documentUri: String,
        pageIndex: Int,
        xRatio: Float,
        yRatio: Float,
        password: String?
    ): PdfPageSelection? = withContext(Dispatchers.IO) {
        selectionMutex.withLock {
            PDFBoxResourceLoader.init(context.applicationContext)

            val uri = documentUri.toUri()
            val pfd = try {
                context.contentResolver.openFileDescriptor(uri, "r")
            } catch (_: Exception) {
                null
            } ?: return@withContext null

            val inputStream = ParcelFileDescriptor.AutoCloseInputStream(pfd)
            var pdDocument: PDDocument? = null

            try {
                pdDocument = if (password != null) {
                    PDDocument.load(inputStream, password, MemoryUsageSetting.setupTempFileOnly())
                } else {
                    PDDocument.load(inputStream, MemoryUsageSetting.setupTempFileOnly())
                }

                val totalPages = pdDocument.numberOfPages
                if (pageIndex !in 0 until totalPages) return@withContext null

                val pdPage = pdDocument.getPage(pageIndex)
                val cropBox = pdPage.cropBox
                val cropWidth = cropBox.width
                val cropHeight = cropBox.height

                if (cropWidth <= 0f || cropHeight <= 0f) return@withContext null

                val targetX = xRatio * cropWidth
                val targetY = yRatio * cropHeight

                val stripper = SelectionMappedTextStripper().apply {
                    sortByPosition = true
                    startPage = pageIndex + 1
                    endPage = pageIndex + 1
                }

                currentCoroutineContext().ensureActive()
                stripper.getText(pdDocument)

                val text = stripper.pageText.toString()
                val glyphMap = stripper.glyphMap

                if (text.isBlank() || glyphMap.isEmpty()) return@withContext null

                var closestOffset = -1
                var minDistance = Float.MAX_VALUE

                for (i in glyphMap.indices) {
                    val tp = glyphMap[i] ?: continue
                    val dx = abs(tp.xDirAdj - targetX)
                    val dy = abs(tp.yDirAdj - targetY)
                    val dist = dx + dy
                    if (dist < minDistance) {
                        minDistance = dist
                        closestOffset = i
                    }
                }

                if (closestOffset < 0 || closestOffset >= text.length) return@withContext null

                var start = closestOffset
                while (start > 0 && isWordPart(text[start - 1])) {
                    start--
                }

                var end = closestOffset
                while (end < text.length && isWordPart(text[end])) {
                    end++
                }

                if (start >= end) return@withContext null

                val selectedText = text.substring(start, end).trim()
                if (selectedText.isBlank()) return@withContext null

                val isStandardUnrotatedPage = pdPage.rotation == 0 && cropBox.lowerLeftX == 0f && cropBox.lowerLeftY == 0f
                val bounds = if (isStandardUnrotatedPage) {
                    calculateSelectionBounds(glyphMap, start, end, cropWidth, cropHeight)
                } else {
                    emptyList()
                }

                PdfPageSelection(
                    pageIndex = pageIndex,
                    startCharacterIndex = start,
                    endCharacterIndex = end,
                    selectedText = selectedText,
                    selectionBounds = bounds
                )
            } catch (_: Exception) {
                null
            } finally {
                try { pdDocument?.close() } catch (_: Exception) {}
                try { inputStream.close() } catch (_: Exception) {}
            }
        }
    }

    override suspend fun selectRange(
        context: Context,
        documentUri: String,
        pageIndex: Int,
        startOffset: Int,
        endOffset: Int,
        password: String?
    ): PdfPageSelection? = withContext(Dispatchers.IO) {
        selectionMutex.withLock {
            PDFBoxResourceLoader.init(context.applicationContext)

            val uri = documentUri.toUri()
            val pfd = try {
                context.contentResolver.openFileDescriptor(uri, "r")
            } catch (_: Exception) {
                null
            } ?: return@withContext null

            val inputStream = ParcelFileDescriptor.AutoCloseInputStream(pfd)
            var pdDocument: PDDocument? = null

            try {
                pdDocument = if (password != null) {
                    PDDocument.load(inputStream, password, MemoryUsageSetting.setupTempFileOnly())
                } else {
                    PDDocument.load(inputStream, MemoryUsageSetting.setupTempFileOnly())
                }

                val totalPages = pdDocument.numberOfPages
                if (pageIndex !in 0 until totalPages) return@withContext null

                val pdPage = pdDocument.getPage(pageIndex)
                val cropBox = pdPage.cropBox
                val cropWidth = cropBox.width
                val cropHeight = cropBox.height

                if (cropWidth <= 0f || cropHeight <= 0f) return@withContext null

                val stripper = SelectionMappedTextStripper().apply {
                    sortByPosition = true
                    startPage = pageIndex + 1
                    endPage = pageIndex + 1
                }

                currentCoroutineContext().ensureActive()
                stripper.getText(pdDocument)

                val text = stripper.pageText.toString()
                val glyphMap = stripper.glyphMap
                if (text.isBlank()) return@withContext null

                val validStart = startOffset.coerceIn(0, text.length)
                val validEnd = endOffset.coerceIn(validStart, text.length)

                if (validStart >= validEnd) return@withContext null

                val selectedText = text.substring(validStart, validEnd)

                val isStandardUnrotatedPage = pdPage.rotation == 0 && cropBox.lowerLeftX == 0f && cropBox.lowerLeftY == 0f
                val bounds = if (isStandardUnrotatedPage && glyphMap.isNotEmpty()) {
                    calculateSelectionBounds(glyphMap, validStart, validEnd, cropWidth, cropHeight)
                } else {
                    emptyList()
                }

                PdfPageSelection(
                    pageIndex = pageIndex,
                    startCharacterIndex = validStart,
                    endCharacterIndex = validEnd,
                    selectedText = selectedText,
                    selectionBounds = bounds
                )
            } catch (_: Exception) {
                null
            } finally {
                try { pdDocument?.close() } catch (_: Exception) {}
                try { inputStream.close() } catch (_: Exception) {}
            }
        }
    }

    private fun calculateSelectionBounds(
        glyphMap: List<TextPosition?>,
        start: Int,
        end: Int,
        cropWidth: Float,
        cropHeight: Float
    ): List<NormalizedRect> {
        val rangeGlyphs = mutableListOf<TextPosition>()
        val boundedEnd = min(end, glyphMap.size)
        for (i in start until boundedEnd) {
            val tp = glyphMap.getOrNull(i) ?: continue
            rangeGlyphs.add(tp)
        }

        if (rangeGlyphs.isEmpty()) return emptyList()

        // Group glyphs by line Y coordinate (~2pt line tolerance)
        val lineGroups = rangeGlyphs.groupBy { (it.yDirAdj / 2f).toInt() }
        val boundsList = mutableListOf<NormalizedRect>()

        for ((_, lineGlyphs) in lineGroups) {
            var minX = Float.MAX_VALUE
            var maxX = Float.MIN_VALUE
            var minY = Float.MAX_VALUE
            var maxY = Float.MIN_VALUE

            for (tp in lineGlyphs) {
                val left = tp.xDirAdj
                val right = tp.xDirAdj + tp.widthDirAdj
                val top = tp.yDirAdj - tp.heightDir
                val bottom = tp.yDirAdj

                minX = min(minX, left)
                maxX = max(maxX, right)
                minY = min(minY, top)
                maxY = max(maxY, bottom)
            }

            if (minX < maxX && minY < maxY) {
                boundsList.add(
                    NormalizedRect(
                        leftRatio = (minX / cropWidth).coerceIn(0f, 1f),
                        topRatio = (minY / cropHeight).coerceIn(0f, 1f),
                        rightRatio = (maxX / cropWidth).coerceIn(0f, 1f),
                        bottomRatio = (maxY / cropHeight).coerceIn(0f, 1f)
                    )
                )
            }
        }

        return boundsList
    }

    private fun isWordPart(c: Char): Boolean {
        return c.isLetterOrDigit() || c == '\'' || c == '’' || c == '_'
    }

    private class SelectionMappedTextStripper : PDFTextStripper() {
        val pageText = StringBuilder()
        val glyphMap = mutableListOf<TextPosition?>()

        override fun writeString(text: String, textPositionsList: List<TextPosition>) {
            var tpIndex = 0
            var textOffset = 0

            while (textOffset < text.length && tpIndex < textPositionsList.size) {
                val tp = textPositionsList[tpIndex]
                val glyphUnicode = tp.unicode ?: ""
                val glyphLen = glyphUnicode.length

                if (glyphLen > 0 && text.regionMatches(textOffset, glyphUnicode, 0, glyphLen, ignoreCase = false)) {
                    repeat(glyphLen) {
                        pageText.append(text[textOffset + it])
                        glyphMap.add(tp)
                    }
                    textOffset += glyphLen
                    tpIndex++
                } else {
                    pageText.append(text[textOffset])
                    glyphMap.add(null)
                    textOffset++
                }
            }

            while (textOffset < text.length) {
                pageText.append(text[textOffset])
                glyphMap.add(null)
                textOffset++
            }
        }

        override fun writeWordSeparator() {
            pageText.append(" ")
            glyphMap.add(null)
        }

        override fun writeLineSeparator() {
            pageText.append("\n")
            glyphMap.add(null)
        }
    }
}
