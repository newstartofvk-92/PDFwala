package com.example.pdfwala.presentation.reader

import android.graphics.Matrix as AndroidMatrix
import android.graphics.RadialGradient as AndroidRadialGradient
import android.graphics.Shader as AndroidShader
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.pdf.ExperimentalPdfApi
import androidx.pdf.PdfDocument as AndroidXPdfDocument
import androidx.pdf.compose.PdfViewer
import androidx.pdf.compose.PdfViewerState
import androidx.pdf.compose.rememberPdfViewerState
import com.example.pdfwala.domain.model.PdfBookmark
import com.example.pdfwala.presentation.common.PDFwalaButton
import com.example.pdfwala.presentation.common.PDFwalaEmptyState
import com.example.pdfwala.presentation.common.PDFwalaTopBar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt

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
                        isIncorrectPassword = state.isIncorrectPassword,
                        onPasswordSubmitted = { password ->
                            viewModel.openDocument(context, state.documentUri, password, forceReload = true)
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
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                if (!state.documentUri.isNullOrBlank()) {
                                    OutlinedButton(onClick = {
                                        viewModel.openDocument(
                                            context = context,
                                            documentUri = state.documentUri,
                                            forceReload = true
                                        )
                                    }) {
                                        Text("Retry")
                                    }
                                }
                                PDFwalaButton(onClick = {
                                    viewModel.closeReader()
                                    onNavigateBack()
                                }) {
                                    Text("Go Back")
                                }
                            }
                        },
                        modifier = Modifier.align(Alignment.Center)
                    )
                }
                is ReaderUiState.Ready -> {
                    key(state.sessionId) {
                        AndroidXReaderContent(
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
}

private const val RESTORATION_SETTLE_TIMEOUT_MS = 5000L

private data class RestorationWaitSnapshot(
    val isUserInteracting: Boolean,
    val isTargetVisible: Boolean,
    val activePage: Int?,
    val firstVisiblePage: Int,
    val firstVisibleOffset: Offset
)

@OptIn(ExperimentalPdfApi::class, ExperimentalCoroutinesApi::class)
@Composable
private fun AndroidXReaderContent(
    viewModel: ReaderViewModel,
    state: ReaderUiState.Ready,
    searchState: ReaderSearchState,
    showBookmarksSheet: Boolean,
    documentBookmarks: List<PdfBookmark>,
    modifier: Modifier = Modifier
) {
    val coroutineScope = rememberCoroutineScope()
    val viewerState = rememberPdfViewerState()
    var viewportSize by remember(state.sessionId) { mutableStateOf(IntSize.Zero) }
    var localFirstContentLoaded by remember(state.sessionId) { mutableStateOf(false) }
    val pageDimensions = remember(state.sessionId) { mutableStateMapOf<Int, AndroidXPdfDocument.PageInfo>() }
    val isViewportReady = viewportSize.height > 0

    fun resolveActivePage(): Int? {
        val vpHeight = viewportSize.height.toFloat()
        val vpWidth = viewportSize.width.toFloat()
        val firstPage = viewerState.firstVisiblePage
        val visibleCount = viewerState.visiblePagesCount
        val firstOffset = viewerState.firstVisiblePageOffset
        val zoom = viewerState.zoom
        @Suppress("UNUSED_VARIABLE")
        val observedOffset = firstOffset
        if (vpHeight <= 0f || visibleCount <= 0 || state.totalPages <= 0) {
            return null
        }

        val visibleBounds = (firstPage until (firstPage + visibleCount)).mapNotNull { pageIndex ->
            val offset = viewerState.getVisiblePageOffset(pageIndex) ?: return@mapNotNull null
            val pageInfo = pageDimensions[pageIndex] ?: return@mapNotNull null
            VisiblePageBounds(
                pageIndex = pageIndex,
                leftPx = offset.x,
                topPx = offset.y,
                rightPx = offset.x + pageInfo.width * zoom,
                bottomPx = offset.y + pageInfo.height * zoom
            )
        }

        if (visibleBounds.size == visibleCount) {
            return ActivePageCalculator.calculateActivePage(
                viewportHeightPx = vpHeight,
                visiblePages = visibleBounds,
                totalPages = state.totalPages
            )
        }

        if (vpWidth > 0f) {
            val centerPoint = viewerState.visibleOffsetToPdfPoint(
                Offset(vpWidth / 2f, vpHeight / 2f)
            )
            if (centerPoint != null) {
                return (centerPoint.pageNum + 1).coerceIn(1, state.totalPages)
            }
        }
        return null
    }

    DisposableEffect(state.sessionId) {
        viewModel.onSessionUiAttached(state.sessionId)
        onDispose {
            viewModel.onSessionUiReleased(state.sessionId)
        }
    }

    LaunchedEffect(state.sessionId) {
        val maxPage = (state.totalPages - 1).coerceAtLeast(0)
        val targetIndex = (state.initialPage - 1).coerceIn(0, maxPage)
        val start = (targetIndex - 1).coerceIn(0, maxPage)
        val end = (targetIndex + 1).coerceIn(0, maxPage)
        val missing = (start..end).filter { it !in pageDimensions }
        if (missing.isNotEmpty()) {
            try {
                state.pdfDocument.getPageInfos(missing.first()..missing.last()).forEach { info ->
                    pageDimensions[info.pageNum] = info
                }
            } catch (_: CancellationException) {
                currentCoroutineContext().ensureActive()
            } catch (_: Exception) {
            }
        }
    }

    LaunchedEffect(state.sessionId, viewerState.firstVisiblePage, viewerState.visiblePagesCount) {
        val maxPage = (state.totalPages - 1).coerceAtLeast(0)
        val start = (viewerState.firstVisiblePage - 1).coerceIn(0, maxPage)
        val end = (viewerState.firstVisiblePage + viewerState.visiblePagesCount).coerceIn(0, maxPage)
        val missing = (start..end).filter { it !in pageDimensions }
        if (missing.isNotEmpty()) {
            try {
                state.pdfDocument.getPageInfos(missing.first()..missing.last()).forEach { info ->
                    pageDimensions[info.pageNum] = info
                }
            } catch (_: CancellationException) {
                currentCoroutineContext().ensureActive()
            } catch (_: Exception) {
            }
        }
    }

    LaunchedEffect(state.sessionId, localFirstContentLoaded, state.initialRestorationCompleted, isViewportReady) {
        if (!isViewportReady || !localFirstContentLoaded || state.initialRestorationCompleted) {
            return@LaunchedEffect
        }
        InitialRestorationCoordinator.restoreIfNeeded(
            sessionId = state.sessionId,
            targetPageNumber = state.initialPage,
            totalPages = state.totalPages,
            firstContentLoaded = localFirstContentLoaded,
            alreadyRestored = state.initialRestorationCompleted,
            scrollToPage = { targetIndex ->
                viewerState.scrollToPage(targetIndex)
            },
            awaitSettled = { targetIndex, targetPageNumber ->
                withTimeoutOrNull(RESTORATION_SETTLE_TIMEOUT_MS) {
                    snapshotFlow {
                        val firstVisible = viewerState.firstVisiblePage
                        val visibleCount = viewerState.visiblePagesCount
                        val isTargetVisible =
                            targetIndex in firstVisible until (firstVisible + visibleCount) &&
                                viewerState.getVisiblePageOffset(targetIndex) != null
                        RestorationWaitSnapshot(
                            isUserInteracting =
                                viewerState.gestureState == PdfViewerState.GESTURE_STATE_INTERACTING,
                            isTargetVisible = isTargetVisible,
                            activePage = resolveActivePage(),
                            firstVisiblePage = firstVisible,
                            firstVisibleOffset = viewerState.firstVisiblePageOffset
                        )
                    }
                        .distinctUntilChanged()
                        .transformLatest { snap ->
                            when {
                                snap.isUserInteracting -> emit(Unit)
                                snap.isTargetVisible && snap.activePage == targetPageNumber -> {
                                    delay(80L)
                                    emit(Unit)
                                }
                                snap.isTargetVisible && snap.activePage != null -> {
                                    delay(300L)
                                    emit(Unit)
                                }
                            }
                        }
                        .first()
                }
            },
            onRestorationCompleted = { completedSessionId ->
                viewModel.onInitialRestorationCompleted(completedSessionId)
            }
        )
    }

    LaunchedEffect(state.sessionId, localFirstContentLoaded, state.initialRestorationCompleted) {
        if (!localFirstContentLoaded || !state.initialRestorationCompleted) return@LaunchedEffect
        snapshotFlow { resolveActivePage() }
            .filterNotNull()
            .distinctUntilChanged()
            .collect { pageNumber ->
                viewModel.onPageVisible(pageNumber, state.sessionId)
            }
    }

    LaunchedEffect(state.sessionId, searchState.searchResult?.currentMatchIndex) {
        val result = searchState.searchResult
        if (result != null && result.matches.isNotEmpty() && result.currentMatchIndex in 1..result.totalMatches) {
            val targetMatch = result.matches[result.currentMatchIndex - 1]
            if (localFirstContentLoaded) {
                viewModel.onInitialRestorationCompleted(state.sessionId)
            }
            viewerState.scrollToPage(targetMatch.pageIndex.coerceIn(0, (state.totalPages - 1).coerceAtLeast(0)))
        }
    }

    Box(modifier = modifier) {
        PdfViewer(
            pdfDocument = state.pdfDocument,
            state = viewerState,
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { viewportSize = it },
            isFormFillingEnabled = false,
            isImageSelectionEnabled = false,
            ocrProvider = null,
            onFirstContentLoad = {
                localFirstContentLoaded = true
                viewModel.onFirstContentLoaded(state.sessionId)
            }
        )

        ActivePageHighlightOverlay(
            viewerState = viewerState,
            pageDimensions = pageDimensions,
            viewportHeightPx = viewportSize.height.toFloat(),
            totalPages = state.totalPages,
            enabled = localFirstContentLoaded && state.initialRestorationCompleted,
            modifier = Modifier.fillMaxSize()
        )

        if (!state.firstContentLoaded) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
            )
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
                    if (localFirstContentLoaded) {
                        viewModel.onInitialRestorationCompleted(state.sessionId)
                    }
                    val targetIndex = (bookmark.pageNumber - 1).coerceIn(0, (state.totalPages - 1).coerceAtLeast(0))
                    coroutineScope.launch {
                        viewerState.scrollToPage(targetIndex)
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

private const val HIGHLIGHT_FADE_DURATION_MS = 220

private data class TintShaderCacheKey(
    val widthPx: Int,
    val heightPx: Int,
    val isDarkSurface: Boolean
)

@OptIn(ExperimentalPdfApi::class)
private fun collectVisiblePageBounds(
    viewerState: PdfViewerState,
    pageDimensions: Map<Int, AndroidXPdfDocument.PageInfo>
): List<VisiblePageBounds> {
    val firstPage = viewerState.firstVisiblePage
    val visibleCount = viewerState.visiblePagesCount
    @Suppress("UNUSED_VARIABLE")
    val observedOffset = viewerState.firstVisiblePageOffset
    val zoom = viewerState.zoom
    if (visibleCount <= 0) return emptyList()

    val bounds = (firstPage until (firstPage + visibleCount)).mapNotNull { pageIndex ->
        val offset = viewerState.getVisiblePageOffset(pageIndex) ?: return@mapNotNull null
        val pageInfo = pageDimensions[pageIndex] ?: return@mapNotNull null
        VisiblePageBounds(
            pageIndex = pageIndex,
            leftPx = offset.x,
            topPx = offset.y,
            rightPx = offset.x + pageInfo.width * zoom,
            bottomPx = offset.y + pageInfo.height * zoom
        )
    }
    return if (bounds.size == visibleCount) bounds else emptyList()
}

private fun buildEllipticalFadeBrush(
    widthPx: Float,
    heightPx: Float,
    style: PageHighlightStyle
): ShaderBrush {
    val centerTint = Color(style.tintColorArgb).copy(alpha = style.tintCenterAlpha).toArgb()
    val midTint = Color(style.tintColorArgb).copy(alpha = style.tintMidAlpha).toArgb()
    val edgeTint = Color(style.tintColorArgb).copy(alpha = style.tintEdgeAlpha).toArgb()
    val safeWidth = widthPx.coerceAtLeast(1f)
    val safeHeight = heightPx.coerceAtLeast(1f)
    val centerX = safeWidth / 2f
    val centerY = safeHeight / 2f
    val baseRadius = (safeWidth * 0.54f).coerceAtLeast(1f)
    val gradient = AndroidRadialGradient(
        centerX,
        centerY,
        baseRadius,
        intArrayOf(centerTint, midTint, edgeTint),
        floatArrayOf(0f, 0.62f, 1f),
        AndroidShader.TileMode.CLAMP
    )
    val matrix = AndroidMatrix().apply {
        setScale(1f, safeHeight / safeWidth, centerX, centerY)
    }
    gradient.setLocalMatrix(matrix)
    return ShaderBrush(gradient)
}

@OptIn(ExperimentalPdfApi::class)
@Composable
private fun ActivePageHighlightOverlay(
    viewerState: PdfViewerState,
    pageDimensions: Map<Int, AndroidXPdfDocument.PageInfo>,
    viewportHeightPx: Float,
    totalPages: Int,
    enabled: Boolean,
    modifier: Modifier = Modifier
) {
    if (!enabled || viewportHeightPx <= 0f || totalPages <= 0) return

    val isDarkSurface = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val highlightStyle = remember(isDarkSurface) {
        ActivePageCalculator.resolveHighlightStyle(isDarkSurface)
    }
    val borderBaseColor = remember(highlightStyle) {
        Color(highlightStyle.borderColorArgb)
    }
    val pageAlphas = remember(viewerState) {
        mutableStateMapOf<Int, Animatable<Float, AnimationVector1D>>()
    }
    val transitionJobs = remember(viewerState) { mutableMapOf<Int, Job>() }
    val tintBrushCache = remember {
        object : LinkedHashMap<TintShaderCacheKey, ShaderBrush>(8, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<TintShaderCacheKey, ShaderBrush>?): Boolean =
                size > 4
        }
    }

    LaunchedEffect(enabled, viewerState, viewportHeightPx) {
        try {
            snapshotFlow {
                val visibleBounds = collectVisiblePageBounds(viewerState, pageDimensions)
                ActivePageCalculator.findActivePageBounds(
                    viewportHeightPx = viewportHeightPx,
                    visiblePages = visibleBounds
                )?.pageIndex
            }
                .distinctUntilChanged()
                .collect { activePageIndex ->
                    val transitionSpec = tween<Float>(
                        durationMillis = HIGHLIGHT_FADE_DURATION_MS,
                        easing = FastOutSlowInEasing
                    )

                    val outgoingPages = pageAlphas.keys.filter { it != activePageIndex }
                    for (outgoingPage in outgoingPages) {
                        val animatable = pageAlphas[outgoingPage] ?: continue
                        transitionJobs.remove(outgoingPage)?.cancel()
                        transitionJobs[outgoingPage] = launch {
                            try {
                                animatable.animateTo(0f, animationSpec = transitionSpec)
                            } finally {
                                if (animatable.value <= 0.005f) {
                                    pageAlphas.remove(outgoingPage)
                                }
                                transitionJobs.remove(outgoingPage)
                            }
                        }
                    }

                    if (activePageIndex != null) {
                        transitionJobs.remove(activePageIndex)?.cancel()
                        val animatable = pageAlphas.getOrPut(activePageIndex) { Animatable(0f) }
                        transitionJobs[activePageIndex] = launch {
                            try {
                                animatable.animateTo(1f, animationSpec = transitionSpec)
                            } finally {
                                transitionJobs.remove(activePageIndex)
                            }
                        }
                    }
                }
        } finally {
            transitionJobs.values.forEach { it.cancel() }
            transitionJobs.clear()
            pageAlphas.clear()
        }
    }

    Canvas(modifier = modifier.clipToBounds()) {
        val visibleBounds = collectVisiblePageBounds(viewerState, pageDimensions)
        if (visibleBounds.isEmpty() || pageAlphas.isEmpty()) return@Canvas

        val strokePx = 2.dp.toPx()
        val opacitiesSnapshot = HashMap<Int, Float>(pageAlphas.size)
        for ((pageIndex, animatable) in pageAlphas) {
            opacitiesSnapshot[pageIndex] = animatable.value
        }

        val renderItems = ActivePageCalculator.buildHighlightRenderItems(
            visiblePages = visibleBounds,
            pageOpacities = opacitiesSnapshot,
            strokeWidthPx = strokePx
        )
        if (renderItems.isEmpty()) return@Canvas

        val cornerRadiusPx = 6.dp.toPx()
        val cornerRadius = CornerRadius(cornerRadiusPx, cornerRadiusPx)

        for (item in renderItems) {
            val rect = item.borderRect
            val cacheKey = TintShaderCacheKey(
                widthPx = rect.widthPx.roundToInt().coerceAtLeast(1),
                heightPx = rect.heightPx.roundToInt().coerceAtLeast(1),
                isDarkSurface = isDarkSurface
            )
            val tintBrush = tintBrushCache.getOrPut(cacheKey) {
                buildEllipticalFadeBrush(
                    widthPx = rect.widthPx,
                    heightPx = rect.heightPx,
                    style = highlightStyle
                )
            }
            val pageSize = Size(rect.widthPx, rect.heightPx)
            withTransform({
                translate(left = rect.leftPx, top = rect.topPx)
            }) {
                drawRoundRect(
                    brush = tintBrush,
                    topLeft = Offset.Zero,
                    size = pageSize,
                    cornerRadius = cornerRadius,
                    alpha = item.opacity
                )
                drawRoundRect(
                    color = borderBaseColor.copy(alpha = highlightStyle.borderAlpha * item.opacity),
                    topLeft = Offset.Zero,
                    size = pageSize,
                    cornerRadius = cornerRadius,
                    style = Stroke(width = strokePx)
                )
            }
        }
    }
}

@Composable
private fun PasswordDialog(
    isIncorrectPassword: Boolean,
    onPasswordSubmitted: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var password by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Password Required") },
        text = {
            Column {
                Text(
                    if (isIncorrectPassword) {
                        "Incorrect password. Please enter the PDF password to view:"
                    } else {
                        "This PDF document is password protected. Enter password to view:"
                    }
                )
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
