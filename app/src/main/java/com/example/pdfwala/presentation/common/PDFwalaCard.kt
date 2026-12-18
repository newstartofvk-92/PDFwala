package com.example.pdfwala.presentation.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.pdfwala.presentation.theme.spacing

@Composable
fun PDFwalaCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val paddingModifier = modifier.padding(vertical = MaterialTheme.spacing.extraSmall, horizontal = MaterialTheme.spacing.small)
    val cardColors = CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface
    )
    val cardElevation = CardDefaults.cardElevation(
        defaultElevation = 2.dp,
        pressedElevation = 4.dp
    )
    val cardBorder = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))

    if (onClick != null) {
        Card(
            onClick = onClick,
            modifier = paddingModifier,
            colors = cardColors,
            elevation = cardElevation,
            border = cardBorder,
            shape = MaterialTheme.shapes.medium,
            content = content
        )
    } else {
        Card(
            modifier = paddingModifier,
            colors = cardColors,
            elevation = cardElevation,
            border = cardBorder,
            shape = MaterialTheme.shapes.medium,
            content = content
        )
    }
}
