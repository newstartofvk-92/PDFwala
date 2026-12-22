package com.example.pdfwala.presentation.scanner

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.example.pdfwala.presentation.common.DocumentInfoFormatter
import com.example.pdfwala.presentation.common.PDFwalaButton
import com.example.pdfwala.presentation.common.PdfShareErrorDialog
import com.example.pdfwala.presentation.common.launchPdfShareChooser
import com.example.pdfwala.presentation.theme.spacing

@Composable
fun DocumentScannerHost(
    viewModel: DocumentScannerViewModel,
    onOpenDocument: (String) -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val shareError by viewModel.shareError.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val scannerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        viewModel.onScanActivityResult(result.resultCode, result.data)
    }

    DisposableEffect(lifecycleOwner, viewModel, context) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    val isConfigChange = context.findScannerActivity()?.isChangingConfigurations == true
                    viewModel.onHostStopped(isChangingConfigurations = isConfigChange)
                }
                Lifecycle.Event.ON_RESUME -> {
                    viewModel.onHostResumed()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(viewModel, lifecycleOwner, context) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            viewModel.launchIntentEvents.collect { intentSender ->
                val activity = context.findScannerActivity()
                if (
                    activity == null ||
                    activity.isFinishing ||
                    activity.isDestroyed ||
                    activity.isChangingConfigurations
                ) {
                    viewModel.onScannerLaunchFailed(null)
                } else {
                    try {
                        val request = IntentSenderRequest.Builder(intentSender).build()
                        scannerLauncher.launch(request)
                    } catch (t: Throwable) {
                        viewModel.onScannerLaunchFailed(t)
                    }
                }
            }
        }
    }

    LaunchedEffect(viewModel, lifecycleOwner, context) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            viewModel.shareLaunchEvents.collect { chooserIntent ->
                val outcome = launchPdfShareChooser(context, chooserIntent)
                viewModel.onShareLaunchOutcome(outcome)
            }
        }
    }

    when (val state = uiState) {
        is DocumentScannerUiState.Idle,
        is DocumentScannerUiState.ScanningInProgress -> Unit

        is DocumentScannerUiState.PreparingScanner -> {
            AlertDialog(
                onDismissRequest = {},
                properties = DialogProperties(
                    dismissOnBackPress = false,
                    dismissOnClickOutside = false
                ),
                title = {
                    Text(
                        text = "Starting Document Scanner",
                        style = MaterialTheme.typography.titleMedium
                    )
                },
                text = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp))
                        Spacer(modifier = Modifier.width(MaterialTheme.spacing.default))
                        Text(
                            text = "Preparing scanner services. First-time setup may take a moment.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                confirmButton = {}
            )
        }

        is DocumentScannerUiState.Saving -> {
            AlertDialog(
                onDismissRequest = {},
                properties = DialogProperties(
                    dismissOnBackPress = false,
                    dismissOnClickOutside = false
                ),
                title = {
                    Text(
                        text = "Saving Scanned PDF",
                        style = MaterialTheme.typography.titleMedium
                    )
                },
                text = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp))
                        Spacer(modifier = Modifier.width(MaterialTheme.spacing.default))
                        val pageLabel = if (state.pageCount == 1) "1 page" else "${state.pageCount} pages"
                        Text(
                            text = "Saving $pageLabel to your PDFwala library...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                confirmButton = {}
            )
        }

        is DocumentScannerUiState.Saved -> {
            AlertDialog(
                onDismissRequest = viewModel::dismiss,
                icon = {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(32.dp)
                    )
                },
                title = {
                    Text(
                        text = "Document Saved",
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                text = {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small)
                    ) {
                        Text(
                            text = "Your scanned PDF has been saved to your library.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(MaterialTheme.spacing.medium)
                            ) {
                                Text(
                                    text = state.document.filename,
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "${DocumentInfoFormatter.formatPageCount(state.document.pageCount)} · ${DocumentInfoFormatter.formatFileSize(state.document.size)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = { viewModel.shareSavedDocument(context) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Default.Share,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Share PDF")
                        }
                    }
                },
                confirmButton = {
                    PDFwalaButton(
                        onClick = {
                            val documentUri = state.document.uri
                            viewModel.dismiss()
                            onOpenDocument(documentUri)
                        }
                    ) {
                        Text("Open PDF")
                    }
                },
                dismissButton = {
                    TextButton(onClick = viewModel::dismiss) {
                        Text("Back to Library")
                    }
                }
            )
        }

        is DocumentScannerUiState.SaveFailed -> {
            val canRetry = state.isRecoverable && !state.requiresRescan
            AlertDialog(
                onDismissRequest = viewModel::dismiss,
                icon = {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(28.dp)
                    )
                },
                title = {
                    Text(
                        text = if (state.requiresRescan) "Scan Needs Re-capture" else "Could Not Save PDF",
                        style = MaterialTheme.typography.titleMedium
                    )
                },
                text = {
                    Text(
                        text = state.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                confirmButton = {
                    if (canRetry) {
                        PDFwalaButton(onClick = viewModel::retrySave) {
                            Text("Retry")
                        }
                    } else {
                        PDFwalaButton(onClick = viewModel::dismiss) {
                            Text("OK")
                        }
                    }
                },
                dismissButton = {
                    if (canRetry) {
                        TextButton(onClick = viewModel::dismiss) {
                            Text("Discard")
                        }
                    }
                }
            )
        }

        is DocumentScannerUiState.Error -> {
            AlertDialog(
                onDismissRequest = viewModel::dismiss,
                icon = {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(28.dp)
                    )
                },
                title = {
                    Text(
                        text = "Document Scanner",
                        style = MaterialTheme.typography.titleMedium
                    )
                },
                text = {
                    Text(
                        text = state.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                confirmButton = {
                    PDFwalaButton(onClick = viewModel::dismiss) {
                        Text("OK")
                    }
                }
            )
        }
    }

    shareError?.let { error ->
        PdfShareErrorDialog(
            error = error,
            onDismiss = viewModel::dismissShareError
        )
    }
}

tailrec fun Context.findScannerActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findScannerActivity()
    else -> null
}
