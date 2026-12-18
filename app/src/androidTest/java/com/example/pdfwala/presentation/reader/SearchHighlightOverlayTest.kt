package com.example.pdfwala.presentation.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.example.pdfwala.domain.model.NormalizedRect
import com.example.pdfwala.domain.model.PdfSearchMatch
import com.example.pdfwala.domain.model.PdfSearchResult
import com.example.pdfwala.domain.model.ThemeMode
import com.example.pdfwala.ui.theme.PDFwalaTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class SearchHighlightOverlayTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun searchHighlightCanvas_rendersGreenActiveAndYellowInactive_updatesOnNextPrevAndClears() {
        val matches = listOf(
            PdfSearchMatch(
                pageIndex = 0,
                matchIndexInPage = 0,
                globalMatchIndex = 1,
                startOffset = 0,
                endOffset = 5,
                bounds = listOf(NormalizedRect(0.10f, 0.20f, 0.40f, 0.35f))
            ),
            PdfSearchMatch(
                pageIndex = 0,
                matchIndexInPage = 1,
                globalMatchIndex = 2,
                startOffset = 10,
                endOffset = 15,
                bounds = listOf(NormalizedRect(0.55f, 0.55f, 0.85f, 0.70f))
            )
        )
        val matchesByPage = mapOf(0 to matches)

        var currentMatch by mutableIntStateOf(1)
        var searchActive by mutableStateOf(true)

        composeRule.setContent {
            PDFwalaTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                val density = LocalDensity.current
                val boxPx = with(density) { 200.dp.toPx() }
                Column {
                    ReaderSearchBar(
                        query = if (searchActive) "word" else "",
                        onQueryChanged = {},
                        onNextMatch = { currentMatch = if (currentMatch >= 2) 1 else currentMatch + 1 },
                        onPrevMatch = { currentMatch = if (currentMatch <= 1) 2 else currentMatch - 1 },
                        onCloseSearch = { searchActive = false },
                        currentMatchIndex = if (searchActive) currentMatch else 0,
                        totalMatches = if (searchActive) 2 else 0,
                        isSearching = false
                    )
                    Box(
                        modifier = Modifier
                            .size(200.dp)
                            .background(Color.White)
                            .testTag("highlight_canvas_host")
                    ) {
                        if (searchActive) {
                            val result = remember(currentMatch) {
                                PdfSearchResult("word", 2, matches, currentMatch)
                            }
                            SearchHighlightCanvas(
                                matchesByPage = matchesByPage,
                                currentMatchIndex = result.currentMatchIndex,
                                viewportWidthPx = boxPx,
                                viewportHeightPx = boxPx,
                                visiblePagesProvider = {
                                    listOf(VisiblePageBounds(0, 0f, 0f, boxPx, boxPx))
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
            }
        }

        composeRule.waitForIdle()
        val initialPixels = composeRule.onNodeWithTag("highlight_canvas_host").captureToImage().toPixelMap()
        val m1Initial = initialPixels[(initialPixels.width * 0.25f).toInt(), (initialPixels.height * 0.275f).toInt()]
        val m2Initial = initialPixels[(initialPixels.width * 0.70f).toInt(), (initialPixels.height * 0.625f).toInt()]

        assertIsGreenTint(m1Initial)
        assertIsYellowTint(m2Initial)

        // Tap Next -> Match 1 becomes yellow, Match 2 becomes green
        composeRule.onNodeWithContentDescription("Next match").performClick()
        composeRule.waitForIdle()
        val afterNextPixels = composeRule.onNodeWithTag("highlight_canvas_host").captureToImage().toPixelMap()
        val m1AfterNext = afterNextPixels[(afterNextPixels.width * 0.25f).toInt(), (afterNextPixels.height * 0.275f).toInt()]
        val m2AfterNext = afterNextPixels[(afterNextPixels.width * 0.70f).toInt(), (afterNextPixels.height * 0.625f).toInt()]

        assertIsYellowTint(m1AfterNext)
        assertIsGreenTint(m2AfterNext)

        // Tap Prev -> Match 1 becomes green again, Match 2 becomes yellow
        composeRule.onNodeWithContentDescription("Previous match").performClick()
        composeRule.waitForIdle()
        val afterPrevPixels = composeRule.onNodeWithTag("highlight_canvas_host").captureToImage().toPixelMap()
        val m1AfterPrev = afterPrevPixels[(afterPrevPixels.width * 0.25f).toInt(), (afterPrevPixels.height * 0.275f).toInt()]
        val m2AfterPrev = afterPrevPixels[(afterPrevPixels.width * 0.70f).toInt(), (afterPrevPixels.height * 0.625f).toInt()]

        assertIsGreenTint(m1AfterPrev)
        assertIsYellowTint(m2AfterPrev)

        // Close search -> highlights removed completely (back to pure white)
        composeRule.onNodeWithContentDescription("Close search").performClick()
        composeRule.waitForIdle()
        val clearedPixels = composeRule.onNodeWithTag("highlight_canvas_host").captureToImage().toPixelMap()
        val m1Cleared = clearedPixels[(clearedPixels.width * 0.25f).toInt(), (clearedPixels.height * 0.275f).toInt()]
        val m2Cleared = clearedPixels[(clearedPixels.width * 0.70f).toInt(), (clearedPixels.height * 0.625f).toInt()]

        assertIsWhite(m1Cleared)
        assertIsWhite(m2Cleared)
    }

    private fun assertIsGreenTint(color: Color) {
        // Blended over white: G stays near 1f (~0.85..1f), R and B drop significantly (R ~ 0.60, B ~ 0.73), G > R + 0.15f
        assertTrue("Expected green tint over white, got $color", color.green > color.red + 0.15f && color.green > 0.80f)
    }

    private fun assertIsYellowTint(color: Color) {
        // Blended over white: R and G remain near 1f (~0.95..1f), B drops significantly (B < 0.75)
        assertTrue("Expected yellow tint over white, got $color", color.red > 0.90f && color.green > 0.85f && color.blue < 0.75f)
    }

    private fun assertIsWhite(color: Color) {
        assertTrue("Expected pure white after clearing search, got $color", color.red > 0.98f && color.green > 0.98f && color.blue > 0.98f)
    }
}
