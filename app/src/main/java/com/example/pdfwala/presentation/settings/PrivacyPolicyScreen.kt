package com.example.pdfwala.presentation.settings

import android.content.Intent
import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.core.net.toUri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.pdfwala.domain.model.ThemeMode
import com.example.pdfwala.presentation.common.PDFwalaCard
import com.example.pdfwala.presentation.common.PDFwalaTopBar
import com.example.pdfwala.presentation.theme.spacing
import com.example.pdfwala.ui.theme.PDFwalaTheme

object PrivacyPolicyConfig {
    // Set this to a valid HTTPS URL when the Privacy Policy is hosted online.
    const val EXTERNAL_PRIVACY_POLICY_URL: String = ""
    const val SUPPORT_EMAIL: String = "newstartofvk@gmail.com"
}

data class PrivacyPolicySection(
    val title: String,
    val paragraphs: List<String>,
)

val privacyPolicySections: List<PrivacyPolicySection> = listOf(
    PrivacyPolicySection(
        title = "1. Overview",
        paragraphs = listOf(
            "PDFwala is an Android PDF reader developed in India. This Privacy Policy explains how PDFwala handles your documents and reading data on your device, and how third-party advertising and consent services integrated into the app process data.",
            "PDFwala does not operate its own user-account server or cloud storage. However, the app includes Google AdMob and Google User Messaging Platform (UMP), which do process certain device and advertising-related data as described below.",
        ),
    ),
    PrivacyPolicySection(
        title = "2. Documents, Metadata, and Local Storage",
        paragraphs = listOf(
            "Document Access (SAF and Open With): When you pick a PDF file, scan a folder, or open a PDF from another Android app, PDFwala accesses the document through Android's Storage Access Framework (SAF) or system content/file URIs using read-only URI permissions (including persistable read permissions when granted by your device's document provider). PDFwala does not upload your PDF files to any developer server.",
            "Document Scanning (On-Device): When you use Scan Document, PDFwala launches Google Play services' ML Kit Document Scanner interface. Document capture, cropping, enhancement, and PDF generation run on-device, and the resulting PDF is copied into PDFwala's app-private local storage and registered in your local library database. Scanned documents are never uploaded to any developer server.",
            "On-Device Viewing and Search: PDF rendering (via AndroidX PDF) and in-document text search (via PdfBox-Android) run locally on your device. PDF contents and search queries stay on your device.",
            "Local App Database and Preferences: PDFwala stores document metadata and reading state in a local Room database (pdfwala_database) in app-private storage, including document URIs, filenames, file sizes, file modification timestamps, date added, last-opened timestamps, page counts, last-read page numbers, saved folder URIs/names, and page bookmarks. Your theme preference (System Default, Light, or Dark) is stored locally using Android DataStore Preferences.",
        ),
    ),
    PrivacyPolicySection(
        title = "3. Advertising and Google AdMob",
        paragraphs = listOf(
            "PDFwala displays banner advertisements using the Google Mobile Ads SDK (Google AdMob). Banner ads are loaded and shown only after Google's User Messaging Platform (UMP) indicates that ads may be requested.",
            "When AdMob is active, Google and its advertising partners may collect and process information such as your device's advertising identifier (Android Advertising ID), App Set ID, IP address (which may be used to estimate general location), device and network attributes, and ad impression/interaction diagnostics to serve, measure, and prevent fraud in advertisements.",
            "For more information on how Google uses information from apps that use Google services, visit Google's Privacy & Terms (https://policies.google.com/technologies/partner-sites) and Google's Privacy Policy (https://policies.google.com/privacy).",
        ),
    ),
    PrivacyPolicySection(
        title = "4. Consent Management (UMP)",
        paragraphs = listOf(
            "PDFwala uses Google's User Messaging Platform (UMP) SDK to check whether privacy consent is required in your region (such as the EEA, UK, or applicable US states) and to display consent choices where required.",
            "Your consent status is stored and managed by the UMP SDK on your device. When privacy options are required in your region, you can review or update your choices at any time from Settings > Privacy & Advertising > Manage Ad Privacy. If you withdraw consent to ad requests, PDFwala stops requesting and displaying banner ads.",
        ),
    ),
    PrivacyPolicySection(
        title = "5. Permissions and Other Third-Party SDKs",
        paragraphs = listOf(
            "App-Declared Permissions: In its own app manifest, PDFwala declares only android.permission.INTERNET and android.permission.ACCESS_NETWORK_STATE, which are used for UMP consent checks, Google AdMob banner requests, and optional first-time Google Play services scanner module download. PDFwala does not request broad external storage permissions, camera, microphone, contacts, or precise GPS location. The Document Scanner delegates camera capture to Google Play services' system scanner UI, so PDFwala does not declare or request the Android CAMERA permission itself.",
            "Permissions Contributed by Bundled Dependencies: When the app is built, bundled Google Mobile Ads / Play services and AndroidX libraries merge additional permissions into the final app manifest: com.google.android.gms.permission.AD_ID, android.permission.ACCESS_ADSERVICES_AD_ID, android.permission.ACCESS_ADSERVICES_ATTRIBUTION, and android.permission.ACCESS_ADSERVICES_TOPICS (used by Google Mobile Ads and Android AdServices for ad delivery, measurement, and attribution when permitted); android.permission.WAKE_LOCK and android.permission.FOREGROUND_SERVICE (merged via Google Mobile Ads / AndroidX WorkManager for SDK background scheduling); and com.example.pdfwala.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION (an internal app-scoped AndroidX Core permission).",
            "Analytics and Crash Reporting: PDFwala does not include Firebase Analytics, Firebase Crashlytics, or any separate developer-operated analytics or crash-reporting SDK.",
        ),
    ),
    PrivacyPolicySection(
        title = "6. Data Retention, Backups, and Deletion",
        paragraphs = listOf(
            "PDF document metadata, folder references, scanned PDF files in app-private storage, bookmarks, reading progress, and theme preferences are stored locally on your device until you remove a saved folder in the app, clear PDFwala's app data in Android Settings, or uninstall the app.",
            "PDFwala excludes its local Room database (pdfwala_database and associated SQLite files) from Android cloud backup and device-to-device transfer, because Storage Access Framework (SAF) document permissions cannot be restored across installs or devices. Locally scanned PDF files stored in app-private storage are also excluded from Android cloud backup and device-to-device transfer. Your theme preferences (DataStore) may still be backed up and restored by Android if backup is enabled in your device settings.",
            "Because the Room database is excluded from backups, after reinstalling PDFwala or moving to another device you may need to select your PDF documents and folders again, and previous bookmarks and reading progress are not restored through app backup.",
        ),
    ),
    PrivacyPolicySection(
        title = "7. Children's Privacy",
        paragraphs = listOf(
            "PDFwala is a general-purpose PDF viewing utility and is not directed specifically to children. PDFwala does not knowingly collect personal information directly from children. Advertising data handling by Google AdMob is subject to Google's policies and applicable regional consent settings.",
        ),
    ),
    PrivacyPolicySection(
        title = "8. Your Choices and Contact Information",
        paragraphs = listOf(
            "You can control document access through Android's document picker and folder permissions, reset or delete app data via Android System Settings, manage Android Advertising ID/ad personalisation in your device's Google settings, and use Manage Ad Privacy in PDFwala's Settings when applicable.",
            "Developer location: India",
            "Support email: ${PrivacyPolicyConfig.SUPPORT_EMAIL}",
        ),
    ),
)

@Composable
fun PrivacyPolicyDialog(
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        PrivacyPolicyScreen(onNavigateBack = onDismiss)
    }
}

@Composable
fun PrivacyPolicyScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val externalUrl = PrivacyPolicyConfig.EXTERNAL_PRIVACY_POLICY_URL.trim()

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            PDFwalaTopBar(
                title = "Privacy Policy",
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onBackground,
                        )
                    }
                },
            )
        },
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(rememberScrollState())
                .padding(MaterialTheme.spacing.default),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small),
        ) {
            Text(
                text = "PDFwala Privacy Policy",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = "Developed in India · Support: ${PrivacyPolicyConfig.SUPPORT_EMAIL}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (externalUrl.isNotEmpty()) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                val intent = Intent(Intent.ACTION_VIEW, externalUrl.toUri())
                                context.startActivity(intent)
                            }
                        },
                    ) {
                        Text("Open Hosted Policy")
                    }
                }
            }

            Spacer(modifier = Modifier.height(MaterialTheme.spacing.extraSmall))

            privacyPolicySections.forEach { section ->
                PDFwalaCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(MaterialTheme.spacing.medium),
                        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small),
                    ) {
                        Text(
                            text = section.title,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.primary,
                        )
                        section.paragraphs.forEach { paragraph ->
                            Text(
                                text = paragraph,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Preview(name = "Privacy Policy Light", showBackground = true)
@Composable
private fun PrivacyPolicyLightPreview() {
    PDFwalaTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
        PrivacyPolicyScreen(onNavigateBack = {})
    }
}

@Preview(
    name = "Privacy Policy Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun PrivacyPolicyDarkPreview() {
    PDFwalaTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
        PrivacyPolicyScreen(onNavigateBack = {})
    }
}
