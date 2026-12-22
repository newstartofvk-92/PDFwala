package com.example.pdfwala.presentation.common

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import com.example.pdfwala.data.sharing.PdfShareFailureReason

data class ShareErrorUiState(
    val message: String,
    val reason: PdfShareFailureReason,
    val canReselectDocument: Boolean = false
)

sealed interface ShareLaunchOutcome {
    data object Launched : ShareLaunchOutcome
    data class Failed(
        val message: String,
        val reason: PdfShareFailureReason
    ) : ShareLaunchOutcome
}

fun launchPdfShareChooser(
    context: Context,
    chooserIntent: Intent
): ShareLaunchOutcome {
    val activity = context.findShareActivity()
    if (activity == null || activity.isFinishing || activity.isDestroyed) {
        return ShareLaunchOutcome.Failed(
            message = "Unable to open the share sheet right now.",
            reason = PdfShareFailureReason.UNAVAILABLE
        )
    }

    return try {
        activity.startActivity(chooserIntent)
        ShareLaunchOutcome.Launched
    } catch (_: ActivityNotFoundException) {
        ShareLaunchOutcome.Failed(
            message = "No compatible app was found on this device to share a PDF.",
            reason = PdfShareFailureReason.NO_SHARE_TARGET
        )
    } catch (_: SecurityException) {
        ShareLaunchOutcome.Failed(
            message = "Permission to share this PDF was denied by the system.",
            reason = PdfShareFailureReason.PERMISSION_REVOKED
        )
    } catch (_: Exception) {
        ShareLaunchOutcome.Failed(
            message = "Unable to open the share sheet for this PDF.",
            reason = PdfShareFailureReason.UNAVAILABLE
        )
    }
}

fun mapShareLaunchFailureMessage(throwable: Throwable?): Pair<String, PdfShareFailureReason> {
    return when (throwable) {
        is ActivityNotFoundException ->
            "No compatible app was found on this device to share a PDF." to PdfShareFailureReason.NO_SHARE_TARGET
        is SecurityException ->
            "Permission to share this PDF was denied by the system." to PdfShareFailureReason.PERMISSION_REVOKED
        else ->
            "Unable to open the share sheet for this PDF." to PdfShareFailureReason.UNAVAILABLE
    }
}

private tailrec fun Context.findShareActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findShareActivity()
    else -> null
}

@Composable
fun PdfShareErrorDialog(
    error: ShareErrorUiState,
    onDismiss: () -> Unit,
    onReselectDocument: (() -> Unit)? = null,
    reselectLabel: String = "Select PDF"
) {
    val showReselect = error.canReselectDocument && onReselectDocument != null

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Default.Warning,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error
            )
        },
        title = {
            Text(
                text = "Unable to Share PDF",
                style = MaterialTheme.typography.titleMedium
            )
        },
        text = {
            Text(
                text = error.message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        confirmButton = {
            if (showReselect) {
                PDFwalaButton(
                    onClick = {
                        onDismiss()
                        onReselectDocument()
                    }
                ) {
                    Text(reselectLabel)
                }
            } else {
                PDFwalaButton(onClick = onDismiss) {
                    Text("OK")
                }
            }
        },
        dismissButton = {
            if (showReselect) {
                TextButton(onClick = onDismiss) {
                    Text("Close")
                }
            }
        }
    )
}
