package com.example.pdfwala.presentation.navigation

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.pdfwala.di.AppContainer
import com.example.pdfwala.presentation.home.HomeScreen
import com.example.pdfwala.presentation.home.HomeViewModel
import com.example.pdfwala.presentation.reader.ReaderScreen
import com.example.pdfwala.presentation.reader.ReaderViewModel
import com.example.pdfwala.presentation.scanner.DocumentScannerHost
import com.example.pdfwala.presentation.scanner.DocumentScannerUiState
import com.example.pdfwala.presentation.scanner.DocumentScannerViewModel
import com.example.pdfwala.presentation.scanner.findScannerActivity
import com.example.pdfwala.presentation.settings.SettingsScreen
import com.example.pdfwala.presentation.settings.SettingsViewModel

import kotlinx.coroutines.flow.StateFlow

object Screen {
    const val HOME = "home"
    const val SETTINGS = "settings"
    const val READER = "reader"
}

@Composable
fun NavGraph(
    appContainer: AppContainer,
    externalPdfUriFlow: StateFlow<String?>,
    onExternalPdfHandled: () -> Unit,
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController()
) {
    val externalUri by externalPdfUriFlow.collectAsStateWithLifecycle()

    LaunchedEffect(externalUri) {
        externalUri?.let { uri ->
            navController.navigate("${Screen.READER}?uri=${Uri.encode(uri)}") {
                popUpTo(Screen.HOME) { inclusive = false }
            }
            onExternalPdfHandled()
        }
    }

    NavHost(
        navController = navController,
        startDestination = Screen.HOME,
        modifier = modifier,
        enterTransition = { androidx.compose.animation.fadeIn(animationSpec = androidx.compose.animation.core.tween(300)) },
        exitTransition = { androidx.compose.animation.fadeOut(animationSpec = androidx.compose.animation.core.tween(300)) },
        popEnterTransition = { androidx.compose.animation.fadeIn(animationSpec = androidx.compose.animation.core.tween(300)) },
        popExitTransition = { androidx.compose.animation.fadeOut(animationSpec = androidx.compose.animation.core.tween(300)) }
    ) {
        composable(Screen.HOME) {
            val context = LocalContext.current
            val homeViewModel: HomeViewModel = viewModel(
                factory = HomeViewModel.factory(
                    pdfRepository = appContainer.pdfRepository,
                    sharePdfUseCase = appContainer.sharePdfUseCase
                )
            )
            val scannerViewModel: DocumentScannerViewModel = viewModel(
                factory = DocumentScannerViewModel.factory(
                    scannerClient = appContainer.documentScannerClient,
                    saveScannedDocumentUseCase = appContainer.saveScannedDocumentUseCase,
                    sharePdfUseCase = appContainer.sharePdfUseCase
                )
            )
            val scannerUiState by scannerViewModel.uiState.collectAsStateWithLifecycle()
            val isScannerBusy = scannerUiState is DocumentScannerUiState.PreparingScanner ||
                scannerUiState is DocumentScannerUiState.ScanningInProgress ||
                scannerUiState is DocumentScannerUiState.Saving

            HomeScreen(
                viewModel = homeViewModel,
                onNavigateToSettings = { navController.navigate(Screen.SETTINGS) },
                onNavigateToReader = { uri ->
                    navController.navigate("${Screen.READER}?uri=${Uri.encode(uri)}")
                },
                onScanDocument = {
                    scannerViewModel.requestScan(context.findScannerActivity())
                },
                isScannerBusy = isScannerBusy
            )

            DocumentScannerHost(
                viewModel = scannerViewModel,
                onOpenDocument = { uri ->
                    navController.navigate("${Screen.READER}?uri=${Uri.encode(uri)}")
                }
            )
        }
        composable(Screen.SETTINGS) {
            val context = LocalContext.current
            val consentState by appContainer.adConsentController.uiState.collectAsStateWithLifecycle()
            val settingsViewModel: SettingsViewModel = viewModel(
                factory = SettingsViewModel.factory(appContainer.appSettingsRepository)
            )
            SettingsScreen(
                viewModel = settingsViewModel,
                onNavigateBack = { navController.popBackStack() },
                isPrivacyOptionsRequired = consentState.isPrivacyOptionsRequired,
                onManagePrivacyOptions = {
                    context.findActivity()?.let { activity ->
                        appContainer.adConsentController.showPrivacyOptionsForm(activity)
                    }
                }
            )
        }
        composable(
            route = "${Screen.READER}?uri={uri}",
            arguments = listOf(navArgument("uri") { type = NavType.StringType; defaultValue = "" })
        ) { backStackEntry ->
            val documentUri = backStackEntry.arguments?.getString("uri") ?: ""
            val context = LocalContext.current
            val readerViewModel: ReaderViewModel = viewModel(
                factory = ReaderViewModel.factory(
                    pdfRepository = appContainer.pdfRepository,
                    bookmarkRepository = appContainer.bookmarkRepository,
                    applicationScope = appContainer.applicationScope,
                    sharePdfUseCase = appContainer.sharePdfUseCase
                )
            )
            LaunchedEffect(documentUri) {
                if (documentUri.isNotBlank()) {
                    readerViewModel.openDocument(context, documentUri)
                }
            }
            ReaderScreen(
                viewModel = readerViewModel,
                onNavigateBack = { navController.popBackStack() }
            )
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
