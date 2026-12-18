package com.example.pdfwala.presentation.settings

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.widget.Toast
import androidx.core.net.toUri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.example.pdfwala.BuildConfig
import com.example.pdfwala.R
import com.example.pdfwala.domain.model.ThemeMode
import com.example.pdfwala.presentation.common.PDFwalaButton
import com.example.pdfwala.presentation.theme.spacing
import com.example.pdfwala.ui.theme.PDFwalaTheme

private const val FEEDBACK_EMAIL = PrivacyPolicyConfig.SUPPORT_EMAIL
private const val FEEDBACK_SUBJECT = "PDFwala - Feedback"

private data class AboutFeature(
    val icon: ImageVector,
    val label: String,
)

private val keyFeatures = listOf(
    AboutFeature(Icons.Default.CheckCircle, "Fast and smooth PDF viewing"),
    AboutFeature(Icons.AutoMirrored.Filled.List, "Easy document access and organisation"),
    AboutFeature(Icons.Default.Star, "Bookmark your reading progress"),
    AboutFeature(Icons.Default.Search, "Search text within PDF documents"),
    AboutFeature(Icons.Default.Refresh, "Automatic last-read page restoration"),
    AboutFeature(Icons.Default.Settings, "Light and dark themes"),
    AboutFeature(Icons.Default.Share, "Open PDF documents from other Android applications"),
    AboutFeature(Icons.Default.CheckCircle, "Scan multi-page documents to PDF"),
)

internal fun createFeedbackEmailIntent(
    email: String = FEEDBACK_EMAIL,
    subject: String = FEEDBACK_SUBJECT,
): Intent {
    val mailtoUri = "mailto:$email?subject=${Uri.encode(subject)}".toUri()
    return Intent(Intent.ACTION_SENDTO).apply {
        data = mailtoUri
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutDialog(
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var showPrivacyPolicy by rememberSaveable { mutableStateOf(false) }
    var showLicences by rememberSaveable { mutableStateOf(false) }
    var noEmailAppNotice by remember { mutableStateOf(false) }

    BasicAlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        AboutDialogContent(
            onDismiss = onDismiss,
            onOpenPrivacyPolicy = { showPrivacyPolicy = true },
            onOpenLicences = { showLicences = true },
            onContactFeedback = {
                val launched = launchFeedbackEmail(context)
                noEmailAppNotice = !launched
            },
            showEmailFallback = noEmailAppNotice,
            onCopyEmail = {
                copySupportEmail(context)
                noEmailAppNotice = false
            },
        )
    }

    if (showPrivacyPolicy) {
        PrivacyPolicyDialog(onDismiss = { showPrivacyPolicy = false })
    }

    if (showLicences) {
        OpenSourceLicencesDialog(onDismiss = { showLicences = false })
    }
}

private fun launchFeedbackEmail(context: Context): Boolean {
    val emailIntent = createFeedbackEmailIntent()
    return try {
        context.startActivity(emailIntent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: Exception) {
        false
    }
}

private fun copySupportEmail(context: Context) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    clipboard?.setPrimaryClip(ClipData.newPlainText("Support Email", FEEDBACK_EMAIL))
    Toast.makeText(context, "Email copied: $FEEDBACK_EMAIL", Toast.LENGTH_SHORT).show()
}

@Composable
internal fun AboutDialogContent(
    onDismiss: () -> Unit,
    onOpenPrivacyPolicy: () -> Unit,
    onOpenLicences: () -> Unit,
    onContactFeedback: () -> Unit,
    modifier: Modifier = Modifier,
    showEmailFallback: Boolean = false,
    onCopyEmail: () -> Unit = {},
) {
    val appName = stringResource(id = R.string.app_name)
    val versionName = BuildConfig.VERSION_NAME
    val versionCode = BuildConfig.VERSION_CODE
    val platform = "Android"

    val windowInfo = LocalWindowInfo.current
    val density = LocalDensity.current
    val maxDialogHeight = with(density) { (windowInfo.containerSize.height * 0.85f).toDp() }

    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 2.dp,
        modifier = modifier
            .widthIn(max = 520.dp)
            .fillMaxWidth(0.90f)
            .heightIn(max = maxDialogHeight),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = MaterialTheme.spacing.default,
                    vertical = MaterialTheme.spacing.medium,
                ),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_launcher_foreground),
                        contentDescription = "$appName Logo",
                        modifier = Modifier.size(36.dp),
                        colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.onPrimaryContainer),
                    )
                }

                Spacer(modifier = Modifier.height(MaterialTheme.spacing.small))

                Text(
                    text = appName,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary,
                )

                Text(
                    text = "Your documents. Your reading experience.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )

                Spacer(modifier = Modifier.height(MaterialTheme.spacing.small))

                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Version $versionName (Build $versionCode) · $platform",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                horizontal = MaterialTheme.spacing.small,
                                vertical = 6.dp,
                            ),
                    )
                }

                Spacer(modifier = Modifier.height(MaterialTheme.spacing.medium))

                AboutSectionHeader(title = "About the App")
                Spacer(modifier = Modifier.height(MaterialTheme.spacing.extraSmall))
                Text(
                    text = "PDFwala is a simple, lightweight and user-friendly PDF reader designed to make viewing and managing PDF documents easy and convenient.",
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 17.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(modifier = Modifier.height(MaterialTheme.spacing.medium))

                AboutSectionHeader(title = "Key Features")
                Spacer(modifier = Modifier.height(MaterialTheme.spacing.extraSmall))
                AboutFeatureGrid()

                Spacer(modifier = Modifier.height(MaterialTheme.spacing.medium))

                AboutSectionHeader(title = "App Information")
                Spacer(modifier = Modifier.height(MaterialTheme.spacing.extraSmall))
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        AboutInfoRow(label = "Application name", value = appName)
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        AboutInfoRow(label = "Version", value = versionName)
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        AboutInfoRow(label = "Build number", value = versionCode.toString())
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        AboutInfoRow(label = "Platform", value = platform)
                    }
                }

                Spacer(modifier = Modifier.height(MaterialTheme.spacing.medium))

                AboutSectionHeader(title = "Information & Support")
                Column(modifier = Modifier.fillMaxWidth()) {
                    AboutLinkRow(
                        title = "Privacy Policy",
                        subtitle = "View in-app privacy policy",
                        icon = Icons.Default.Lock,
                        onClick = onOpenPrivacyPolicy,
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    AboutLinkRow(
                        title = "Open-source Licences",
                        subtitle = "Third-party software notices",
                        icon = Icons.Default.Info,
                        onClick = onOpenLicences,
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    AboutLinkRow(
                        title = "Contact / Feedback",
                        subtitle = FEEDBACK_EMAIL,
                        icon = Icons.Default.Email,
                        onClick = onContactFeedback,
                    )
                }

                if (showEmailFallback) {
                    Spacer(modifier = Modifier.height(MaterialTheme.spacing.extraSmall))
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "No email app found. Email: $FEEDBACK_EMAIL",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = onCopyEmail) {
                                Text("Copy")
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(MaterialTheme.spacing.small))

                Text(
                    text = "Thank you for using PDFwala.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = "Developed in India",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Spacer(modifier = Modifier.height(MaterialTheme.spacing.small))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(modifier = Modifier.height(MaterialTheme.spacing.small))

            PDFwalaButton(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Close")
            }
        }
    }
}

@Composable
private fun AboutSectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun AboutFeatureGrid() {
    val pairedCount = (keyFeatures.size / 2) * 2
    val pairedFeatures = keyFeatures.take(pairedCount)
    val trailingFeature = if (keyFeatures.size % 2 == 1) keyFeatures.last() else null

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        pairedFeatures.chunked(2).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Top,
            ) {
                rowItems.forEach { feature ->
                    AboutFeatureItem(
                        icon = feature.icon,
                        text = feature.label,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        if (trailingFeature != null) {
            AboutFeatureItem(
                icon = trailingFeature.icon,
                text = trailingFeature.label,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun AboutFeatureItem(
    icon: ImageVector,
    text: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .padding(top = 1.dp)
                .size(15.dp),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 15.sp),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 6.dp),
        )
    }
}

@Composable
private fun AboutInfoRow(
    label: String,
    value: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun AboutLinkRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp),
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = MaterialTheme.spacing.small),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Preview(name = "About Dialog Light Phone", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun AboutDialogLightPreview() {
    PDFwalaTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            AboutDialogContent(
                onDismiss = {},
                onOpenPrivacyPolicy = {},
                onOpenLicences = {},
                onContactFeedback = {},
            )
        }
    }
}

@Preview(
    name = "About Dialog Dark Phone",
    showBackground = true,
    widthDp = 390,
    heightDp = 844,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun AboutDialogDarkPreview() {
    PDFwalaTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            AboutDialogContent(
                onDismiss = {},
                onOpenPrivacyPolicy = {},
                onOpenLicences = {},
                onContactFeedback = {},
            )
        }
    }
}

@Preview(name = "About Dialog Tablet", showBackground = true, widthDp = 800, heightDp = 960)
@Composable
private fun AboutDialogTabletPreview() {
    PDFwalaTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            AboutDialogContent(
                onDismiss = {},
                onOpenPrivacyPolicy = {},
                onOpenLicences = {},
                onContactFeedback = {},
            )
        }
    }
}


