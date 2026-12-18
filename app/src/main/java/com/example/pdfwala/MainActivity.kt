package com.example.pdfwala

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.content.Intent
import com.example.pdfwala.domain.model.ThemeMode
import com.example.pdfwala.presentation.common.AdBannerHost
import com.example.pdfwala.presentation.main.MainViewModel
import com.example.pdfwala.presentation.navigation.NavGraph
import com.example.pdfwala.ui.theme.PDFwalaTheme

class MainActivity : ComponentActivity() {

    private val appContainer by lazy { (application as PDFwalaApplication).container }
    private val mainViewModel: MainViewModel by viewModels {
        MainViewModel.factory(appContainer.appSettingsRepository)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        handleIntent(intent)

        appContainer.adConsentController.refreshConsentIfNeeded(this)

        setContent {
            val themeMode by mainViewModel.themeMode.collectAsStateWithLifecycle(initialValue = ThemeMode.SYSTEM)
            val consentState by appContainer.adConsentController.uiState.collectAsStateWithLifecycle()
            val showBannerHost = consentState.canRequestAds && consentState.isAdsInitialized
            var isBannerVisible by remember { mutableStateOf(false) }

            LaunchedEffect(showBannerHost) {
                isBannerVisible = showBannerHost
            }

            PDFwalaTheme(themeMode = themeMode) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .then(
                                    if (showBannerHost && isBannerVisible) {
                                        Modifier.consumeWindowInsets(
                                            WindowInsets.navigationBars.only(WindowInsetsSides.Bottom)
                                        )
                                    } else {
                                        Modifier
                                    }
                                )
                        ) {
                            NavGraph(
                                appContainer = appContainer,
                                externalPdfUriFlow = mainViewModel.externalPdfUri,
                                onExternalPdfHandled = mainViewModel::onExternalPdfHandled
                            )
                        }

                        if (showBannerHost) {
                            AdBannerHost(
                                adUnitId = BuildConfig.ADMOB_BANNER_AD_UNIT_ID,
                                onBannerVisibilityChanged = { visible -> isBannerVisible = visible }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) {
            val uri = intent.data
            if (uri != null && (intent.type == "application/pdf" || uri.toString().endsWith(".pdf", ignoreCase = true))) {
                if ((intent.flags and Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION) != 0) {
                    try {
                        contentResolver.takePersistableUriPermission(
                            uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION
                        )
                    } catch (e: SecurityException) {
                        // Ignore, fallback to transient read
                    }
                }
                mainViewModel.onExternalPdfOpened(uri.toString())
            }
        }
    }

    override fun onStart() {
        super.onStart()
        appContainer.adConsentController.refreshConsentIfNeeded(this)
    }
}
