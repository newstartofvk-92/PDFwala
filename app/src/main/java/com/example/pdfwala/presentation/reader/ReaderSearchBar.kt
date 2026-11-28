package com.example.pdfwala.presentation.reader

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp

@Composable
fun ReaderSearchBar(
    query: String,
    onQueryChanged: (String) -> Unit,
    onNextMatch: () -> Unit,
    onPrevMatch: () -> Unit,
    onCloseSearch: () -> Unit,
    currentMatchIndex: Int,
    totalMatches: Int,
    isSearching: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChanged,
                placeholder = { Text("Search text in PDF...") },
                singleLine = true,
                modifier = Modifier.weight(1f),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onNextMatch() }),
                trailingIcon = {
                    if (query.isNotBlank()) {
                        Text(
                            text = if (isSearching) "..." else if (totalMatches > 0) "$currentMatchIndex of $totalMatches" else "0 found",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(end = 8.dp)
                        )
                    }
                }
            )

            if (totalMatches > 0) {
                IconButton(onClick = onPrevMatch) {
                    Text("<", style = MaterialTheme.typography.titleMedium)
                }
                IconButton(onClick = onNextMatch) {
                    Text(">", style = MaterialTheme.typography.titleMedium)
                }
            }

            IconButton(onClick = onCloseSearch) {
                Text("✕", style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}
