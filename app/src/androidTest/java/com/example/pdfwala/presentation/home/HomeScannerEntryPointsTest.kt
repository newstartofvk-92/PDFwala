package com.example.pdfwala.presentation.home

import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.pdfwala.domain.model.PdfDocument
import com.example.pdfwala.domain.model.PdfFolder
import com.example.pdfwala.domain.model.ThemeMode
import com.example.pdfwala.domain.repository.PdfRepository
import com.example.pdfwala.ui.theme.PDFwalaTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

private class InMemoryPdfRepository : PdfRepository {
    private val docs = MutableStateFlow<List<PdfDocument>>(emptyList())
    override fun getAllDocuments(): Flow<List<PdfDocument>> = docs
    override fun getRecentDocuments(limit: Int): Flow<List<PdfDocument>> = flowOf(emptyList())
    override fun getSavedFolders(): Flow<List<PdfFolder>> = flowOf(emptyList())
    override fun searchDocuments(query: String): Flow<List<PdfDocument>> = docs
    override suspend fun importSinglePdf(uri: Uri): PdfDocument? = null
    override suspend fun registerDocument(document: PdfDocument): PdfDocument = document
    override fun scanFolder(treeUri: Uri): Flow<Pair<Int, String>> = flowOf()
    override suspend fun rescanSavedFolder(folderUri: Uri): Int = 0
    override suspend fun getDocumentMetadata(uri: String): PdfDocument? = null
    override suspend fun markDocumentOpened(uri: String, timestamp: Long) = Unit
    override suspend fun openDocument(uri: String): PdfDocument? = null
    override suspend fun updateReadingPage(uri: String, page: Int) = Unit
    override suspend fun updatePageCount(uri: String, pageCount: Int) = Unit
    override suspend fun removeFolder(folderUri: String) = Unit
}

class HomeScannerEntryPointsTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun homeButtonAndNavigationDrawerItem_bothTriggerScanDocument() {
        var scanClickCount = 0
        var settingsClickCount = 0
        val homeViewModel = HomeViewModel(InMemoryPdfRepository())

        composeRule.setContent {
            PDFwalaTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                HomeScreen(
                    viewModel = homeViewModel,
                    onNavigateToSettings = { settingsClickCount++ },
                    onNavigateToReader = {},
                    onScanDocument = { scanClickCount++ }
                )
            }
        }

        // 1. Trigger via Home screen prominent Scan Document button (Scaffold node is index 0, Drawer node is index 1)
        composeRule.onAllNodesWithText("Scan Document")[0].assertIsDisplayed().performClick()
        assertEquals(1, scanClickCount)

        // 2. Open navigation drawer and trigger via drawer's Scan Document item
        composeRule.onNodeWithContentDescription("Open navigation menu").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Library").assertIsDisplayed()
        composeRule.onAllNodesWithText("Scan Document")[1].assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(2, scanClickCount)

        // 3. Verify Settings item in drawer also works
        composeRule.onNodeWithContentDescription("Open navigation menu").performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("Settings")[1].assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(1, settingsClickCount)
    }
}
