package com.example.pdfwala.data.reader

import android.graphics.Bitmap
import androidx.collection.LruCache

class PdfBitmapCache(
    maxSizeKb: Int = defaultMaxCacheSizeKb()
) {
    private val cache = object : LruCache<PdfCacheKey, Bitmap>(maxSizeKb) {
        override fun sizeOf(key: PdfCacheKey, bitmap: Bitmap): Int {
            return bitmap.byteCount / 1024
        }
    }

    fun get(key: PdfCacheKey): Bitmap? {
        val bitmap = cache.get(key)
        return if (bitmap != null && !bitmap.isRecycled) {
            bitmap
        } else {
            if (bitmap != null && bitmap.isRecycled) {
                cache.remove(key)
            }
            null
        }
    }

    fun put(key: PdfCacheKey, bitmap: Bitmap) {
        if (!bitmap.isRecycled) {
            cache.put(key, bitmap)
        }
    }

    fun removeForDocument(documentUri: String) {
        val keysToRemove = cache.snapshot().keys.filter { it.documentUri == documentUri }
        for (key in keysToRemove) {
            cache.remove(key)
        }
    }

    fun clear() {
        cache.evictAll()
    }

    fun sizeKb(): Int = cache.size()

    companion object {
        fun defaultMaxCacheSizeKb(): Int {
            val maxMemoryKb = (Runtime.getRuntime().maxMemory() / 1024).toInt()
            return (maxMemoryKb / 4).coerceAtLeast(1024 * 16)
        }
    }
}
