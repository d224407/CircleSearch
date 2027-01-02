@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package dev.app.circlesearch

import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import android.app.ActivityManager
import androidx.compose.runtime.key
import androidx.compose.runtime.setValue
import android.content.*
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Rect
import android.graphics.RectF
import android.net.Uri
import android.os.Bundle
import android.util.Patterns
import android.view.inputmethod.InputMethodManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import dev.app.circlesearch.data.DefaultLensRepository
import dev.app.circlesearch.data.DefaultSettingsRepository
import dev.app.circlesearch.data.LensRepository
import dev.app.circlesearch.ui.search.Failure
import dev.app.circlesearch.ui.search.Retry
import dev.app.circlesearch.ui.search.SearchUiState
import dev.app.circlesearch.ui.search.SearchViewModel
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.objects.ObjectDetection
import com.google.mlkit.vision.objects.defaults.ObjectDetectorOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import org.json.JSONTokener
import java.io.File
import java.util.Locale
import java.util.regex.Pattern
import kotlin.concurrent.thread
import kotlin.math.roundToInt

private const val AI_MODE = "udm=50"
private val LENS_TABS = listOf("udm=44", "udm=48", AI_MODE)
private val SAFE_VALUES = listOf("active", "off")

class SearchActivity : ComponentActivity() {
    private val ocr by lazy {
        TextRecognition.getClient(
            when (settings.settings.value.script) {
                1 -> ChineseTextRecognizerOptions.Builder().build()
                2 -> JapaneseTextRecognizerOptions.Builder().build()
                3 -> KoreanTextRecognizerOptions.Builder().build()
                4 -> DevanagariTextRecognizerOptions.Builder().build()
                else -> TextRecognizerOptions.DEFAULT_OPTIONS
            }
        )
    }
    private val lens: LensRepository = DefaultLensRepository()
    private val scanner by lazy { BarcodeScanning.getClient() }
    private lateinit var web: WebView
    private val settings by lazy {
        DefaultSettingsRepository(getSharedPreferences("settings", MODE_PRIVATE))
    }
    private var webGeneration by mutableIntStateOf(0)
    private var stamp = 0L
    private var preview by mutableStateOf<Hit?>(null)
    private var lensObjects = false
    private var lensWords = false
    private lateinit var select: SelectView
    private val input = TextFieldState()
    private val actions = mutableStateListOf<Pair<String, () -> Unit>>()
    private var lensUrl: String? = null
    private var session = 0
    private var screenUrl: String? = null
    private var lastCrop: Bitmap? = null
    private val viewModel by viewModels<SearchViewModel>()
    private val ui get() = viewModel.uiState.value
    private var awaiting = false
    private var verifying = false
    private var readJob: Job? = null
    private var readUrl: String? = null
    private val activityScope = MainScope()

    override fun onCreate(state: Bundle?) {
        // Light status icons over the dimmed screenshot
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        super.onCreate(state)
        val file = File(cacheDir, "screen.png")
        val screen = BitmapFactory.decodeFile(file.path)
        stamp = file.lastModified()
        if (screen == null) {
            debugLog("No screenshot file, closing")
            return finish()
        }
        debugLog("Screenshot ${describe(screen)}")
        web = createWeb()
        setContent {
            val options by settings.settings.collectAsStateWithLifecycle()
            AppTheme(options.theme, options.black) { SearchScreen(screen) }
        }
    }

    @Composable
    private fun SearchScreen(screen: Bitmap) {
        val ui by viewModel.uiState.collectAsStateWithLifecycle()
        val colors = MaterialTheme.colorScheme
        val view = remember {
            SelectView(
                this, screen, colors.primary.toArgb(), colors.tertiary.toArgb(),
                colors.surfaceContainerHigh.toArgb(), colors.onSurface.toArgb(),
                { analyze(screen, it) }, { showText(it) }
            ).also {
                select = it
                detect(screen, it)
                if (settings.settings.value.lens) lensDetect(screen, it)
                if (settings.settings.value.lensTranslate) viewModel.translationAvailable(true)
            }
        }
        val options by settings.settings.collectAsStateWithLifecycle()
        LaunchedEffect(Unit) {
            // The manifest hides the task; list it so a kept window can be reopened
            if (options.keepOpen) getSystemService(ActivityManager::class.java).appTasks
                .firstOrNull { it.taskInfo?.taskId == taskId }?.setExcludeFromRecents(false)
        }
        BackHandler(options.keepOpen) { close() }
        val sheet = rememberBottomSheetState(
            initialValue = SheetValue.PartiallyExpanded,
            enabledValues = setOf(SheetValue.PartiallyExpanded, SheetValue.Expanded)
        )
        val scope = rememberCoroutineScope()
        LaunchedEffect(ui.expand) { if (ui.expand > 0) sheet.expand() }
        if (BuildConfig.DEBUG) LaunchedEffect(sheet.currentValue, ui) {
            debugLog(
                "UI sheet=${sheet.currentValue} web=${ui.webShown} browsing=${ui.browsing} parsing=${ui.parsing} " +
                    "loading=${ui.loading} results=${ui.results?.size} failure=${ui.failure?.message}"
            )
        }
        BackHandler(sheet.currentValue == SheetValue.Expanded) {
            val url = ui.pageUrl
            if (ui.browsing && ui.tab != AI_MODE && url != null) load(url) else scope.launch { sheet.partialExpand() }
        }
        var header by remember { mutableIntStateOf(0) }
        val time by Launch.time()
        // The floating bar stays until there is something to show in the sheet
        val idle = !ui.webShown && !ui.loading && actions.isEmpty() && ui.failure == null
        val density = LocalDensity.current
        val bottom = WindowInsets.ime.union(WindowInsets.navigationBars).getBottom(density)
        preview?.let { hit ->
            PreviewSheet(
                hit = hit,
                related = ui.results.orEmpty().filter { it.image.isNotEmpty() && it.url != hit.url },
                onSelect = { preview = it },
                onOpen = { preview = null; this@SearchActivity.view(it.url) },
                onSearch = { searchPreview(it) },
                onDismiss = { preview = null }
            )
        }
        BottomSheetScaffold(
            scaffoldState = rememberBottomSheetScaffoldState(sheet),
            sheetPeekHeight = if (idle) 0.dp else with(density) { (header + bottom).toDp() },
            sheetDragHandle = null,
            containerColor = Color.Transparent,
            sheetContent = {
                Column(
                    Modifier.fillMaxWidth().onSizeChanged { header = it.height }
                        .then(if (options.fullResults && sheet.targetValue == SheetValue.Expanded) Modifier.statusBarsPadding() else Modifier)
                        .padding(horizontal = 16.dp).padding(bottom = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BottomSheetDefaults.DragHandle()
                    if (!idle) SearchField(screen, ui.thumbnail, Modifier.fillMaxWidth())
                    if (ui.pageUrl != null) Tabs(ui)
                    if (actions.isNotEmpty()) Actions()
                    ui.failure?.let { ErrorRow(it) }
                    if (ui.loading || ui.parsing) ContainedLoadingIndicator()
                }
                // The WebView stays attached as the engine; the grid covers it
                val height = if (options.fullResults) Modifier.weight(1f) else Modifier.fillMaxHeight(0.65f)
                if (ui.webShown) Box(Modifier.fillMaxWidth().then(height).clipToBounds()) {
                    key(webGeneration) { AndroidView({ web }, Modifier.fillMaxSize()) }
                    if (!ui.browsing) Surface(Modifier.fillMaxSize(), color = colors.surfaceContainerLow) {
                        ui.results?.let { list ->
                            ResultList(
                                list, ui.answer, options, Modifier.fillMaxSize(),
                                onOpen = { hit ->
                                    preview = hit.takeIf { it.image.isNotEmpty() }
                                    if (hit.image.isEmpty()) this@SearchActivity.view(hit.url)
                                },
                                onLink = { this@SearchActivity.view(it) }
                            )
                        }
                    }
                }
                Spacer(Modifier.height(with(density) { bottom.toDp() }))
            }
        ) {
            Box(Modifier.fillMaxSize()) {
                AndroidView({ view }, Modifier.fillMaxSize(), update = { it.time = time })
                if (Launch.barVisible(time)) {
                    TopBar(screen, ui)
                    if (idle) FloatingBar(screen, ui, time, bottom)
                }
            }
        }
    }

    @Composable
    private fun BoxScope.FloatingBar(screen: Bitmap, state: SearchUiState, time: Float, bottom: Int) {
        val density = LocalDensity.current
        var width by remember { mutableIntStateOf(resources.displayMetrics.widthPixels) }
        val unit = width / 216f
        // Clipped at the bottom inset so the bar rises from behind the navigation bar
        Box(
            Modifier.fillMaxSize().onSizeChanged { width = it.width }
                .padding(bottom = with(density) { bottom.toDp() }).clipToBounds()
        ) {
            Row(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .offset { IntOffset(0, (Launch.barDrop(time) * unit).roundToInt()) }
                    .padding(horizontal = with(density) { (Launch.barInset(time) * unit).toDp() })
                    .padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SearchField(screen, state.thumbnail, Modifier.weight(1f))
                FilledTonalIconButton(onClick = { searchSong() }, shapes = IconButtonDefaults.shapes()) {
                    Icon(painterResource(R.drawable.ic_music), "Search song")
                }
                FilledTonalIconButton(
                    onClick = { translateScreen(screen) }, shapes = IconButtonDefaults.shapes(),
                    enabled = state.canTranslate && !state.translating
                ) {
                    if (state.translating) LoadingIndicator()
                    else Icon(painterResource(R.drawable.ic_translate), state.translateLabel)
                }
            }
        }
    }

    @Composable
    private fun BoxScope.TopBar(screen: Bitmap, state: SearchUiState) {
        var menu by remember { mutableStateOf(false) }
        fun pick(action: () -> Unit) {
            menu = false
            action()
        }
        Row(
            Modifier.align(Alignment.TopCenter).fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.6f), Color.Transparent)))
                .statusBarsPadding().padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { close() }, shapes = IconButtonDefaults.shapes()) {
                Icon(painterResource(R.drawable.ic_close), "Close", tint = Color.White)
            }
            Text(
                stringResource(R.string.app_name), Modifier.weight(1f), color = Color.White,
                textAlign = TextAlign.Center, style = MaterialTheme.typography.titleLarge
            )
            Box {
                IconButton(onClick = { menu = true }, shapes = IconButtonDefaults.shapes()) {
                    Icon(painterResource(R.drawable.ic_more), "More", tint = Color.White)
                }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(state.translateLabel) }, enabled = state.canTranslate && !state.translating,
                        onClick = { pick { translateScreen(screen) } }
                    )
                    DropdownMenuItem(text = { Text("Search song") }, onClick = { pick { searchSong() } })
                    val safeMode = settings.settings.collectAsStateWithLifecycle().value.safeSearch
                    stringArrayResource(R.array.safe_search_modes).forEachIndexed { mode, name ->
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.safe_search_mode, name)) },
                            trailingIcon = {
                                if (mode == safeMode) Icon(painterResource(R.drawable.ic_check), null)
                            },
                            onClick = { pick { setSafeSearch(mode) } }
                        )
                    }
                    DropdownMenuItem(text = { Text("Settings") }, onClick = {
                        pick {
                            startActivity(Intent(this@SearchActivity, MainActivity::class.java))
                            finish()
                        }
                    })
                    if (BuildConfig.DEBUG) {
                        DropdownMenuItem(
                            text = { Text("Save page") }, enabled = state.pageUrl != null && !state.parsing,
                            onClick = { pick { savePage() } }
                        )
                        DropdownMenuItem(text = { Text("Save log") }, onClick = { pick { saveLog() } })
                    }
                }
            }
        }
    }

    @Composable
    private fun SearchField(screen: Bitmap, thumbnail: ImageBitmap?, modifier: Modifier) = TextField(
        state = input,
        modifier = modifier,
        placeholder = { Text(if (thumbnail == null) "Search" else "Add to your search", maxLines = 1) },
        leadingIcon = {
            thumbnail?.let {
                Image(it, null, Modifier.size(32.dp).clip(MaterialTheme.shapes.small), contentScale = ContentScale.Crop)
            } ?: Icon(painterResource(R.drawable.ic_search), null)
        },
        trailingIcon = {
            IconButton(onClick = {
                select.selection = null
                analyze(screen, Rect(0, 0, screen.width, screen.height))
            }) { Icon(painterResource(R.drawable.ic_fullscreen), "Search full screen") }
        },
        lineLimits = TextFieldLineLimits.SingleLine,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        onKeyboardAction = { submit() },
        shape = CircleShape,
        colors = TextFieldDefaults.colors(
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent
        )
    )

    @Composable
    private fun Actions() = Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        actions.forEach { (label, onClick) ->
            FilledTonalButton(onClick = onClick, shapes = ButtonDefaults.shapes()) { Text(label) }
        }
    }

    @Composable
    private fun Tabs(state: SearchUiState) = Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
    ) {
        val tabs = if (state.lensPage) listOf("All" to "udm=26", "Visual" to "udm=44", "Exact" to "udm=48", "AI Mode" to AI_MODE)
        else listOf(
            "All" to null, "AI Mode" to AI_MODE, "Images" to "udm=2", "Shopping" to "udm=28", "Videos" to "udm=7",
            "News" to "tbm=nws", "Short videos" to "udm=short_vids", "Forums" to "udm=forums",
            "Web" to "udm=web", "Books" to "udm=books"
        )
        tabs.forEachIndexed { index, (label, udm) ->
            ToggleButton(
                checked = state.tab == udm,
                onCheckedChange = { openTab(udm) },
                shapes = if (index == 0) ButtonGroupDefaults.connectedLeadingButtonShapes()
                else if (index == tabs.lastIndex && !BuildConfig.DEBUG) ButtonGroupDefaults.connectedTrailingButtonShapes()
                else ButtonGroupDefaults.connectedMiddleButtonShapes()
            ) { Text(label) }
        }
        if (BuildConfig.DEBUG) ToggleButton(
            checked = state.browsing && state.tab != AI_MODE,
            onCheckedChange = { toggleWeb() },
            shapes = ButtonGroupDefaults.connectedTrailingButtonShapes()
        ) { Text("Web page") }
    }

    @Composable
    private fun ErrorRow(error: Failure) = Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(error.message, color = MaterialTheme.colorScheme.error)
        TextButton(onClick = { retry(error.retry) }, shapes = ButtonDefaults.shapes()) { Text(error.retry.label) }
    }

    private fun retry(action: Retry) {
        viewModel.clearFailure()
        when (action) {
            Retry.RESULTS -> ui.pageUrl?.let { load(it) }
            Retry.PAGE -> web.reload()
            Retry.IMAGE -> lastCrop?.let { searchImage(it, session) }
            Retry.VERIFY -> {
                ui.pageUrl?.let { browse(it) }
                verifying = true
            }
        }
    }

    private fun createWeb(): WebView = WebView(this).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        enableDebugging()
        // Scrolling the page must not drag the sheet
        setOnTouchListener { v, _ -> v.parent.requestDisallowInterceptTouchEvent(true); false }
        webViewClient = object : WebViewClient() {
            // Block intent: and other non-web schemes
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (request.isForMainFrame) viewModel.clearFailure()
                return request.url.scheme !in listOf("http", "https")
            }

            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                debugLog("Page started: $url")
            }

            override fun onReceivedHttpError(
                view: WebView, request: WebResourceRequest, response: android.webkit.WebResourceResponse
            ) {
                if (request.isForMainFrame) debugLog("Page HTTP ${response.statusCode}: ${request.url}")
            }

            override fun onRenderProcessGone(view: WebView, detail: android.webkit.RenderProcessGoneDetail): Boolean {
                // Returning false would kill the app, so replace the dead view
                (view.parent as? android.view.ViewGroup)?.removeView(view)
                view.destroy()
                web = createWeb()
                webGeneration++
                awaiting = false
                readJob?.cancel()
                viewModel.pageFailed(Failure("Page failed to load", Retry.RESULTS))
                debugLog("WebView renderer gone, crashed=${detail.didCrash()}")
                return true
            }

            // Reading starts with the first paint instead of the last subresource
            override fun onPageCommitVisible(view: WebView, url: String) {
                if (awaiting && Uri.parse(url).path == "/search") read()
            }

            override fun onPageFinished(view: WebView, url: String) {
                debugLog("Page finished: $url, title=${view.title}")
                val path = Uri.parse(url).path.orEmpty()
                if (awaiting && path == "/search") {
                    // A redirect finishes with another address and restarts the read
                    if (readUrl != url) read()
                } else if (awaiting && path.startsWith("/sorry")) {
                    awaiting = false
                    readJob?.cancel()
                    viewModel.pageFailed(Failure("Too many requests", Retry.VERIFY))
                } else if (verifying && Uri.parse(url).path == "/search") {
                    // The captcha is solved, so go back to the parsed grid
                    verifying = false
                    ui.pageUrl?.let { load(it) }
                }
            }

            // Only shown pages end up here: captcha and the debug web view
            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) {
                    debugLog("Page error ${error.errorCode} ${error.description}: ${request.url}")
                    val retry = awaiting
                    awaiting = false
                    readJob?.cancel()
                    val action = if (retry) Retry.RESULTS else Retry.PAGE
                    viewModel.pageFailed(Failure("Page failed to load", action))
                }
            }
        }
    }

    // The page is loaded behind the grid, then parsed
    private fun load(target: String) {
        val url = withSafeSearch(target)
        debugLog("Load: $url")
        verifying = false
        readJob?.cancel()
        val uri = Uri.parse(url)
        val lensPage = uri.getQueryParameter("vsrid") != null
        val tab = listOf("udm", "tbm").firstNotNullOfOrNull { key -> uri.getQueryParameter(key)?.let { "$key=$it" } }
            ?: if (lensPage) "udm=26" else null
        viewModel.pageLoading(url, tab, lensPage)
        if (tab == AI_MODE) return browse(url)
        awaiting = true
        readUrl = null
        web.loadUrl(url)
        readJob = activityScope.launch {
            delay(20_000)
            awaiting = false
            viewModel.pageFailed(Failure("Connection timed out"))
        }
    }

    // Replaces any earlier value, so a changed mode also applies to the current page
    private fun withSafeSearch(url: String): String {
        val uri = Uri.parse(url)
        val target = uri.buildUpon().clearQuery()
        uri.queryParameterNames.filter { it != "safe" }.forEach { name ->
            uri.getQueryParameters(name).forEach { target.appendQueryParameter(name, it) }
        }
        SAFE_VALUES.getOrNull(settings.settings.value.safeSearch - 1)
            ?.let { target.appendQueryParameter("safe", it) }
        return target.build().toString()
    }

    private fun setSafeSearch(mode: Int) {
        settings.update { it.copy(safeSearch = mode) }
        ui.pageUrl?.let { load(it) }
    }

    private fun browse(url: String) {
        debugLog("Browse: $url")
        readJob?.cancel()
        awaiting = false
        viewModel.browsing()
        web.loadUrl(url)
    }

    private fun openTab(param: String?) {
        load(withTab(ui.pageUrl ?: return, param))
        viewModel.selectTab(param)
    }

    // udm or tbm selects the result tab
    private fun withTab(url: String, param: String?): String {
        val uri = Uri.parse(url)
        val target = uri.buildUpon().clearQuery()
        uri.queryParameterNames.filter { it != "udm" && it != "tbm" }
            .forEach { target.appendQueryParameter(it, uri.getQueryParameter(it)) }
        param?.let { target.appendQueryParameter(it.substringBefore('='), it.substringAfter('=')) }
        return target.build().toString()
    }

    private fun toggleWeb() {
        val url = ui.pageUrl ?: return
        if (ui.browsing) load(url) else browse(url)
    }

    // Results are shown as soon as they are parsed, then completed
    private fun read() {
        val url = ui.pageUrl ?: return
        readUrl = web.url
        readJob?.cancel()
        readJob = activityScope.launch {
            var shown = emptyList<Hit>()
            var same = 0
            var attempts = 0
            while (attempts++ < 48) {
                val next = parseResults(evaluate(PARSE_SHOWN_SCRIPT))
                same = if (next.isNotEmpty() && next.size == shown.size) same + 1 else 0
                shown = next
                if (shown.isNotEmpty()) viewModel.resultsRead(shown.distinctBy { it.url })
                if (same > 0 && (same > 3 || isTrue("document.readyState === 'complete'"))) break
                delay(250)
            }
            // The served HTML of the settled page adds cards not drawn yet
            web.evaluateJavascript(fetchScript(web.url ?: url), null)
            var waits = 0
            while (waits++ < 40 && !isTrue("window.done === true")) {
                readAnswer()
                delay(250)
            }
            val served = parseResults(evaluate(PARSE_SCRIPT))
            val list = (shown + served)
                .groupBy { Triple(it.title, it.source, it.price) }.values
                .map { group -> group.firstOrNull { it.image.isNotEmpty() } ?: group.first() }
                .distinctBy { it.url }
            debugLog("Results: shown=${shown.size}, served=${served.size}, total=${list.size}, $url")
            awaiting = false
            if (list.isEmpty()) return@launch viewModel.pageFailed(Failure("No matches found"))
            viewModel.resultsRead(list)
            // The AI answer is streamed in after the page, so wait until it stops growing
            var answer = ""
            var polls = 0
            while (polls++ < 20) {
                val next = readAnswer()
                if (next.isNotEmpty() && next == answer) break
                answer = next
                delay(500)
            }
        }
    }

    private suspend fun readAnswer(): String {
        val answer = parseText(evaluate(ANSWER_SCRIPT))
        if (answer.isNotEmpty()) viewModel.answerRead(answer)
        return answer
    }

    // Served HTML is what the parser reads; the shown page differs from it
    private fun savePage() {
        val url = ui.pageUrl ?: return
        val name = "cts-${ui.tab?.substringAfter('=') ?: "all"}"
        activityScope.launch {
            web.evaluateJavascript(fetchScript(url), null)
            var attempts = 0
            while (attempts++ < 60 && !isTrue("window.done === true")) delay(250)
            var saved = saveHtml("$name-served.html", "window.raw")
            saved = saveHtml("$name-shown.html", "document") && saved
            toast(if (saved) "Saved to Download" else "Save failed")
        }
    }

    private suspend fun saveHtml(name: String, source: String): Boolean {
        val value = evaluate("$source && $source.documentElement.outerHTML")
        val html = runCatching { JSONTokener(value).nextValue() as String }.getOrNull() ?: return false
        return saveDownload(this, name, "text/html", html)
    }

    private fun saveLog() {
        thread {
            val saved = runCatching { saveDownload(this, "cts-log.txt", "text/plain", readLog()) }
            runOnUiThread { toast(if (saved.getOrDefault(false)) "Saved to Download" else "Save failed") }
        }
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

    private suspend fun isTrue(script: String) = evaluate(script) == "true"

    // Cancellable, so a replaced search cannot publish what it was reading
    private suspend fun evaluate(script: String): String = suspendCancellableCoroutine { next ->
        web.evaluateJavascript(script) { next.resume(it) }
    }

    // Text refines the image results when there are any
    private fun submit() {
        val query = Uri.encode(input.text.toString().trim())
        if (query.isEmpty()) return
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(window.decorView.windowToken, 0)
        val image = lensUrl
        load(
            if (image == null) "https://www.google.com/search?q=$query"
            else Uri.parse(image).buildUpon().encodedQuery(Uri.parse(image).encodedQuery + "&q=$query").toString()
        )
    }

    // Song search is handled by the Google app
    private fun searchSong() {
        runCatching { startActivity(Intent("com.google.android.googlequicksearchbox.MUSIC_SEARCH")) }
            .onFailure { Toast.makeText(this, "Google app not available", Toast.LENGTH_SHORT).show() }
    }

    // Replaces the on-device boxes when Lens answers
    private fun lensDetect(screen: Bitmap, select: SelectView) {
        val agent = web.settings.userAgentString
        val width = resources.displayMetrics.widthPixels
        val height = resources.displayMetrics.heightPixels
        activityScope.launch {
            val upload = attempt { lens.upload(screen, agent, width, height) }
            val result = upload.mapCatching { lens.metadata(it, agent) }
                .onFailure {
                    if (it is CancellationException) throw it
                    debugLog("Lens detection failed", it)
                }
            screenUrl = upload.getOrNull()
            val data = result.getOrNull() ?: return@launch
            fun RectF.scaled() = Rect(
                (left * screen.width).toInt(), (top * screen.height).toInt(),
                (right * screen.width).toInt(), (bottom * screen.height).toInt()
            )
            if (data.objects.isNotEmpty()) {
                lensObjects = true
                select.objects = data.objects.map { it.scaled() }
            }
            if (data.words.isNotEmpty()) {
                lensWords = true
                var line = 0
                var last: Rect? = null
                select.words = data.words.map { (text, box) ->
                    val r = box.scaled()
                    if (last?.let { r.centerY() > it.bottom || r.centerY() < it.top } != false) line++
                    last = r
                    Word(text, r, line)
                }
                viewModel.translationAvailable(true)
            }
        }
    }

    private fun searchImage(crop: Bitmap, current: Int) {
        val agent = web.settings.userAgentString
        val width = resources.displayMetrics.widthPixels
        val height = resources.displayMetrics.heightPixels
        viewModel.uploadStarted()
        activityScope.launch {
            val result = attempt { lens.upload(crop, agent, width, height) }
            if (current != session) return@launch
            result.onSuccess {
                viewModel.uploadFinished()
                lensUrl = it
                // The upload answers with the All tab
                val tab = LENS_TABS.getOrNull(settings.settings.value.lensTab - 1)
                load(if (tab == null) it else withTab(it, tab))
            }.onFailure {
                debugLog("Upload failed", it)
                viewModel.uploadFinished(Failure(errorMessage(it), Retry.IMAGE))
            }
        }
    }

    // Like runCatching, but lets cancellation through
    private suspend fun <T> attempt(block: suspend () -> T): Result<T> =
        runCatching { block() }.onFailure { if (it is CancellationException) throw it }

    private fun detect(screen: Bitmap, select: SelectView) {
            val options = ObjectDetectorOptions.Builder()
                .setDetectorMode(ObjectDetectorOptions.SINGLE_IMAGE_MODE)
                .enableMultipleObjects().build()
            val detector = ObjectDetection.getClient(options)
            detector.process(InputImage.fromBitmap(screen, 0))
                .addOnSuccessListener { found -> if (!lensObjects) select.objects = found.map { it.boundingBox } }
                .addOnCompleteListener { detector.close() }
            ocr.process(InputImage.fromBitmap(screen, 0)).addOnSuccessListener { result ->
                if (lensWords) return@addOnSuccessListener
                var line = 0
                select.words = result.textBlocks.flatMap { it.lines }.flatMap { l ->
                    line++
                    l.elements.mapNotNull { e -> e.boundingBox?.let { Word(e.text, it, line) } }
                }
                viewModel.translationAvailable(select.words.isNotEmpty())
            }
    }

    private fun searchPreview(picture: ImageBitmap) {
        val image = picture.asAndroidBitmap()
        preview = null
        analyze(image, Rect(0, 0, image.width, image.height))
    }

    private fun close() {
        if (settings.settings.value.keepOpen) moveTaskToBack(true) else finish()
    }

    private fun analyze(screen: Bitmap, r: Rect) {
        val current = ++session
        val crop = Bitmap.createBitmap(screen, r.left, r.top, r.width(), r.height())
        actions.clear()
        readJob?.cancel()
        awaiting = false
        lastCrop = crop
        viewModel.imageSelected(crop.asImageBitmap())
        searchImage(crop, current)
        // Text is picked on the screen itself, so the crop is only scanned for codes
        val image = InputImage.fromBitmap(crop, 0)
        scanner.process(image).addOnSuccessListener { codes ->
            val code = codes.firstOrNull() ?: return@addOnSuccessListener
            val value = code.rawValue
            if (current != session || value == null) return@addOnSuccessListener
            codeAction(code)?.let { (label, intent) -> add(label) { launch(intent) } }
            if (value.startsWith("http://") || value.startsWith("https://")) add("Open QR link") { view(value) }
        }
    }

    private fun launch(intent: Intent) {
        runCatching { startActivity(intent) }
            .onFailure { Toast.makeText(this, "No app can handle this", Toast.LENGTH_SHORT).show() }
    }

    private fun translateScreen(screen: Bitmap) {
        if (select.labels.isNotEmpty() || select.translated != null) {
            select.labels = emptyList()
            select.translated = null
            viewModel.originalShown()
            return
        }
        viewModel.translationStarted()
        if (settings.settings.value.lensTranslate) translateWithLens(screen) else translateOnDevice()
    }

    private fun translateWithLens(screen: Bitmap) {
        val agent = web.settings.userAgentString
        val width = resources.displayMetrics.widthPixels
        val height = resources.displayMetrics.heightPixels
        val target = settings.settings.value.target ?: Locale.getDefault().language
        val uploaded = screenUrl
        activityScope.launch {
            attempt {
                val url = uploaded ?: lens.upload(screen, agent, width, height)
                url to lens.translate(url, target, agent)
            }.onSuccess { (url, image) ->
                screenUrl = url
                select.translated = image
                viewModel.translationFinished(true)
            }.onFailure {
                debugLog("Lens translation failed", it)
                // A stale upload session is replaced on the next try
                screenUrl = null
                toast("Lens translation failed, using on-device")
                translateOnDevice()
            }
        }
    }

    private fun translateOnDevice() {
        translateLines(select.words, settings.settings.value.target) { result ->
            if (isDestroyed) return@translateLines
            select.labels = result.orEmpty()
            viewModel.translationFinished(result != null)
        }
    }

    private fun showText(text: String) {
        session++
        lensUrl = null
        readJob?.cancel()
        awaiting = false
        viewModel.textSelected()
        input.setTextAndPlaceCursorAtEnd(text)
        actions.clear()
        addText(text)
    }

    private fun addText(text: String) {
        add("Search") { lensUrl = null; input.setTextAndPlaceCursorAtEnd(text); submit() }
        add("Copy") {
            getSystemService(ClipboardManager::class.java)
                .setPrimaryClip(ClipData.newPlainText("text", text))
        }
        find(Patterns.PHONE, text)?.takeIf { p -> p.count { it.isDigit() } >= 8 }
            ?.let { add("Call") { view("tel:" + Uri.encode(it)) } }
        find(Patterns.EMAIL_ADDRESS, text)?.let { add("Email") { view("mailto:$it") } }
        find(Patterns.WEB_URL, text)?.let {
            add("Open link") { view(if (it.startsWith("http")) it else "https://$it") }
        }
        add("Map") { view("geo:0,0?q=" + Uri.encode(text)) }
    }

    private fun find(pattern: Pattern, text: String) =
        pattern.matcher(text).let { if (it.find()) it.group() else null }

    private fun add(label: String, onClick: () -> Unit) {
        actions.add(label to onClick)
    }

    private fun view(url: String) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    }

    override fun onDestroy() {
        activityScope.cancel()
        if (::web.isInitialized) web.destroy()
        ocr.close()
        scanner.close()
        // Kept across recreation; a newer capture must survive
        val file = File(cacheDir, "screen.png")
        if (isFinishing && file.lastModified() == stamp) file.delete()
        super.onDestroy()
    }
}
