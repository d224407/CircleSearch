package dev.app.circlesearch.ui.search

import androidx.compose.ui.graphics.ImageBitmap
import dev.app.circlesearch.Hit

enum class Retry(val label: String) { RESULTS("Retry"), PAGE("Retry"), IMAGE("Retry"), VERIFY("Verify") }

data class Failure(val message: String, val retry: Retry = Retry.RESULTS)

data class SearchUiState(
    val loading: Boolean = false,
    val webShown: Boolean = false,
    // Bumped each time the sheet should open
    val expand: Int = 0,
    val canTranslate: Boolean = false,
    val translating: Boolean = false,
    val translateLabel: String = "Translate screen",
    val failure: Failure? = null,
    val results: List<Hit>? = null,
    val tab: String? = null,
    val lensPage: Boolean = false,
    val pageUrl: String? = null,
    val browsing: Boolean = false,
    val parsing: Boolean = false,
    val translation: String? = null,
    val thumbnail: ImageBitmap? = null
)
