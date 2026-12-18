package com.example.pdfwala.data.storage

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ScannedPdfFilenameHelper {

    private const val MAX_BASE_LENGTH = 80
    private val INVALID_CHARS_REGEX = Regex("""[\\/:*?"<>|\u0000-\u001F\u007F]""")
    private val MULTIPLE_SPACES_REGEX = Regex("""\s+""")

    fun generateDefaultFilename(timestampMillis: Long = System.currentTimeMillis()): String {
        val formatter = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
        return "Scan_${formatter.format(Date(timestampMillis))}.pdf"
    }

    fun sanitizeFilename(
        rawName: String?,
        fallbackTimestampMillis: Long = System.currentTimeMillis()
    ): String {
        val lastSegment = rawName
            ?.substringAfterLast('/')
            ?.substringAfterLast('\\')
            ?.trim()
            .orEmpty()

        val withoutPdfExtension = if (lastSegment.endsWith(".pdf", ignoreCase = true)) {
            lastSegment.dropLast(4)
        } else {
            lastSegment
        }

        val cleanedBase = withoutPdfExtension
            .replace("..", "_")
            .replace(INVALID_CHARS_REGEX, "_")
            .replace(MULTIPLE_SPACES_REGEX, " ")
            .trim { it == '.' || it.isWhitespace() || it == '_' }
            .take(MAX_BASE_LENGTH)
            .trim { it == '.' || it.isWhitespace() }

        val safeBase = cleanedBase.ifBlank {
            val defaultName = generateDefaultFilename(fallbackTimestampMillis)
            defaultName.removeSuffix(".pdf")
        }

        return "$safeBase.pdf"
    }

    fun resolveUniqueFilename(
        desiredFilename: String,
        exists: (String) -> Boolean
    ): String {
        val sanitized = sanitizeFilename(desiredFilename)
        if (!exists(sanitized)) {
            return sanitized
        }

        val baseName = sanitized.removeSuffix(".pdf")
        for (index in 1..10_000) {
            val candidate = "$baseName ($index).pdf"
            if (!exists(candidate)) {
                return candidate
            }
        }

        return "${baseName}_${System.currentTimeMillis()}.pdf"
    }
}
