package com.example.pdfwala.data.reader

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.util.Matrix
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class PdfBoxSearchEngineTest {

    private lateinit var context: Context
    private lateinit var tempDir: File
    private lateinit var searchEngine: PdfBoxSearchEngine

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        PDFBoxResourceLoader.init(context)
        tempDir = File(context.cacheDir, "search_engine_test_${System.nanoTime()}").apply { mkdirs() }
        searchEngine = PdfBoxSearchEngine()
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    private fun savePdf(name: String, builder: (PDDocument) -> Unit): Uri {
        val file = File(tempDir, name)
        PDDocument().use { doc ->
            builder(doc)
            doc.save(file)
        }
        return Uri.fromFile(file)
    }

    @Test
    fun searchDocument_multipleMatchesOnSamePage_returnsDistinctOrderedNormalizedBounds() = runBlocking {
        val uri = savePdf("repeated_same_page.pdf") { doc ->
            val page = PDPage(PDRectangle.LETTER) // 612 x 792
            doc.addPage(page)
            PDPageContentStream(doc, page).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 14f)
                cs.newLineAtOffset(60f, 700f)
                cs.showText("Kotlin makes Android reliable and Kotlin stays concise.")
                cs.newLineAtOffset(0f, -120f)
                cs.showText("Learning Kotlin on mobile devices.")
                cs.endText()
            }
        }

        val result = searchEngine.searchDocument(context, uri.toString(), "Kotlin")

        assertEquals(3, result.totalMatches)
        assertEquals(1, result.currentMatchIndex)
        assertEquals(3, result.matches.size)

        val match1 = result.matches[0]
        val match2 = result.matches[1]
        val match3 = result.matches[2]

        assertEquals(0, match1.pageIndex)
        assertEquals(1, match1.globalMatchIndex)
        assertEquals(1, match1.bounds.size)
        assertEquals(1, match2.bounds.size)
        assertEquals(1, match3.bounds.size)

        // All normalized ratios must be valid inside [0, 1]
        result.matches.flatMap { it.bounds }.forEach { rect ->
            assertTrue(rect.leftRatio in 0f..1f)
            assertTrue(rect.topRatio in 0f..1f)
            assertTrue(rect.rightRatio in 0f..1f)
            assertTrue(rect.bottomRatio in 0f..1f)
            assertTrue(rect.rightRatio > rect.leftRatio)
            assertTrue(rect.bottomRatio > rect.topRatio)
        }

        // First two matches share roughly the same baseline near top; second is further right
        assertTrue(match2.bounds[0].leftRatio > match1.bounds[0].rightRatio)
        assertTrue(kotlin.math.abs(match1.bounds[0].topRatio - match2.bounds[0].topRatio) < 0.03f)

        // Third match is lower down the page
        assertTrue(match3.bounds[0].topRatio > match1.bounds[0].bottomRatio)
    }

    @Test
    fun searchDocument_multiplePagesAndMixedDimensions_normalizesEachPageAccurately() = runBlocking {
        val uri = savePdf("multi_page_mixed_sizes.pdf") { doc ->
            // Page 0: Portrait 612 x 792, text near top-left
            val page0 = PDPage(PDRectangle.LETTER)
            doc.addPage(page0)
            PDPageContentStream(doc, page0).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 14f)
                cs.newLineAtOffset(50f, 740f)
                cs.showText("Invoice summary first page")
                cs.endText()
            }

            // Page 1: Landscape 842 x 595, text near bottom-right
            val page1 = PDPage(PDRectangle(842f, 595f))
            doc.addPage(page1)
            PDPageContentStream(doc, page1).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 14f)
                cs.newLineAtOffset(620f, 80f)
                cs.showText("Invoice totals second page")
                cs.endText()
            }
        }

        val result = searchEngine.searchDocument(context, uri.toString(), "Invoice")

        assertEquals(2, result.totalMatches)
        assertEquals(0, result.matches[0].pageIndex)
        assertEquals(1, result.matches[1].pageIndex)
        assertEquals(1, result.matches[0].globalMatchIndex)
        assertEquals(2, result.matches[1].globalMatchIndex)

        val p0Rect = result.matches[0].bounds.single()
        val p1Rect = result.matches[1].bounds.single()

        // Page 0 match is near top-left
        assertTrue(p0Rect.leftRatio < 0.25f)
        assertTrue(p0Rect.topRatio < 0.15f)

        // Page 1 match is near bottom-right on wider landscape page (620/842 ≈ 0.736)
        assertTrue(p1Rect.leftRatio > 0.70f)
        assertTrue(p1Rect.topRatio > 0.80f)
    }

    @Test
    fun searchDocument_matchSpanningLineBoundary_splitsIntoSeparateLineRects() = runBlocking {
        val uri = savePdf("multiline_match.pdf") { doc ->
            val page = PDPage(PDRectangle.LETTER)
            doc.addPage(page)
            PDPageContentStream(doc, page).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 12f)
                cs.newLineAtOffset(360f, 700f)
                cs.showText("Please review the annual")
                cs.endText()

                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 12f)
                cs.newLineAtOffset(60f, 680f)
                cs.showText("report before Friday.")
                cs.endText()
            }
        }

        val result = searchEngine.searchDocument(context, uri.toString(), "annual report")

        assertEquals(1, result.totalMatches)
        val bounds = result.matches.single().bounds
        assertEquals("Expected 2 tight per-line rectangles for multi-line match", 2, bounds.size)

        val firstLineRect = bounds[0]
        val secondLineRect = bounds[1]

        // Line 1 ("annual") is near right side; line 2 ("report") wraps back to left margin below line 1
        assertTrue(firstLineRect.leftRatio > 0.55f)
        assertTrue(secondLineRect.leftRatio < 0.20f)
        assertTrue(secondLineRect.topRatio > firstLineRect.bottomRatio)
        assertTrue(firstLineRect.rightRatio - firstLineRect.leftRatio < 0.20f)
        assertTrue(secondLineRect.rightRatio - secondLineRect.leftRatio < 0.20f)
    }

    @Test
    fun searchDocument_rotatedPages_mapsCoordinatesToRenderedOrientation() = runBlocking {
        val uri = savePdf("rotated_pages.pdf") { doc ->
            // Page 0: rotation = 90 CW, unrotated text at bottom-left-ish/top-left unrotated (50, 700) on 612x792
            // On 90 CW rotated page (792x612), unrotated (50, 700) moves to top-right: rx=700/792 (~0.88), ry=50/612 (~0.08)
            val page90 = PDPage(PDRectangle.LETTER).apply { rotation = 90 }
            doc.addPage(page90)
            PDPageContentStream(doc, page90).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 12f)
                cs.newLineAtOffset(50f, 700f)
                cs.showText("RotatedToken")
                cs.endText()
            }

            // Page 1: rotation = 180 CW, unrotated text at (50, 700) on 612x792
            // On 180 rotated page, unrotated top-left moves to bottom-right: rx=(612-50)/612 (~0.92), ry=700/792 (~0.88)
            val page180 = PDPage(PDRectangle.LETTER).apply { rotation = 180 }
            doc.addPage(page180)
            PDPageContentStream(doc, page180).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 12f)
                cs.newLineAtOffset(50f, 700f)
                cs.showText("RotatedToken")
                cs.endText()
            }

            // Page 2: rotation = 270 CW, unrotated text at (50, 700) on 612x792
            // On 270 CW rotated page (792x612), rx=(792-700)/792 (~0.116), ry=(612-50)/612 (~0.918) -> bottom-left
            val page270 = PDPage(PDRectangle.LETTER).apply { rotation = 270 }
            doc.addPage(page270)
            PDPageContentStream(doc, page270).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 12f)
                cs.newLineAtOffset(50f, 700f)
                cs.showText("RotatedToken")
                cs.endText()
            }

            // Page 3: rotation = 90 CW with upright text drawn via rotated text matrix near visual top-left
            val page90Upright = PDPage(PDRectangle.LETTER).apply { rotation = 90 }
            doc.addPage(page90Upright)
            PDPageContentStream(doc, page90Upright).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 14f)
                // In 90 CW view, visual top-left corresponds to unrotated (x=60, y=60) running along +y
                cs.setTextMatrix(Matrix(0f, 1f, -1f, 0f, 60f, 60f))
                cs.showText("RotatedToken")
                cs.endText()
            }
        }

        val result = searchEngine.searchDocument(context, uri.toString(), "RotatedToken")

        assertEquals(4, result.totalMatches)

        val r90 = result.matches[0].bounds.single()
        assertTrue("90deg rect should be near top-right: $r90", r90.leftRatio > 0.70f && r90.topRatio < 0.25f)

        val r180 = result.matches[1].bounds.single()
        assertTrue("180deg rect should be near bottom-right: $r180", r180.leftRatio > 0.65f && r180.topRatio > 0.75f)

        val r270 = result.matches[2].bounds.single()
        assertTrue("270deg rect should be near bottom-left: $r270", r270.rightRatio < 0.30f && r270.topRatio > 0.70f)

        val r90Upright = result.matches[3].bounds.single()
        assertTrue("90deg upright rect should be near top-left: $r90Upright", r90Upright.leftRatio < 0.25f && r90Upright.topRatio < 0.20f)
    }

    @Test
    fun searchDocument_noMatchAndImageOnlyPdf_returnEmptyResult() = runBlocking {
        val textUri = savePdf("no_match.pdf") { doc ->
            val page = PDPage(PDRectangle.LETTER)
            doc.addPage(page)
            PDPageContentStream(doc, page).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 12f)
                cs.newLineAtOffset(72f, 700f)
                cs.showText("Completely unrelated text content.")
                cs.endText()
            }
        }

        val noMatchResult = searchEngine.searchDocument(context, textUri.toString(), "zebra")
        assertEquals(0, noMatchResult.totalMatches)
        assertEquals(0, noMatchResult.currentMatchIndex)
        assertTrue(noMatchResult.matches.isEmpty())

        val imageOnlyUri = savePdf("scanned_image_only.pdf") { doc ->
            val page = PDPage(PDRectangle.LETTER)
            doc.addPage(page)
            val bitmap = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
            val pdImage = LosslessFactory.createFromImage(doc, bitmap)
            PDPageContentStream(doc, page).use { cs ->
                cs.drawImage(pdImage, 50f, 500f, 200f, 200f)
            }
            bitmap.recycle()
        }

        val scannedResult = searchEngine.searchDocument(context, imageOnlyUri.toString(), "anything")
        assertEquals(0, scannedResult.totalMatches)
        assertEquals(0, scannedResult.currentMatchIndex)
        assertTrue(scannedResult.matches.isEmpty())
    }
}
