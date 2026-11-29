package com.example.pdfwala.presentation.navigation

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.pdfwala.data.reader.PdfRenderEngine
import com.example.pdfwala.di.AppContainer
import com.example.pdfwala.presentation.home.HomeScreen
import com.example.pdfwala.presentation.home.HomeViewModel
import com.example.pdfwala.presentation.reader.ReaderScreen
import com.example.pdfwala.presentation.reader.ReaderViewModel
import com.example.pdfwala.presentation.settings.SettingsScreen
import com.example.pdfwala.presentation.settings.SettingsViewModel

object Screen {
    const val HOME = "home"
    const val SETTINGS = "settings"
    const val READER = "reader"
}

@Composable
fun NavGraph(
    appContainer: AppContainer,
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController()
) {
    NavHost(
        navController = navController,
        startDestination = Screen.HOME,
        modifier = modifier
    ) {
        composable(Screen.HOME) {
            val homeViewModel: HomeViewModel = viewModel(
                factory = HomeViewModel.factory(appContainer.pdfRepository)
            )
            HomeScreen(
                viewModel = homeViewModel,
                onNavigateToSettings = { navController.navigate(Screen.SETTINGS) },
                onNavigateToReader = { uri ->
                    navController.navigate("${Screen.READER}?uri=${Uri.encode(uri)}")
                }
            )
        }
        composable(Screen.SETTINGS) {
            val settingsViewModel: SettingsViewModel = viewModel(
                factory = SettingsViewModel.factory(appContainer.appSettingsRepository)
            )
            SettingsScreen(
                viewModel = settingsViewModel,
                onNavigateBack = { navController.popBackStack() }
            )
        }
        composable(
            route = "${Screen.READER}?uri={uri}",
            arguments = listOf(navArgument("uri") { type = NavType.StringType; defaultValue = "" })
        ) { backStackEntry ->
            val documentUri = backStackEntry.arguments?.getString("uri") ?: ""
            val context = LocalContext.current
            val renderEngine = remember { PdfRenderEngine() }
            val readerViewModel: ReaderViewModel = viewModel(
                factory = ReaderViewModel.factory(
                    renderEngine = renderEngine,
                    pdfRepository = appContainer.pdfRepository,
                    bookmarkRepository = appContainer.bookmarkRepository,
                    applicationScope = appContainer.applicationScope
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
