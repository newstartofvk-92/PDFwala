package com.example.pdfwala.presentation.common

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.example.pdfwala.presentation.theme.spacing

@Composable
fun PDFwalaCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val paddingModifier = modifier.padding(MaterialTheme.spacing.small)
    if (onClick != null) {
        Card(
            onClick = onClick,
            modifier = paddingModifier,
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant
            ),
            content = content
        )
    } else {
        Card(
            modifier = paddingModifier,
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant
            ),
            content = content
        )
    }
}
