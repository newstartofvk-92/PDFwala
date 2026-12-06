package com.example.pdfwala.presentation.common

import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ln
import kotlin.math.pow

object DocumentInfoFormatter {

    fun formatFilename(filename: String?): String =
        filename?.trim()?.takeIf { it.isNotEmpty() } ?: "Unavailable"

    fun formatFileSize(bytes: Long, locale: Locale = Locale.getDefault()): String {
        if (bytes <= 0L) return "Unavailable"
        if (bytes < 1024L) return "$bytes B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        val unitIndex = (ln(bytes.toDouble()) / ln(1024.0)).toInt().coerceIn(1, units.lastIndex)
        val value = bytes / 1024.0.pow(unitIndex.toDouble())
        return String.format(locale, "%.1f %s", value, units[unitIndex])
    }

    fun formatPageCount(pageCount: Int?): String = when {
        pageCount == null || pageCount <= 0 -> "Unavailable"
        pageCount == 1 -> "1 page"
        else -> "$pageCount pages"
    }

    fun formatDateAdded(timestamp: Long, locale: Locale = Locale.getDefault()): String {
        if (timestamp <= 0L) return "Unavailable"
        return DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale)
            .format(Date(timestamp))
    }

    fun formatLastOpened(timestamp: Long, locale: Locale = Locale.getDefault()): String {
        if (timestamp <= 0L) return "Never opened"
        return DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale)
            .format(Date(timestamp))
    }

    fun formatLastReadPage(
        lastReadingPage: Int,
        pageCount: Int?,
        lastOpenedTimestamp: Long
    ): String = when {
        lastOpenedTimestamp <= 0L && lastReadingPage <= 1 -> "Not opened yet"
        lastReadingPage <= 0 -> "Unavailable"
        pageCount != null && pageCount > 0 ->
            "Page ${lastReadingPage.coerceIn(1, pageCount)} of $pageCount"
        else -> "Page $lastReadingPage"
    }
}
