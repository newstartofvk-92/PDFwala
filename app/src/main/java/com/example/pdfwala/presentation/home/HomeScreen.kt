package com.example.pdfwala.presentation.home

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.example.pdfwala.R
import com.example.pdfwala.presentation.common.PDFwalaButton
import com.example.pdfwala.presentation.common.PDFwalaEmptyState
import com.example.pdfwala.presentation.common.PDFwalaSearchField
import com.example.pdfwala.presentation.common.PDFwalaTopBar
import com.example.pdfwala.presentation.common.PdfDocumentCard
import com.example.pdfwala.presentation.common.PdfFolderCard
import com.example.pdfwala.presentation.common.PdfShareErrorDialog
import com.example.pdfwala.presentation.common.launchPdfShareChooser
import com.example.pdfwala.presentation.theme.spacing
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onNavigateToSettings: () -> Unit,
    onNavigateToReader: (String) -> Unit,
    modifier: Modifier = Modifier,
    onScanDocument: () -> Unit = {},
    isScannerBusy: Boolean = false
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val shareError by viewModel.shareError.collectAsStateWithLifecycle()
    var selectedInfoDocumentUri by rememberSaveable { mutableStateOf<String?>(null) }

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    BackHandler(enabled = drawerState.isOpen) {
        scope.launch { drawerState.close() }
    }

    LaunchedEffect(viewModel, lifecycleOwner, context) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            viewModel.shareLaunchEvents.collect { chooserIntent ->
                val outcome = launchPdfShareChooser(context, chooserIntent)
                viewModel.onShareLaunchOutcome(outcome)
            }
        }
    }

    val selectedInfoDocument = selectedInfoDocumentUri?.let { uri ->
        uiState.allDocuments.firstOrNull { it.uri == uri }
            ?: uiState.recentDocuments.firstOrNull { it.uri == uri }
    }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let { viewModel.importSinglePdf(it) }
    }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri: Uri? ->
        treeUri?.let { viewModel.scanFolder(it) }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = !isScannerBusy,
        drawerContent = {
            ModalDrawerSheet(
                modifier = Modifier.widthIn(max = 300.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = MaterialTheme.spacing.default,
                            vertical = MaterialTheme.spacing.large
                        )
                ) {
                    Text(
                        text = "PDFwala",
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Offline PDF Reader & Scanner",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(modifier = Modifier.height(MaterialTheme.spacing.small))

                NavigationDrawerItem(
                    label = { Text("Library") },
                    selected = true,
                    onClick = { scope.launch { drawerState.close() } },
                    icon = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.List,
                            contentDescription = null
                        )
                    },
                    modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
                )

                NavigationDrawerItem(
                    label = { Text("Scan Document") },
                    selected = false,
                    onClick = {
                        scope.launch { drawerState.close() }
                        if (!isScannerBusy) {
                            onScanDocument()
                        }
                    },
                    icon = {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_document_scanner),
                            contentDescription = null
                        )
                    },
                    modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
                )

                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant,
                    modifier = Modifier.padding(vertical = MaterialTheme.spacing.small)
                )

                NavigationDrawerItem(
                    label = { Text("Select PDF") },
                    selected = false,
                    onClick = {
                        scope.launch { drawerState.close() }
                        filePickerLauncher.launch(arrayOf("application/pdf"))
                    },
                    icon = {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null
                        )
                    },
                    modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
                )

                NavigationDrawerItem(
                    label = { Text("Scan Folder") },
                    selected = false,
                    onClick = {
                        scope.launch { drawerState.close() }
                        folderPickerLauncher.launch(null)
                    },
                    icon = {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null
                        )
                    },
                    modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
                )

                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant,
                    modifier = Modifier.padding(vertical = MaterialTheme.spacing.small)
                )

                NavigationDrawerItem(
                    label = { Text("Settings") },
                    selected = false,
                    onClick = {
                        scope.launch { drawerState.close() }
                        onNavigateToSettings()
                    },
                    icon = {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = null
                        )
                    },
                    modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
                )
            }
        }
    ) {
        Scaffold(
            modifier = modifier,
            topBar = {
                PDFwalaTopBar(
                    title = "PDFwala",
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { drawerState.open() } }) {
                            Icon(
                                imageVector = Icons.Default.Menu,
                                contentDescription = "Open navigation menu"
                            )
                        }
                    },
                    actions = {
                        TextButton(onClick = onNavigateToSettings) {
                            Text("Settings")
                        }
                    }
                )
            }
        ) { paddingValues ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .padding(horizontal = MaterialTheme.spacing.default)
            ) {
                Spacer(modifier = Modifier.height(MaterialTheme.spacing.small))

                // Search Bar
                PDFwalaSearchField(
                    query = uiState.searchQuery,
                    onQueryChange = viewModel::onSearchQueryChanged,
                    placeholder = "Search PDFs by filename..."
                )

                Spacer(modifier = Modifier.height(MaterialTheme.spacing.small))

                // Prominent Scan Document Action
                PDFwalaButton(
                    onClick = onScanDocument,
                    enabled = !isScannerBusy,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_document_scanner),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(MaterialTheme.spacing.small))
                    Text("Scan Document")
                }

                Spacer(modifier = Modifier.height(MaterialTheme.spacing.small))

                // Secondary Library Import Actions
                Row(modifier = Modifier.fillMaxWidth()) {
                    FilledTonalButton(
                        onClick = { filePickerLauncher.launch(arrayOf("application/pdf")) },
                        shape = MaterialTheme.shapes.small,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Text("Select PDF")
                    }
                    Spacer(modifier = Modifier.width(MaterialTheme.spacing.small))
                    FilledTonalButton(
                        onClick = { folderPickerLauncher.launch(null) },
                        shape = MaterialTheme.shapes.small,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Text("Scan Folder")
                    }
                }

                // Scanning indicator
                if (uiState.isScanning) {
                    Spacer(modifier = Modifier.height(MaterialTheme.spacing.small))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(MaterialTheme.spacing.small)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.width(20.dp).height(20.dp))
                        Spacer(modifier = Modifier.width(MaterialTheme.spacing.small))
                        Text(
                            text = "Scanning ${uiState.currentFolderName}... (${uiState.scannedCount} PDFs found)",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }

                Spacer(modifier = Modifier.height(MaterialTheme.spacing.medium))

                if (uiState.allDocuments.isEmpty() && uiState.savedFolders.isEmpty() && !uiState.isScanning) {
                    PDFwalaEmptyState(
                        title = "No PDFs Found",
                        message = "Tap 'Scan Document' to scan pages to PDF, 'Select PDF' to pick a file, or 'Scan Folder' to index a folder.",
                        actionButton = {
                            PDFwalaButton(onClick = { folderPickerLauncher.launch(null) }) {
                                Text("Scan PDF Folder")
                            }
                        }
                    )
                } else {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        // Saved Folders Section
                        if (uiState.savedFolders.isNotEmpty()) {
                            item {
                                Text(
                                    text = "Saved Folders",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(vertical = MaterialTheme.spacing.extraSmall)
                                )
                            }
                            items(uiState.savedFolders, key = { it.uri }) { folder ->
                                PdfFolderCard(
                                    folder = folder,
                                    onRescanFolder = { viewModel.rescanSavedFolder(folder.uri) },
                                    onRemoveFolder = { viewModel.removeSavedFolder(folder.uri) }
                                )
                            }
                            item {
                                Spacer(modifier = Modifier.height(MaterialTheme.spacing.medium))
                            }
                        }

                        // Recent Documents Section
                        if (uiState.recentDocuments.isNotEmpty()) {
                            item {
                                Text(
                                    text = "Recent Documents",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(vertical = MaterialTheme.spacing.extraSmall)
                                )
                            }
                            item {
                                LazyRow {
                                    items(uiState.recentDocuments, key = { "recent_${it.uri}" }) { doc ->
                                        PdfDocumentCard(
                                            document = doc,
                                            onClick = { onNavigateToReader(doc.uri) },
                                            onInfoClick = { selectedInfoDocumentUri = doc.uri },
                                            onShareClick = { viewModel.shareDocument(context, doc) },
                                            modifier = Modifier.width(260.dp)
                                        )
                                    }
                                }
                            }
                            item {
                                Spacer(modifier = Modifier.height(MaterialTheme.spacing.medium))
                            }
                        }

                        // All Documents Section
                        item {
                            Text(
                                text = if (uiState.searchQuery.isBlank()) "All Documents (${uiState.allDocuments.size})" else "Search Results (${uiState.allDocuments.size})",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(vertical = MaterialTheme.spacing.extraSmall)
                            )
                        }

                        items(uiState.allDocuments, key = { it.uri }) { doc ->
                            PdfDocumentCard(
                                document = doc,
                                onClick = { onNavigateToReader(doc.uri) },
                                onInfoClick = { selectedInfoDocumentUri = doc.uri },
                                onShareClick = { viewModel.shareDocument(context, doc) }
                            )
                        }
                    }
                }
            }
        }
    }

    if (selectedInfoDocument != null) {
        DocumentInfoSheet(
            document = selectedInfoDocument,
            onOpenDocument = {
                val uri = selectedInfoDocument.uri
                selectedInfoDocumentUri = null
                onNavigateToReader(uri)
            },
            onShareDocument = {
                selectedInfoDocumentUri = null
                viewModel.shareDocument(context, selectedInfoDocument)
            },
            onDismiss = { selectedInfoDocumentUri = null }
        )
    }

    shareError?.let { error ->
        PdfShareErrorDialog(
            error = error,
            onDismiss = viewModel::dismissShareError,
            onReselectDocument = if (error.canReselectDocument) {
                { filePickerLauncher.launch(arrayOf("application/pdf")) }
            } else {
                null
            },
            reselectLabel = "Select PDF"
        )
    }
}
