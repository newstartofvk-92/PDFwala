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
import androidx.compose.runtime.rememberCoroutineScope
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
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.abs

@Composable
fun ReaderScreen(
    viewModel: ReaderViewModel,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val searchState by viewModel.searchState.collectAsStateWithLifecycle()
    val isBookmarked by viewModel.isCurrentPageBookmarked.collectAsStateWithLifecycle()
    val showBookmarksSheet by viewModel.showBookmarksSheet.collectAsStateWithLifecycle()
    val documentBookmarks by viewModel.documentBookmarks.collectAsStateWithLifecycle()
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
                            IconButton(onClick = viewModel::toggleCurrentPageBookmark) {
                                Text(
                                    text = if (isBookmarked) "🔖" else "📑",
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                            IconButton(onClick = viewModel::toggleBookmarksSheet) {
                                Text(
                                    text = "📋",
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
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
                        showBookmarksSheet = showBookmarksSheet,
                        documentBookmarks = documentBookmarks,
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
    showBookmarksSheet: Boolean,
    documentBookmarks: List<com.example.pdfwala.domain.model.PdfBookmark>,
    modifier: Modifier = Modifier
) {
    val coroutineScope = rememberCoroutineScope()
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

        if (showBookmarksSheet) {
            PdfBookmarkListSheet(
                bookmarks = documentBookmarks,
                onBookmarkSelected = { bookmark ->
                    viewModel.dismissBookmarksSheet()
                    val targetIndex = (bookmark.pageNumber - 1).coerceIn(0, (state.totalPages - 1).coerceAtLeast(0))
                    coroutineScope.launch {
                        listState.scrollToItem(targetIndex)
                    }
                },
                onRemoveBookmark = { bookmark ->
                    viewModel.removeBookmark(bookmark)
                },
                onDismiss = viewModel::dismissBookmarksSheet
            )
        }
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
