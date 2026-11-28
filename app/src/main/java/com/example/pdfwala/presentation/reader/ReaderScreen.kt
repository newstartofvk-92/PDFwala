package com.example.pdfwala.presentation.reader

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.pdfwala.data.reader.RenderResult
import com.example.pdfwala.presentation.common.PDFwalaButton
import com.example.pdfwala.presentation.common.PDFwalaEmptyState
import com.example.pdfwala.presentation.common.PDFwalaTopBar
import com.example.pdfwala.presentation.common.ZoomableBox

@Composable
fun ReaderScreen(
    viewModel: ReaderViewModel,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    Scaffold(
        modifier = modifier,
        topBar = {
            PDFwalaTopBar(
                title = when (val state = uiState) {
                    is ReaderUiState.Ready -> state.document.filename
                    else -> "PDF Reader"
                },
                navigationIcon = {
                    IconButton(onClick = {
                        viewModel.closeReader()
                        onNavigateBack()
                    }) {
                        Text(
                            text = "←",
                            style = MaterialTheme.typography.titleLarge
                        )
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
            when (val state = uiState) {
                is ReaderUiState.Idle, is ReaderUiState.Loading -> {
                    CircularProgressIndicator(
                        modifier = Modifier.align(Alignment.Center)
                    )
                }
                is ReaderUiState.PasswordRequired -> {
                    PasswordDialog(
                        onPasswordSubmitted = { password ->
                            viewModel.openDocument(context, state.documentUri, password)
                        },
                        onDismiss = {
                            viewModel.closeReader()
                            onNavigateBack()
                        }
                    )
                }
                is ReaderUiState.Error -> {
                    PDFwalaEmptyState(
                        title = "Cannot Open PDF",
                        message = state.message,
                        actionButton = {
                            PDFwalaButton(onClick = {
                                viewModel.closeReader()
                                onNavigateBack()
                            }) {
                                Text("Go Back")
                            }
                        },
                        modifier = Modifier.align(Alignment.Center)
                    )
                }
                is ReaderUiState.Ready -> {
                    ReaderContent(
                        viewModel = viewModel,
                        state = state,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}

@Composable
private fun ReaderContent(
    viewModel: ReaderViewModel,
    state: ReaderUiState.Ready,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = (state.initialPage - 1).coerceIn(0, state.totalPages - 1)
    )

    LaunchedEffect(listState) {
        snapshotFlow { listState.firstVisibleItemIndex }
            .collect { firstIndex ->
                viewModel.onPageVisible(firstIndex + 1)
            }
    }

    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val targetWidthPx = with(density) { configuration.screenWidthDp.dp.roundToPx() }
    val targetHeightPx = with(density) { (configuration.screenWidthDp.dp * 1.414f).roundToPx() }

    Box(modifier = modifier) {
        ZoomableBox(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(
                    count = state.totalPages,
                    key = { pageIndex -> "page_${state.document.uri}_${pageIndex + 1}" }
                ) { pageIndex ->
                    val pageNumber = pageIndex + 1
                    PdfPageItem(
                        pageNumber = pageNumber,
                        targetWidthPx = targetWidthPx,
                        targetHeightPx = targetHeightPx,
                        onRenderPage = { width, height ->
                            viewModel.renderPage(pageNumber, width, height)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp)
                    )
                }
            }
        }

        PageIndicatorOverlay(
            currentPage = state.currentPage,
            totalPages = state.totalPages,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 16.dp)
        )
    }
}

@Composable
private fun PdfPageItem(
    pageNumber: Int,
    targetWidthPx: Int,
    targetHeightPx: Int,
    onRenderPage: suspend (Int, Int) -> RenderResult,
    modifier: Modifier = Modifier
) {
    val renderResult by produceState<RenderResult?>(initialValue = null, key1 = pageNumber) {
        value = onRenderPage(targetWidthPx, targetHeightPx)
    }

    val defaultHeightDp = (targetHeightPx / LocalDensity.current.density).dp

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(defaultHeightDp)
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        when (val result = renderResult) {
            is RenderResult.Success -> {
                Image(
                    bitmap = result.bitmap.asImageBitmap(),
                    contentDescription = "PDF Page $pageNumber",
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier.fillMaxSize()
                )
            }
            is RenderResult.Error -> {
                Text(
                    text = "Failed to render page $pageNumber",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
            else -> {
                CircularProgressIndicator(
                    strokeWidth = 2.dp,
                    modifier = Modifier
                        .width(32.dp)
                        .height(32.dp)
                )
            }
        }
    }
}

@Composable
private fun PasswordDialog(
    onPasswordSubmitted: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var password by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Password Required") },
        text = {
            Column {
                Text("This PDF document is password protected. Enter password to view:")
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    singleLine = true,
                    placeholder = { Text("Password") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onPasswordSubmitted(password) },
                enabled = password.isNotBlank()
            ) {
                Text("Open")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
