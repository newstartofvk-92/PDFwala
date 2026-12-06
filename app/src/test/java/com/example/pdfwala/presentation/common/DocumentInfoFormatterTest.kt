package com.example.pdfwala.presentation.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class DocumentInfoFormatterTest {

    @Test
    fun formatFilename_handlesBlankAndValidValues() {
        assertEquals("Unavailable", DocumentInfoFormatter.formatFilename(null))
        assertEquals("Unavailable", DocumentInfoFormatter.formatFilename("   "))
        assertEquals("Magazine.pdf", DocumentInfoFormatter.formatFilename(" Magazine.pdf "))
    }

    @Test
    fun formatFileSize_formatsUnitsAndHandlesZeroOrNegative() {
        assertEquals("Unavailable", DocumentInfoFormatter.formatFileSize(0L))
        assertEquals("Unavailable", DocumentInfoFormatter.formatFileSize(-50L))
        assertEquals("512 B", DocumentInfoFormatter.formatFileSize(512L, Locale.US))
        assertEquals("2.0 KB", DocumentInfoFormatter.formatFileSize(2048L, Locale.US))
        assertEquals("1.5 MB", DocumentInfoFormatter.formatFileSize(1_572_864L, Locale.US))
    }

    @Test
    fun formatPageCount_handlesNullZeroSingularPlural() {
        assertEquals("Unavailable", DocumentInfoFormatter.formatPageCount(null))
        assertEquals("Unavailable", DocumentInfoFormatter.formatPageCount(0))
        assertEquals("1 page", DocumentInfoFormatter.formatPageCount(1))
        assertEquals("321 pages", DocumentInfoFormatter.formatPageCount(321))
    }

    @Test
    fun formatDates_handleMissingAndValidTimestamps() {
        assertEquals("Unavailable", DocumentInfoFormatter.formatDateAdded(0L, Locale.US))
        assertEquals("Never opened", DocumentInfoFormatter.formatLastOpened(0L, Locale.US))

        val addedFormatted = DocumentInfoFormatter.formatDateAdded(1_765_000_000_000L, Locale.US)
        val openedFormatted = DocumentInfoFormatter.formatLastOpened(1_765_000_000_000L, Locale.US)
        assertTrue(addedFormatted != "Unavailable" && addedFormatted.isNotBlank())
        assertTrue(openedFormatted != "Never opened" && openedFormatted.isNotBlank())
    }

    @Test
    fun formatLastReadPage_handlesUnopenedOpenedAndPageCount() {
        assertEquals(
            "Not opened yet",
            DocumentInfoFormatter.formatLastReadPage(
                lastReadingPage = 1,
                pageCount = 120,
                lastOpenedTimestamp = 0L
            )
        )
        assertEquals(
            "Page 45 of 120",
            DocumentInfoFormatter.formatLastReadPage(
                lastReadingPage = 45,
                pageCount = 120,
                lastOpenedTimestamp = 1000L
            )
        )
        assertEquals(
            "Page 12 of 12",
            DocumentInfoFormatter.formatLastReadPage(
                lastReadingPage = 99,
                pageCount = 12,
                lastOpenedTimestamp = 1000L
            )
        )
        assertEquals(
            "Page 7",
            DocumentInfoFormatter.formatLastReadPage(
                lastReadingPage = 7,
                pageCount = null,
                lastOpenedTimestamp = 1000L
            )
        )
    }
}
