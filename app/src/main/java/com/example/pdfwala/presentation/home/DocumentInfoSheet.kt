package com.example.pdfwala.presentation.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.pdfwala.domain.model.PdfDocument
import com.example.pdfwala.presentation.common.DocumentInfoFormatter
import com.example.pdfwala.presentation.common.PDFwalaButton
import com.example.pdfwala.presentation.theme.spacing

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentInfoSheet(
    document: PdfDocument,
    onOpenDocument: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onShareDocument: (() -> Unit)? = null
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = MaterialTheme.spacing.default, vertical = MaterialTheme.spacing.small)
        ) {
            Text(
                text = "Document Information",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.primary
            )

            Spacer(modifier = Modifier.height(MaterialTheme.spacing.medium))

            DocumentInfoRow(
                label = "Filename",
                value = DocumentInfoFormatter.formatFilename(document.filename)
            )
            DocumentInfoRow(
                label = "File size",
                value = DocumentInfoFormatter.formatFileSize(document.size)
            )
            DocumentInfoRow(
                label = "Total pages",
                value = DocumentInfoFormatter.formatPageCount(document.pageCount)
            )
            DocumentInfoRow(
                label = "Date added",
                value = DocumentInfoFormatter.formatDateAdded(document.dateAdded)
            )
            DocumentInfoRow(
                label = "Last opened",
                value = DocumentInfoFormatter.formatLastOpened(document.lastOpenedTimestamp)
            )
            DocumentInfoRow(
                label = "Last-read page",
                value = DocumentInfoFormatter.formatLastReadPage(
                    lastReadingPage = document.lastReadingPage,
                    pageCount = document.pageCount,
                    lastOpenedTimestamp = document.lastOpenedTimestamp
                ),
                showDivider = false
            )

            Spacer(modifier = Modifier.height(MaterialTheme.spacing.medium))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onDismiss) {
                    Text("Close")
                }
                if (onShareDocument != null) {
                    OutlinedButton(
                        onClick = onShareDocument,
                        modifier = Modifier.padding(start = MaterialTheme.spacing.small)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Share,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Share")
                    }
                }
                PDFwalaButton(
                    onClick = onOpenDocument,
                    modifier = Modifier.padding(start = MaterialTheme.spacing.small)
                ) {
                    Text("Open")
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun DocumentInfoRow(
    label: String,
    value: String,
    showDivider: Boolean = true
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = MaterialTheme.spacing.small)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
    if (showDivider) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
    }
}
