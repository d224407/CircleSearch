package dev.app.circlesearch.ui.search

import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.ViewModel
import dev.app.circlesearch.Hit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class SearchViewModel : ViewModel() {
    private val state = MutableStateFlow(SearchUiState())
    val uiState = state.asStateFlow()

    fun pageLoading(url: String, tab: String?, lensPage: Boolean) = state.update {
        it.copy(
            webShown = true, browsing = false, failure = null, results = null, answer = "",
            parsing = true, pageUrl = url, tab = tab, lensPage = lensPage, expand = it.expand + 1
        )
    }

    fun selectTab(tab: String?) = state.update { it.copy(tab = tab) }

    fun browsing() = state.update { it.copy(parsing = false, browsing = true, failure = null) }

    fun pageFailed(failure: Failure) = state.update { it.copy(parsing = false, failure = failure) }

    fun resultsRead(results: List<Hit>) = state.update {
        // Later, fuller lists must not reopen a sheet the user has lowered
        it.copy(parsing = false, results = results, expand = if (it.results == null) it.expand + 1 else it.expand)
    }

    fun clearFailure() = state.update { it.copy(failure = null) }

    fun imageSelected(thumbnail: ImageBitmap?) = state.update {
        it.copy(thumbnail = thumbnail, results = null, answer = "", pageUrl = null, parsing = false)
    }

    fun textSelected() = state.update {
        it.copy(
            loading = false, browsing = false, parsing = false, pageUrl = null,
            thumbnail = null, results = null, answer = "", failure = null
        )
    }

    fun uploadStarted() = state.update { it.copy(loading = true, failure = null) }

    fun uploadFinished(failure: Failure? = null) = state.update {
        it.copy(loading = false, failure = failure ?: it.failure)
    }

    fun answerRead(answer: String) = state.update { it.copy(answer = answer) }

    fun translationAvailable(available: Boolean) = state.update { it.copy(canTranslate = available) }

    fun translationStarted() = state.update { it.copy(translating = true, translateLabel = "Translating\u2026") }

    fun translationFinished(success: Boolean) = state.update {
        it.copy(translating = false, translateLabel = if (success) "Show original" else "Translation unavailable")
    }

    fun originalShown() = state.update { it.copy(translateLabel = "Translate screen") }
}
