package com.example.pdfwala.data.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScannedPdfFilenameHelperTest {

    @Test
    fun generateDefaultFilename_matchesExpectedPattern() {
        val filename = ScannedPdfFilenameHelper.generateDefaultFilename(1_765_862_700_000L)
        assertTrue(filename.startsWith("Scan_"))
        assertTrue(filename.endsWith(".pdf"))
        assertEquals(24, filename.length)
    }

    @Test
    fun sanitizeFilename_stripsPathTraversalAndUnsafeCharacters() {
        val sanitized = ScannedPdfFilenameHelper.sanitizeFilename("../../dir/my:scan*file?.pdf")
        assertFalse(sanitized.contains(".."))
        assertFalse(sanitized.contains("/"))
        assertFalse(sanitized.contains(":"))
        assertFalse(sanitized.contains("*"))
        assertFalse(sanitized.contains("?"))
        assertEquals("my_scan_file.pdf", sanitized)
    }

    @Test
    fun sanitizeFilename_appendsPdfExtensionWithoutDuplication() {
        assertEquals("Receipt.pdf", ScannedPdfFilenameHelper.sanitizeFilename("Receipt"))
        assertEquals("Receipt.pdf", ScannedPdfFilenameHelper.sanitizeFilename("Receipt.PDF"))
    }

    @Test
    fun sanitizeFilename_blankOrDotsOnly_fallsBackToGeneratedName() {
        val sanitizedBlank = ScannedPdfFilenameHelper.sanitizeFilename("   ")
        val sanitizedDots = ScannedPdfFilenameHelper.sanitizeFilename("....pdf")
        assertTrue(sanitizedBlank.startsWith("Scan_"))
        assertTrue(sanitizedBlank.endsWith(".pdf"))
        assertTrue(sanitizedDots.startsWith("Scan_"))
        assertTrue(sanitizedDots.endsWith(".pdf"))
    }

    @Test
    fun sanitizeFilename_clampsLongNamesAndPreservesExtension() {
        val longName = "a".repeat(150) + ".pdf"
        val sanitized = ScannedPdfFilenameHelper.sanitizeFilename(longName)
        assertEquals(84, sanitized.length)
        assertTrue(sanitized.endsWith(".pdf"))
    }

    @Test
    fun resolveUniqueFilename_appendsCounterForDuplicates() {
        val existing = setOf(
            "Scan_20261216_100000.pdf",
            "Scan_20261216_100000 (1).pdf"
        )
        val resolved = ScannedPdfFilenameHelper.resolveUniqueFilename("Scan_20261216_100000.pdf") {
            it in existing
        }
        assertEquals("Scan_20261216_100000 (2).pdf", resolved)
    }
}
