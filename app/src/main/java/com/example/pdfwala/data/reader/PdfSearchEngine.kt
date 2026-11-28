package com.example.pdfwala.data.reader

import android.content.Context
import android.os.ParcelFileDescriptor
import androidx.core.net.toUri
import com.example.pdfwala.domain.model.PdfSearchMatch
import com.example.pdfwala.domain.model.PdfSearchResult
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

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

                val totalPages = pdDocument.numberOfPages
                val matches = mutableListOf<PdfSearchMatch>()
                var globalMatchCounter = 0

                val stripper = PDFTextStripper().apply {
                    sortByPosition = true
                }

                for (pageIndex in 0 until totalPages) {
                    currentCoroutineContext().ensureActive()

                    stripper.startPage = pageIndex + 1
                    stripper.endPage = pageIndex + 1

                    val pageText = try {
                        stripper.getText(pdDocument) ?: ""
                    } catch (_: Exception) {
                        ""
                    }

                    if (pageText.isNotBlank()) {
                        var matchIndexInPage = 0
                        var searchStartOffset = 0

                        while (searchStartOffset < pageText.length) {
                            currentCoroutineContext().ensureActive()
                            val foundIndex = pageText.indexOf(query, searchStartOffset, ignoreCase = true)
                            if (foundIndex < 0) break

                            globalMatchCounter++
                            val endOffset = foundIndex + query.length

                            matches.add(
                                PdfSearchMatch(
                                    pageIndex = pageIndex,
                                    matchIndexInPage = matchIndexInPage,
                                    globalMatchIndex = globalMatchCounter,
                                    startOffset = foundIndex,
                                    endOffset = endOffset,
                                    bounds = emptyList()
                                )
                            )

                            matchIndexInPage++
                            searchStartOffset = endOffset
                        }
                    }
                }

                PdfSearchResult(
                    query = query,
                    totalMatches = matches.size,
                    matches = matches,
                    currentMatchIndex = if (matches.isNotEmpty()) 1 else 0
                )
            } catch (_: Exception) {
                PdfSearchResult(query, 0, emptyList(), 0)
            } finally {
                try { pdDocument?.close() } catch (_: Exception) {}
                try { inputStream.close() } catch (_: Exception) {}
            }
        }
    }
}
