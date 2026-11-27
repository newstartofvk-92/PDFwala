package com.example.pdfwala.data.reader

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.LoadParams
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.annotation.RequiresApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.concurrent.Executors

class PdfRenderEngine(
    private val bitmapCache: PdfBitmapCache = PdfBitmapCache()
) {
    private val pdfDispatcher = Executors.newSingleThreadExecutor().asCoroutineDispatcher()

    private var activeUri: String? = null
    private var activeRenderer: PdfRenderer? = null
    @Volatile private var isDestroyed = false

    val isDocumentLoaded: Boolean
        get() = activeRenderer != null && !isDestroyed

    val pageCount: Int
        get() = if (!isDestroyed) activeRenderer?.pageCount ?: 0 else 0

    val destroyed: Boolean
        get() = isDestroyed

    suspend fun openDocument(
        context: Context,
        documentUri: String,
        password: String? = null
    ): RenderResult {
        if (isDestroyed) {
            return RenderResult.Error(IllegalStateException("PdfRenderEngine has been destroyed"))
        }

        return try {
            withContext(pdfDispatcher) {
                if (isDestroyed) {
                    return@withContext RenderResult.Error(IllegalStateException("PdfRenderEngine has been destroyed"))
                }

                if (activeUri == documentUri && activeRenderer != null) {
                    return@withContext RenderResult.Success(
                        bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888),
                        pageIndex = 0,
                        width = 1,
                        height = 1
                    )
                }

                closeDocumentInternal()

                val uri = Uri.parse(documentUri)
                val pfd = context.contentResolver.openFileDescriptor(uri, "r")
                    ?: return@withContext RenderResult.Error(IOException("Cannot open FileDescriptor for $documentUri"))

                val renderer = try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM && password != null) {
                        openPdfRendererApi35(pfd, password)
                    } else {
                        PdfRenderer(pfd)
                    }
                } catch (_: SecurityException) {
                    pfd.close()
                    return@withContext if (Build.VERSION.SDK_INT >= 30) {
                        RenderResult.PasswordRequired
                    } else {
                        RenderResult.UnsupportedPasswordProtected
                    }
                } catch (e: Exception) {
                    pfd.close()
                    return@withContext RenderResult.Error(e)
                }

                activeUri = documentUri
                activeRenderer = renderer

                RenderResult.Success(
                    bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888),
                    pageIndex = 0,
                    width = 1,
                    height = 1
                )
            }
        } catch (e: CancellationException) {
            RenderResult.Error(e)
        } catch (e: Exception) {
            RenderResult.Error(e)
        }
    }

    @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
    private fun openPdfRendererApi35(
        pfd: ParcelFileDescriptor,
        password: String
    ): PdfRenderer {
        val params = LoadParams.Builder()
            .setPassword(password)
            .build()

        return PdfRenderer(pfd, params)
    }

    suspend fun getPageDimensions(pageIndex: Int): Pair<Int, Int>? {
        if (isDestroyed) return null

        return try {
            withContext(pdfDispatcher) {
                if (isDestroyed) return@withContext null
                val renderer = activeRenderer ?: return@withContext null
                if (pageIndex !in 0 until renderer.pageCount) return@withContext null

                try {
                    val page = renderer.openPage(pageIndex)
                    val dimensions = Pair(page.width, page.height)
                    page.close()
                    dimensions
                } catch (_: Exception) {
                    null
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun renderPage(
        documentUri: String,
        pageIndex: Int,
        targetWidth: Int,
        targetHeight: Int
    ): RenderResult {
        if (isDestroyed) {
            return RenderResult.Error(IllegalStateException("PdfRenderEngine has been destroyed"))
        }

        return try {
            withContext(pdfDispatcher) {
                currentCoroutineContext().ensureActive()

                if (isDestroyed) {
                    return@withContext RenderResult.Error(IllegalStateException("PdfRenderEngine has been destroyed"))
                }

                if (activeUri != documentUri || activeRenderer == null) {
                    return@withContext RenderResult.Error(IllegalStateException("Document not loaded: $documentUri"))
                }

                val renderer = activeRenderer!!
                if (pageIndex !in 0 until renderer.pageCount) {
                    return@withContext RenderResult.Error(IllegalArgumentException("Invalid page index: $pageIndex (Total: ${renderer.pageCount})"))
                }

                if (targetWidth <= 0 || targetHeight <= 0) {
                    return@withContext RenderResult.Error(IllegalArgumentException("Invalid target dimensions: ${targetWidth}x${targetHeight}"))
                }

                val cacheKey = PdfCacheKey(documentUri, pageIndex, targetWidth, targetHeight)
                val cachedBitmap = bitmapCache.get(cacheKey)
                if (cachedBitmap != null && !cachedBitmap.isRecycled) {
                    return@withContext RenderResult.Success(cachedBitmap, pageIndex, targetWidth, targetHeight)
                }

                try {
                    currentCoroutineContext().ensureActive()
                    val page = renderer.openPage(pageIndex)
                    val bitmap = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    page.close()

                    bitmapCache.put(cacheKey, bitmap)

                    RenderResult.Success(bitmap, pageIndex, targetWidth, targetHeight)
                } catch (e: Exception) {
                    RenderResult.Error(e)
                }
            }
        } catch (e: CancellationException) {
            RenderResult.Error(e)
        } catch (e: Exception) {
            RenderResult.Error(e)
        }
    }

    suspend fun closeDocument() {
        if (isDestroyed) return
        try {
            withContext(pdfDispatcher) {
                if (!isDestroyed) {
                    closeDocumentInternal()
                }
            }
        } catch (_: Exception) {}
    }

    suspend fun destroy() {
        if (isDestroyed) return
        try {
            withContext(pdfDispatcher) {
                if (!isDestroyed) {
                    closeDocumentInternal()
                    isDestroyed = true
                }
            }
        } catch (_: Exception) {
            isDestroyed = true
        } finally {
            isDestroyed = true
            pdfDispatcher.close()
        }
    }

    private fun closeDocumentInternal() {
        val uri = activeUri
        if (uri != null) {
            bitmapCache.removeForDocument(uri)
        }
        try {
            activeRenderer?.close()
        } catch (_: Exception) {}
        activeRenderer = null
        activeUri = null
    }
}
