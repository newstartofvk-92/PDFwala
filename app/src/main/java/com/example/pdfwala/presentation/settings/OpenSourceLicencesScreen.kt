package com.example.pdfwala.presentation.settings

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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

private const val APACHE_2_0_NOTICE =
    "Licensed under the Apache License, Version 2.0 (the \"License\"); you may not use this file except in compliance with the License. You may obtain a copy of the License at:\n\n" +
        "http://www.apache.org/licenses/LICENSE-2.0\n\n" +
        "Unless required by applicable law or agreed to in writing, software distributed under the License is distributed on an \"AS IS\" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied. See the License for the specific language governing permissions and limitations under the License."

private const val BSD_3_CLAUSE_PROTOBUF_NOTICE =
    "Redistribution and use in source and binary forms, with or without modification, are permitted provided that the following conditions are met:\n\n" +
        "* Redistributions of source code must retain the above copyright notice, this list of conditions and the following disclaimer.\n" +
        "* Redistributions in binary form must reproduce the above copyright notice, this list of conditions and the following disclaimer in the documentation and/or other materials provided with the distribution.\n" +
        "* Neither the name of the copyright holder nor the names of its contributors may be used to endorse or promote products derived from this software without specific prior written permission.\n\n" +
        "THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS \"AS IS\" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE."

private const val CHECKER_QUAL_MIT_NOTICE =
    "Checker Framework qualifiers\n" +
        "Copyright 2004-present by the Checker Framework developers\n\n" +
        "MIT License:\n\n" +
        "Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated documentation files (the \"Software\"), to deal in the Software without restriction, including without limitation the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to permit persons to whom the Software is furnished to do so, subject to the following conditions:\n\n" +
        "The above copyright notice and this permission notice shall be included in all copies or substantial portions of the Software.\n\n" +
        "THE SOFTWARE IS PROVIDED \"AS IS\", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE."

private const val BOUNCY_CASTLE_NOTICE =
    "Copyright (c) 2000-2022 The Legion of the Bouncy Castle Inc. (https://www.bouncycastle.org)\n\n" +
        "Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated documentation files (the \"Software\"), to deal in the Software without restriction, including without limitation the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to permit persons to whom the Software is furnished to do so, subject to the following conditions:\n\n" +
        "The above copyright notice and this permission notice shall be included in all copies or substantial portions of the Software.\n\n" +
        "THE SOFTWARE IS PROVIDED \"AS IS\", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE."

private const val ANDROID_SDK_NOTICE =
    "Proprietary Google SDK components distributed under the Android Software Development Kit License:\n" +
        "https://developer.android.com/studio/terms.html\n\n" +
        "These components are not open-source software. Their SDK archives bundle third-party open-source attribution files (third_party_licenses.json / third_party_licenses.txt) for embedded open-source dependencies."

data class OpenSourceLicenceEntry(
    val libraryName: String,
    val artifacts: String,
    val licenceName: String,
    val noticeText: String,
)

val verifiedOpenSourceLicences: List<OpenSourceLicenceEntry> = listOf(
    OpenSourceLicenceEntry(
        libraryName = "Jetpack Compose & Material 3",
        artifacts = "androidx.compose.ui:ui (1.11.2), foundation / animation (1.10.5), material-ripple (1.10.4), material3 (1.4.0), material-icons-core (1.7.8), Compose BOM (2026.02.01)",
        licenceName = "The Apache Software License, Version 2.0",
        noticeText = APACHE_2_0_NOTICE,
    ),
    OpenSourceLicenceEntry(
        libraryName = "AndroidX PDF",
        artifacts = "androidx.pdf:pdf-compose, pdf-document-service, pdf-viewer, pdf-core (1.0.0-beta01)",
        licenceName = "The Apache Software License, Version 2.0",
        noticeText = APACHE_2_0_NOTICE,
    ),
    OpenSourceLicenceEntry(
        libraryName = "AndroidX Core, UI, Lifecycle & Navigation",
        artifacts = "androidx.core:core / core-ktx (1.19.1), activity-compose (1.13.0), appcompat (1.7.0), fragment (1.5.4), lifecycle-* (2.11.1), navigation-* (2.10.2), navigationevent-* (1.1.2), savedstate-* (1.5.0), window-* (1.5.0)",
        licenceName = "The Apache Software License, Version 2.0",
        noticeText = APACHE_2_0_NOTICE,
    ),
    OpenSourceLicenceEntry(
        libraryName = "AndroidX Support, Views & Background Utilities",
        artifacts = "androidx.annotation (1.10.0), arch.core (2.2.0), autofill (1.3.0), browser (1.8.0), cardview (1.0.0), collection (1.6.0), concurrent-futures (1.1.0), constraintlayout (2.1.0), customview (1.2.0), drawerlayout (1.1.1), dynamicanimation (1.1.0), emoji2 (1.4.0), exifinterface (1.3.2), graphics-* (1.0.1), privacysandbox.ads (1.0.0-beta05), profileinstaller (1.4.0), recyclerview (1.4.0), startup-runtime (1.1.1), tracing (2.0.1), transition (1.6.0), viewpager2 (1.1.0-beta02), webkit (1.12.1), work-runtime (2.7.0)",
        licenceName = "The Apache Software License, Version 2.0",
        noticeText = APACHE_2_0_NOTICE,
    ),
    OpenSourceLicenceEntry(
        libraryName = "AndroidX Room, SQLite & DataStore",
        artifacts = "androidx.room:room-runtime / room-ktx / room-common (2.8.5), androidx.sqlite:sqlite / sqlite-framework (2.6.2), androidx.datastore:datastore / datastore-core / datastore-preferences / datastore-preferences-proto (1.3.0)",
        licenceName = "The Apache Software License, Version 2.0",
        noticeText = APACHE_2_0_NOTICE,
    ),
    OpenSourceLicenceEntry(
        libraryName = "AndroidX DataStore External Protobuf",
        artifacts = "androidx.datastore:datastore-preferences-external-protobuf (1.3.0)",
        licenceName = "BSD 3-Clause License (BSD-3-Clause)",
        noticeText = BSD_3_CLAUSE_PROTOBUF_NOTICE,
    ),
    OpenSourceLicenceEntry(
        libraryName = "Material Components for Android",
        artifacts = "com.google.android.material:material (1.13.0)",
        licenceName = "The Apache Software License, Version 2.0",
        noticeText = APACHE_2_0_NOTICE,
    ),
    OpenSourceLicenceEntry(
        libraryName = "PdfBox-Android",
        artifacts = "com.tom-roush:pdfbox-android (2.0.27.0)",
        licenceName = "The Apache Software License, Version 2.0",
        noticeText = APACHE_2_0_NOTICE,
    ),
    OpenSourceLicenceEntry(
        libraryName = "Bouncy Castle Crypto APIs",
        artifacts = "org.bouncycastle:bcprov-jdk15to18, bcpkix-jdk15to18, bcutil-jdk15to18 (1.72)",
        licenceName = "Bouncy Castle Licence (MIT-style)",
        noticeText = BOUNCY_CASTLE_NOTICE,
    ),
    OpenSourceLicenceEntry(
        libraryName = "Kotlin & JetBrains Runtime Libraries",
        artifacts = "org.jetbrains.kotlin:kotlin-stdlib / kotlin-stdlib-common (2.2.20), org.jetbrains.kotlinx:kotlinx-coroutines-android / core (1.9.0), kotlinx-serialization-core (1.7.3), atomicfu (0.28.0), org.jetbrains:annotations (23.0.0)",
        licenceName = "The Apache Software License, Version 2.0",
        noticeText = APACHE_2_0_NOTICE,
    ),
    OpenSourceLicenceEntry(
        libraryName = "Okio",
        artifacts = "com.squareup.okio:okio / okio-jvm (3.17.0)",
        licenceName = "The Apache Software License, Version 2.0",
        noticeText = APACHE_2_0_NOTICE,
    ),
    OpenSourceLicenceEntry(
        libraryName = "Guava, JSR-305, Error Prone, J2ObjC & JSpecify",
        artifacts = "com.google.guava:guava (31.1-android), failureaccess (1.0.1), com.google.code.findbugs:jsr305 (3.0.2), com.google.errorprone:error_prone_annotations (2.30.0), com.google.j2objc:j2objc-annotations (1.3), org.jspecify:jspecify (1.0.0)",
        licenceName = "The Apache Software License, Version 2.0",
        noticeText = APACHE_2_0_NOTICE,
    ),
    OpenSourceLicenceEntry(
        libraryName = "Checker Framework Qualifiers",
        artifacts = "org.checkerframework:checker-qual (3.12.0)",
        licenceName = "MIT License",
        noticeText = CHECKER_QUAL_MIT_NOTICE,
    ),
)

val verifiedProprietarySdkNotices: List<OpenSourceLicenceEntry> = listOf(
    OpenSourceLicenceEntry(
        libraryName = "Google Mobile Ads SDK, Google Play Services & UMP",
        artifacts = "com.google.android.gms:play-services-ads / play-services-ads-api (25.5.0), play-services-ads-identifier (18.0.0), play-services-appset (16.0.1), play-services-base (18.5.0), play-services-basement (18.9.0), play-services-measurement-base / measurement-sdk-api (20.1.2), play-services-tasks (18.2.0), com.google.android.play:hsdp (2.0.1), com.google.android.ump:user-messaging-platform (4.0.0)",
        licenceName = "Android Software Development Kit License (Proprietary)",
        noticeText = ANDROID_SDK_NOTICE,
    ),
    OpenSourceLicenceEntry(
        libraryName = "Google ML Kit Document Scanner",
        artifacts = "com.google.android.gms:play-services-mlkit-document-scanner (16.0.0), com.google.mlkit:common (18.11.0)",
        licenceName = "Android Software Development Kit License (Proprietary)",
        noticeText = ANDROID_SDK_NOTICE,
    ),
)

@Composable
fun OpenSourceLicencesDialog(
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        OpenSourceLicencesScreen(onNavigateBack = onDismiss)
    }
}

@Composable
fun OpenSourceLicencesScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            PDFwalaTopBar(
                title = "Open-source Licences",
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
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(horizontal = MaterialTheme.spacing.default),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.extraSmall),
        ) {
            item {
                Spacer(modifier = Modifier.height(MaterialTheme.spacing.small))
                Text(
                    text = "PDFwala uses the following verified open-source libraries, listed separately from proprietary Google SDK components. Tap an entry to view its licence notice.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(MaterialTheme.spacing.small))
                Text(
                    text = "Open-source Libraries",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(modifier = Modifier.height(MaterialTheme.spacing.extraSmall))
            }

            itemsIndexed(verifiedOpenSourceLicences) { _, entry ->
                LicenceEntryCard(entry = entry)
            }

            item {
                Spacer(modifier = Modifier.height(MaterialTheme.spacing.small))
                Text(
                    text = "Proprietary Google SDK Components",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(modifier = Modifier.height(MaterialTheme.spacing.extraSmall))
            }

            itemsIndexed(verifiedProprietarySdkNotices) { _, entry ->
                LicenceEntryCard(entry = entry)
            }

            item {
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun LicenceEntryCard(
    entry: OpenSourceLicenceEntry,
) {
    var expanded by rememberSaveable(entry.libraryName) { mutableStateOf(false) }

    PDFwalaCard(
        onClick = { expanded = !expanded },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(MaterialTheme.spacing.medium),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.libraryName,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = entry.artifacts,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(
                    imageVector = if (expanded) {
                        Icons.Default.KeyboardArrowUp
                    } else {
                        Icons.Default.KeyboardArrowDown
                    },
                    contentDescription = if (expanded) "Collapse" else "Expand",
                    tint = MaterialTheme.colorScheme.primary,
                )
            }

            Spacer(modifier = Modifier.height(MaterialTheme.spacing.extraSmall))

            Surface(
                shape = MaterialTheme.shapes.extraSmall,
                color = MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Text(
                    text = entry.licenceName,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Spacer(modifier = Modifier.height(MaterialTheme.spacing.small))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(modifier = Modifier.height(MaterialTheme.spacing.small))
                    Text(
                        text = entry.noticeText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Preview(name = "Open-source Licences Light", showBackground = true)
@Composable
private fun OpenSourceLicencesLightPreview() {
    PDFwalaTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
        OpenSourceLicencesScreen(onNavigateBack = {})
    }
}

@Preview(
    name = "Open-source Licences Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun OpenSourceLicencesDarkPreview() {
    PDFwalaTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
        OpenSourceLicencesScreen(onNavigateBack = {})
    }
}
