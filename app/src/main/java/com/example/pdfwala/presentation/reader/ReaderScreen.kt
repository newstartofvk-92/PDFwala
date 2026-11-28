package com.example.pdfwala.presentation.reader

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.pdfwala.data.reader.RenderResult
import com.example.pdfwala.domain.model.PdfPageSelection
import com.example.pdfwala.presentation.common.PDFwalaButton
import com.example.pdfwala.presentation.common.PDFwalaEmptyState
import com.example.pdfwala.presentation.common.PDFwalaTopBar
import com.example.pdfwala.presentation.common.ZoomableBox
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.abs

@Composable
fun ReaderScreen(
    viewModel: ReaderViewModel,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val searchState by viewModel.searchState.collectAsStateWithLifecycle()
    val selectionState by viewModel.selectionState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    Scaffold(
        modifier = modifier,
        topBar = {
            if (searchState.isSearchActive) {
                ReaderSearchBar(
                    query = searchState.query,
                    onQueryChanged = { query ->
                        viewModel.onSearchQueryChanged(context, query)
                    },
                    onNextMatch = viewModel::onNextMatchClick,
                    onPrevMatch = viewModel::onPrevMatchClick,
                    onCloseSearch = viewModel::onClearSearchClick,
                    currentMatchIndex = searchState.searchResult?.currentMatchIndex ?: 0,
                    totalMatches = searchState.searchResult?.totalMatches ?: 0,
                    isSearching = searchState.isSearching
                )
            } else {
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
                    },
                    actions = {
                        if (uiState is ReaderUiState.Ready) {
                            IconButton(onClick = viewModel::toggleSearch) {
                                Text(
                                    text = "🔍",
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                        }
                    }
                )
            }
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
                        searchState = searchState,
                        selectionState = selectionState,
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
    searchState: ReaderSearchState,
    selectionState: ReaderSelectionState,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = (state.initialPage - 1).coerceIn(0, state.totalPages - 1)
    )

    LaunchedEffect(listState) {
        snapshotFlow {
            val layoutInfo = listState.layoutInfo
            val visibleItems = layoutInfo.visibleItemsInfo
            if (visibleItems.isEmpty()) {
                listState.firstVisibleItemIndex + 1
            } else {
                val viewportCenter = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2
                val centerItem = visibleItems.firstOrNull { item ->
                    viewportCenter in item.offset..(item.offset + item.size)
                } ?: visibleItems.minByOrNull { item ->
                    val itemCenter = item.offset + item.size / 2
                    abs(itemCenter - viewportCenter)
                }
                if (centerItem != null) centerItem.index + 1 else listState.firstVisibleItemIndex + 1
            }
        }
            .distinctUntilChanged()
            .collect { pageNumber ->
                viewModel.onPageVisible(pageNumber)
            }
    }

    LaunchedEffect(searchState.searchResult?.currentMatchIndex) {
        val result = searchState.searchResult
        if (result != null && result.matches.isNotEmpty() && result.currentMatchIndex in 1..result.totalMatches) {
            val targetMatch = result.matches[result.currentMatchIndex - 1]
            listState.scrollToItem(targetMatch.pageIndex)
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
                        pageIndex = pageIndex,
                        pageNumber = pageNumber,
                        targetWidthPx = targetWidthPx,
                        targetHeightPx = targetHeightPx,
                        selection = if (selectionState.activeSelection?.pageIndex == pageIndex) selectionState.activeSelection else null,
                        onRenderPage = { width, height ->
                            viewModel.renderPage(pageNumber, width, height)
                        },
                        onWordLongPress = { pIndex, xRatio, yRatio ->
                            viewModel.onWordLongPress(context, pIndex, xRatio, yRatio)
                        },
                        onTapOutside = viewModel::onDismissSelection,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp)
                    )
                }
            }
        }

        if (selectionState.showCopyToolbar && selectionState.activeSelection != null) {
            ContextualCopyToolbar(
                onCopy = { viewModel.onCopyClick(context) },
                onSelectAll = { viewModel.onSelectAllClick(context) },
                onDismiss = viewModel::onDismissSelection,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 16.dp)
            )
        }

        val feedbackMsg = selectionState.copyFeedbackMessage
        if (feedbackMsg != null) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color.Black.copy(alpha = 0.8f),
                contentColor = Color.White,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 64.dp)
            ) {
                Text(
                    text = feedbackMsg,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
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
    pageIndex: Int,
    pageNumber: Int,
    targetWidthPx: Int,
    targetHeightPx: Int,
    selection: PdfPageSelection?,
    onRenderPage: suspend (Int, Int) -> RenderResult,
    onWordLongPress: (Int, Float, Float) -> Unit,
    onTapOutside: () -> Unit,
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
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .pointerInput(pageIndex) {
                detectTapGestures(
                    onLongPress = { touchOffset ->
                        val xRatio = (touchOffset.x / size.width.toFloat()).coerceIn(0f, 1f)
                        val yRatio = (touchOffset.y / size.height.toFloat()).coerceIn(0f, 1f)
                        onWordLongPress(pageIndex, xRatio, yRatio)
                    },
                    onTap = {
                        onTapOutside()
                    }
                )
            },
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

                if (selection != null && selection.selectionBounds.isNotEmpty()) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val canvasW = size.width
                        val canvasH = size.height
                        val highlightColor = Color.Yellow.copy(alpha = 0.35f)

                        for (rect in selection.selectionBounds) {
                            val left = rect.leftRatio * canvasW
                            val top = rect.topRatio * canvasH
                            val right = rect.rightRatio * canvasW
                            val bottom = rect.bottomRatio * canvasH

                            drawRect(
                                color = highlightColor,
                                topLeft = Offset(left, top),
                                size = Size(right - left, bottom - top)
                            )
                        }
                    }
                }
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
