package com.example.pdfwala.presentation.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.example.pdfwala.presentation.common.PDFwalaEmptyState
import com.example.pdfwala.presentation.common.PDFwalaTopBar

@Composable
fun HomeScreen(
    onNavigateToSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            PDFwalaTopBar(
                title = "PDFwala",
                actions = {
                    TextButton(onClick = onNavigateToSettings) {
                        Text("Settings")
                    }
                }
            )
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            PDFwalaEmptyState(
                title = "Welcome to PDFwala",
                message = "Foundation architecture, theme system, and navigation are successfully initialized.",
                actionButton = {
                    TextButton(onClick = onNavigateToSettings) {
                        Text("Open Settings")
                    }
                }
            )
        }
    }
}
