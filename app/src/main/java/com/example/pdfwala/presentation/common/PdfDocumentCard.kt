package com.example.pdfwala.presentation.common

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.pdfwala.domain.model.PdfDocument
import com.example.pdfwala.presentation.theme.spacing
import java.text.DateFormat
import java.util.Date

@Composable
fun PdfDocumentCard(
    document: PdfDocument,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onInfoClick: (() -> Unit)? = null
) {
    PDFwalaCard(
        modifier = modifier.fillMaxWidth(),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = MaterialTheme.spacing.medium,
                    top = MaterialTheme.spacing.medium,
                    bottom = MaterialTheme.spacing.medium,
                    end = if (onInfoClick != null) MaterialTheme.spacing.extraSmall else MaterialTheme.spacing.medium
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "PDF",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(end = MaterialTheme.spacing.medium)
            )

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = document.filename,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(2.dp))

                Row {
                    Text(
                        text = DocumentInfoFormatter.formatFileSize(document.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (document.lastOpenedTimestamp > 0L) {
                        Spacer(modifier = Modifier.width(MaterialTheme.spacing.small))
                        Text(
                            text = "Opened: ${formatDate(document.lastOpenedTimestamp)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (document.lastReadingPage > 1) {
                        Spacer(modifier = Modifier.width(MaterialTheme.spacing.small))
                        Text(
                            text = "Page ${document.lastReadingPage}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            if (onInfoClick != null) {
                val iconTint = MaterialTheme.colorScheme.onSurfaceVariant
                IconButton(
                    onClick = onInfoClick,
                    modifier = Modifier.semantics {
                        contentDescription = "Document info for ${document.filename}"
                    }
                ) {
                    Canvas(modifier = Modifier.size(20.dp)) {
                        val strokeWidth = 1.75.dp.toPx()
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val radius = (size.minDimension - strokeWidth) / 2f
                        drawCircle(
                            color = iconTint,
                            radius = radius,
                            center = center,
                            style = Stroke(width = strokeWidth)
                        )
                        drawCircle(
                            color = iconTint,
                            radius = strokeWidth * 0.6f,
                            center = Offset(center.x, center.y - radius * 0.36f)
                        )
                        drawLine(
                            color = iconTint,
                            start = Offset(center.x, center.y - radius * 0.05f),
                            end = Offset(center.x, center.y + radius * 0.48f),
                            strokeWidth = strokeWidth,
                            cap = StrokeCap.Round
                        )
                    }
                }
            }
        }
    }
}

private fun formatDate(timestamp: Long): String {
    return DateFormat.getDateInstance(DateFormat.SHORT).format(Date(timestamp))
}
