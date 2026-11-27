package com.example.pdfwala

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.pdfwala.domain.model.ThemeMode
import com.example.pdfwala.presentation.main.MainViewModel
import com.example.pdfwala.presentation.navigation.NavGraph
import com.example.pdfwala.ui.theme.PDFwalaTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val appContainer = (application as PDFwalaApplication).container
        val mainViewModel: MainViewModel by viewModels {
            MainViewModel.factory(appContainer.appSettingsRepository)
        }

        setContent {
            val themeMode by mainViewModel.themeMode.collectAsStateWithLifecycle(initialValue = ThemeMode.SYSTEM)
            PDFwalaTheme(themeMode = themeMode) {
                NavGraph(appContainer = appContainer)
            }
        }
    }
}
