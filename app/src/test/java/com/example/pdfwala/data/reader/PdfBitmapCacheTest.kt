package com.example.pdfwala.data.reader

import android.graphics.Bitmap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PdfBitmapCacheTest {

    private lateinit var bitmapCache: PdfBitmapCache

    @Before
    fun setUp() {
        bitmapCache = PdfBitmapCache(maxSizeKb = 100)
    }

    @Test
    fun cacheKeyEqualityAndHashCode() {
        val key1 = PdfCacheKey("doc1", 0, 100, 200)
        val key2 = PdfCacheKey("doc1", 0, 100, 200)
        val key3 = PdfCacheKey("doc1", 1, 100, 200)

        assertEquals(key1, key2)
        assertEquals(key1.hashCode(), key2.hashCode())
        assert(key1 != key3)
    }

    @Test
    fun putAndGetBitmap() {
        val key = PdfCacheKey("doc1", 0, 100, 100)
        val bitmap = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888)

        bitmapCache.put(key, bitmap)
        val retrieved = bitmapCache.get(key)

        assertNotNull(retrieved)
        assertEquals(bitmap, retrieved)
    }

    @Test
    fun removeForDocument_clearsOnlyTargetDocumentBitmaps() {
        val key1 = PdfCacheKey("doc1", 0, 100, 100)
        val key2 = PdfCacheKey("doc2", 0, 100, 100)

        val bitmap1 = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888)
        val bitmap2 = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888)

        bitmapCache.put(key1, bitmap1)
        bitmapCache.put(key2, bitmap2)

        bitmapCache.removeForDocument("doc1")

        assertNull(bitmapCache.get(key1))
        assertNotNull(bitmapCache.get(key2))
    }

    @Test
    fun clear_evictsAllBitmaps() {
        val key1 = PdfCacheKey("doc1", 0, 100, 100)
        val bitmap1 = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888)

        bitmapCache.put(key1, bitmap1)
        bitmapCache.clear()

        assertNull(bitmapCache.get(key1))
        assertEquals(0, bitmapCache.sizeKb())
    }
}
