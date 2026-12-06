package com.example.pdfwala.presentation.reader

import android.graphics.Bitmap
import android.graphics.PointF
import android.graphics.Rect
import android.net.Uri
import android.util.Size
import android.util.SparseArray
import androidx.pdf.PdfDocument
import androidx.pdf.PdfFeature
import androidx.pdf.RenderParams
import androidx.pdf.annotation.content.KeyedPdfAnnotation
import androidx.pdf.annotation.content.KeyedPdfObject
import androidx.pdf.annotation.content.PdfObject
import androidx.pdf.content.PageMatchBounds
import androidx.pdf.content.PageSelection
import androidx.pdf.content.SelectionBoundary
import androidx.pdf.models.FormWidgetInfo
import java.util.concurrent.Executor

@OptIn(androidx.pdf.ExperimentalPdfApi::class)
@Suppress("RestrictedApi")
class FakeAndroidXPdfDocument(
    override val uri: Uri = Uri.EMPTY,
    override val pageCount: Int = 100,
    override val linearizationStatus: Int = PdfDocument.LINEARIZATION_STATUS_UNKNOWN,
    override val renderParams: RenderParams = RenderParams(RenderParams.RENDER_MODE_FOR_DISPLAY),
    override val formType: Int = PdfDocument.PDF_FORM_TYPE_NONE
) : PdfDocument {

    var isClosed: Boolean = false
        private set

    var closeCount: Int = 0
        private set

    override suspend fun getPageInfo(pageNumber: Int): PdfDocument.PageInfo =
        PdfDocument.PageInfo(pageNumber, 1000, 800)

    override suspend fun getPageInfo(pageNumber: Int, pageInfoFlags: Long): PdfDocument.PageInfo =
        PdfDocument.PageInfo(pageNumber, 1000, 800)

    override suspend fun getPageInfos(pageRange: IntRange): List<PdfDocument.PageInfo> =
        pageRange.map { PdfDocument.PageInfo(it, 1000, 800) }

    override suspend fun getPageInfos(pageRange: IntRange, pageInfoFlags: Long): List<PdfDocument.PageInfo> =
        pageRange.map { PdfDocument.PageInfo(it, 1000, 800) }

    override suspend fun searchDocument(
        query: String,
        pageRange: IntRange
    ): SparseArray<List<PageMatchBounds>> = SparseArray()

    override suspend fun getSelectionBounds(
        pageNumber: Int,
        start: PointF,
        stop: PointF
    ): PageSelection? = null

    override suspend fun getSelectionBounds(
        pageNumber: Int,
        start: SelectionBoundary,
        stop: SelectionBoundary
    ): PageSelection? = null

    override suspend fun getSelectAllSelectionBounds(pageNumber: Int): PageSelection? = null

    override suspend fun getPageContent(pageNumber: Int): PdfDocument.PdfPageContent? = null

    override suspend fun getPageLinks(pageNumber: Int): PdfDocument.PdfPageLinks =
        PdfDocument.PdfPageLinks(emptyList(), emptyList())

    override suspend fun getAnnotationsForPage(pageNum: Int): List<KeyedPdfAnnotation> = emptyList()

    override suspend fun getPageObjects(pageNum: Int, types: Long): List<KeyedPdfObject> = emptyList()

    override fun getPageBitmapSource(pageNumber: Int): PdfDocument.BitmapSource =
        object : PdfDocument.BitmapSource {
            override val pageNumber: Int = pageNumber
            override suspend fun getBitmap(scaledPageSizePx: Size, tileRegion: Rect?): Bitmap =
                Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
            override fun close() {}
        }

    override suspend fun getFormWidgetInfos(pageNum: Int, types: Long): List<FormWidgetInfo> = emptyList()

    override suspend fun getTopPageObjectAtPosition(pageNum: Int, point: PointF): PdfObject? = null

    override fun addOnPdfContentInvalidatedListener(
        executor: Executor,
        listener: PdfDocument.OnPdfContentInvalidatedListener
    ) {}

    override fun removeOnPdfContentInvalidatedListener(
        listener: PdfDocument.OnPdfContentInvalidatedListener
    ) {}

    override fun isFeatureSupported(feature: PdfFeature): Boolean = false

    override fun close() {
        isClosed = true
        closeCount++
    }
}
