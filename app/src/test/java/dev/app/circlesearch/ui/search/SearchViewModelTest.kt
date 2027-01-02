package dev.app.circlesearch.ui.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchViewModelTest {
    private val viewModel = SearchViewModel()
    private val state get() = viewModel.uiState.value

    @Test
    fun loadingAPageOpensTheSheetAndStartsParsing() {
        viewModel.pageLoading("https://example.com", tab = "udm=2", lensPage = false)

        assertTrue(state.webShown)
        assertTrue(state.parsing)
        assertEquals("udm=2", state.tab)
        assertEquals(1, state.expand)
    }

    @Test
    fun onlyTheFirstResultsOpenTheSheet() {
        viewModel.pageLoading("https://example.com", tab = null, lensPage = false)

        viewModel.resultsRead(emptyList())
        viewModel.resultsRead(emptyList())

        assertEquals(2, state.expand)
    }

    @Test
    fun failureStopsParsing() {
        viewModel.pageLoading("https://example.com", tab = null, lensPage = false)

        viewModel.pageFailed(Failure("Connection timed out"))

        assertFalse(state.parsing)
        assertEquals(Retry.RESULTS, state.failure?.retry)
    }

    @Test
    fun selectingTextClearsThePage() {
        viewModel.pageLoading("https://example.com", tab = null, lensPage = false)

        viewModel.textSelected()

        assertNull(state.pageUrl)
        assertFalse(state.parsing)
    }

    @Test
    fun translationResultSetsTheLabel() {
        viewModel.translationStarted()

        viewModel.translationFinished(success = false)

        assertFalse(state.translating)
        assertEquals("Translation unavailable", state.translateLabel)
    }
}
