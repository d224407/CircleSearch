@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package dev.app.circlesearch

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
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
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
    private var lensObjects = false
    private var lensWords = false
    private lateinit var select: SelectView
    private val input = TextFieldState()
    private val actions = mutableStateListOf<Pair<String, () -> Unit>>()
    private var lensUrl: String? = null
    private var session = 0
    private var loading by mutableStateOf(false)
    private var webShown by mutableStateOf(false)
    private var expand by mutableIntStateOf(0)
    private var canTranslate by mutableStateOf(false)
    private var translateLabel by mutableStateOf("Translate screen")
    private var translating by mutableStateOf(false)
    private var screenUrl: String? = null
    private var failure by mutableStateOf<Failure?>(null)
    private var results by mutableStateOf<List<Hit>?>(null)
    private var tab by mutableStateOf<String?>(null)
    private var lensPage by mutableStateOf(false)
    private var pageUrl by mutableStateOf<String?>(null)
    private var browsing by mutableStateOf(false)
    private var parsing by mutableStateOf(false)
    private var translation by mutableStateOf<String?>(null)
    private var awaiting = false
    private var verifying = false
    private var readJob: Job? = null
    private val activityScope = MainScope()
    private var thumbnail by mutableStateOf<ImageBitmap?>(null)

    override fun onCreate(state: Bundle?) {
        // Light status icons over the dimmed screenshot
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        super.onCreate(state)
        val screen = BitmapFactory.decodeFile(File(cacheDir, "screen.png").path)
        if (screen == null) {
            debugLog("No screenshot file, closing")
            return finish()
        }
        debugLog("Screenshot ${describe(screen)}")
        File(cacheDir, "screen.png").delete()
        web = createWeb()
        setContent { AppTheme { SearchScreen(screen) } }
    }

    @Composable
    private fun SearchScreen(screen: Bitmap) {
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
                if (settings.settings.value.lensTranslate) canTranslate = true
            }
        }
        val sheet = rememberBottomSheetState(
            initialValue = SheetValue.PartiallyExpanded,
            enabledValues = setOf(SheetValue.PartiallyExpanded, SheetValue.Expanded)
        )
        val scope = rememberCoroutineScope()
        LaunchedEffect(expand) { if (expand > 0) sheet.expand() }
        if (BuildConfig.DEBUG) LaunchedEffect(sheet.currentValue, webShown, browsing, parsing, loading, results, failure) {
            debugLog(
                "UI sheet=${sheet.currentValue} web=$webShown browsing=$browsing parsing=$parsing " +
                    "loading=$loading results=${results?.size} failure=${failure?.message}"
            )
        }
        BackHandler(sheet.currentValue == SheetValue.Expanded) {
            val url = pageUrl
            if (browsing && tab != AI_MODE && url != null) load(url) else scope.launch { sheet.partialExpand() }
        }
        var header by remember { mutableIntStateOf(0) }
        val time by Launch.time()
        // The floating bar stays until there is something to show in the sheet
        val idle = !webShown && !loading && actions.isEmpty() && failure == null
        val density = LocalDensity.current
        val bottom = WindowInsets.ime.union(WindowInsets.navigationBars).getBottom(density)
        BottomSheetScaffold(
            scaffoldState = rememberBottomSheetScaffoldState(sheet),
            sheetPeekHeight = if (idle) 0.dp else with(density) { (header + bottom).toDp() },
            sheetDragHandle = null,
            containerColor = Color.Transparent,
            sheetContent = {
                Column(
                    Modifier.fillMaxWidth().onSizeChanged { header = it.height }
                        .padding(horizontal = 16.dp).padding(bottom = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BottomSheetDefaults.DragHandle()
                    if (!idle) SearchField(screen, Modifier.fillMaxWidth())
                    if (pageUrl != null) Tabs()
                    if (actions.isNotEmpty()) Actions()
                    translation?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
                    failure?.let { ErrorRow(it) }
                    if (loading || parsing) ContainedLoadingIndicator()
                }
                // The WebView stays attached as the engine; the grid covers it
                if (webShown) Box(Modifier.fillMaxWidth().fillMaxHeight(0.65f).clipToBounds()) {
                    AndroidView({ web }, Modifier.fillMaxSize())
                    if (!browsing) Surface(Modifier.fillMaxSize(), color = colors.surfaceContainerLow) {
                        results?.let { list ->
                            ResultList(list, Modifier.fillMaxSize()) { this@SearchActivity.view(it) }
                        }
                    }
                }
                Spacer(Modifier.height(with(density) { bottom.toDp() }))
            }
        ) {
            Box(Modifier.fillMaxSize()) {
                AndroidView({ view }, Modifier.fillMaxSize(), update = { it.time = time })
                if (Launch.barVisible(time)) {
                    TopBar(screen)
                    if (idle) FloatingBar(screen, time, bottom)
                }
            }
        }
    }

    @Composable
    private fun BoxScope.FloatingBar(screen: Bitmap, time: Float, bottom: Int) {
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
                SearchField(screen, Modifier.weight(1f))
                FilledTonalIconButton(onClick = { searchSong() }, shapes = IconButtonDefaults.shapes()) {
                    Icon(painterResource(R.drawable.ic_music), "Search song")
                }
                FilledTonalIconButton(
                    onClick = { translateScreen(screen) }, shapes = IconButtonDefaults.shapes(),
                    enabled = canTranslate && !translating
                ) {
                    if (translating) LoadingIndicator()
                    else Icon(painterResource(R.drawable.ic_translate), translateLabel)
                }
            }
        }
    }

    @Composable
    private fun BoxScope.TopBar(screen: Bitmap) {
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
            IconButton(onClick = { finish() }, shapes = IconButtonDefaults.shapes()) {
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
                        text = { Text(translateLabel) }, enabled = canTranslate && !translating,
                        onClick = { pick { translateScreen(screen) } }
                    )
                    DropdownMenuItem(text = { Text("Search song") }, onClick = { pick { searchSong() } })
                    DropdownMenuItem(text = { Text("Settings") }, onClick = {
                        pick {
                            startActivity(Intent(this@SearchActivity, MainActivity::class.java))
                            finish()
                        }
                    })
                    if (BuildConfig.DEBUG) {
                        DropdownMenuItem(
                            text = { Text("Save page") }, enabled = pageUrl != null && !parsing,
                            onClick = { pick { savePage() } }
                        )
                        DropdownMenuItem(text = { Text("Save log") }, onClick = { pick { saveLog() } })
                    }
                }
            }
        }
    }

    @Composable
    private fun SearchField(screen: Bitmap, modifier: Modifier) = TextField(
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
    private fun Tabs() = Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
    ) {
        val tabs = if (lensPage) listOf("All" to "udm=26", "Visual" to "udm=44", "Exact" to "udm=48", "AI Mode" to AI_MODE)
        else listOf(
            "All" to null, "AI Mode" to AI_MODE, "Images" to "udm=2", "Shopping" to "udm=28", "Videos" to "udm=7",
            "News" to "tbm=nws", "Short videos" to "udm=short_vids", "Forums" to "udm=forums",
            "Web" to "udm=web", "Books" to "udm=books"
        )
        tabs.forEachIndexed { index, (label, udm) ->
            ToggleButton(
                checked = tab == udm,
                onCheckedChange = { openTab(udm) },
                shapes = if (index == 0) ButtonGroupDefaults.connectedLeadingButtonShapes()
                else if (index == tabs.lastIndex && !BuildConfig.DEBUG) ButtonGroupDefaults.connectedTrailingButtonShapes()
                else ButtonGroupDefaults.connectedMiddleButtonShapes()
            ) { Text(label) }
        }
        if (BuildConfig.DEBUG) ToggleButton(
            checked = browsing && tab != AI_MODE,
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
        TextButton(onClick = { failure = null; error.retry() }, shapes = ButtonDefaults.shapes()) { Text(error.action) }
    }

    private fun createWeb() = WebView(this).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        enableDebugging()
        // Scrolling the page must not drag the sheet
        setOnTouchListener { v, _ -> v.parent.requestDisallowInterceptTouchEvent(true); false }
        webViewClient = object : WebViewClient() {
            // Block intent: and other non-web schemes
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (request.isForMainFrame) failure = null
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
                debugLog("WebView renderer gone, crashed=${detail.didCrash()}")
                return super.onRenderProcessGone(view, detail)
            }

            override fun onPageFinished(view: WebView, url: String) {
                debugLog("Page finished: $url, title=${view.title}")
                val path = Uri.parse(url).path.orEmpty()
                if (awaiting && path == "/search") {
                    // A redirect finishes again and restarts the read
                    read()
                } else if (awaiting && path.startsWith("/sorry")) {
                    awaiting = false
                    readJob?.cancel()
                    parsing = false
                    failure = Failure("Too many requests", "Verify") {
                        pageUrl?.let { browse(it) }
                        verifying = true
                    }
                } else if (verifying && Uri.parse(url).path == "/search") {
                    // The captcha is solved, so go back to the parsed grid
                    verifying = false
                    pageUrl?.let { load(it) }
                }
            }

            // Only shown pages end up here: captcha and the debug web view
            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) {
                    debugLog("Page error ${error.errorCode} ${error.description}: ${request.url}")
                    val retry = awaiting
                    awaiting = false
                    readJob?.cancel()
                    parsing = false
                    failure = Failure("Page failed to load") {
                        if (retry) pageUrl?.let { load(it) } else view.reload()
                    }
                }
            }
        }
    }

    // The page is loaded behind the grid, then parsed
    private fun load(url: String) {
        debugLog("Load: $url")
        webShown = true
        browsing = false
        verifying = false
        failure = null
        results = null
        translation = null
        parsing = true
        readJob?.cancel()
        val uri = Uri.parse(url)
        pageUrl = url
        lensPage = uri.getQueryParameter("vsrid") != null
        tab = listOf("udm", "tbm").firstNotNullOfOrNull { key -> uri.getQueryParameter(key)?.let { "$key=$it" } }
            ?: if (lensPage) "udm=26" else null
        expand++
        if (tab == AI_MODE) return browse(url)
        awaiting = true
        web.loadUrl(url)
        readJob = activityScope.launch {
            delay(20_000)
            awaiting = false
            parsing = false
            failure = Failure("Connection timed out") { load(url) }
        }
    }

    private fun browse(url: String) {
        debugLog("Browse: $url")
        readJob?.cancel()
        awaiting = false
        parsing = false
        browsing = true
        failure = null
        web.loadUrl(url)
    }

    // udm or tbm selects the result tab
    private fun openTab(param: String?) {
        val uri = Uri.parse(pageUrl ?: return)
        val target = uri.buildUpon().clearQuery()
        uri.queryParameterNames.filter { it != "udm" && it != "tbm" }
            .forEach { target.appendQueryParameter(it, uri.getQueryParameter(it)) }
        param?.let { target.appendQueryParameter(it.substringBefore('='), it.substringAfter('=')) }
        load(target.build().toString())
        tab = param
    }

    private fun toggleWeb() {
        val url = pageUrl ?: return
        if (browsing) load(url) else browse(url)
    }

    private fun read() {
        val url = pageUrl ?: return
        readJob?.cancel()
        readJob = activityScope.launch {
            // Accepted once two reads agree, as the page renders in steps
            var shown = emptyList<Hit>()
            var attempts = 0
            while (attempts++ < 12) {
                delay(400)
                val next = parseResults(evaluate(PARSE_SHOWN_SCRIPT))
                val stable = next.isNotEmpty() && next.size == shown.size
                shown = next
                if (stable) break
            }
            // The served HTML of the settled page adds cards not drawn yet
            web.evaluateJavascript(fetchScript(web.url ?: url), null)
            var waits = 0
            while (waits++ < 20 && !isTrue("window.done === true")) delay(250)
            val served = parseResults(evaluate(PARSE_SCRIPT))
            val list = (shown + served)
                .groupBy { Triple(it.title, it.source, it.price) }.values
                .map { same -> same.firstOrNull { it.image.isNotEmpty() } ?: same.first() }
                .distinctBy { it.url }
            debugLog("Results: shown=${shown.size}, served=${served.size}, total=${list.size}, $url")
            awaiting = false
            if (list.isEmpty()) failure = Failure("No matches found") { load(url) }
            else {
                results = withThumbnails(list)
                expand++
            }
            parsing = false
        }
    }

    // Served HTML is what the parser reads; the shown page differs from it
    private fun savePage() {
        val url = pageUrl ?: return
        val name = "cts-${tab?.substringAfter('=') ?: "all"}"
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

    private suspend fun evaluate(script: String): String = suspendCoroutine { next ->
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
                canTranslate = true
            }
        }
    }

    private fun searchImage(crop: Bitmap, current: Int) {
        val agent = web.settings.userAgentString
        val width = resources.displayMetrics.widthPixels
        val height = resources.displayMetrics.heightPixels
        loading = true
        failure = null
        activityScope.launch {
            val result = attempt { lens.upload(crop, agent, width, height) }
            if (current != session) return@launch
            loading = false
            result.onSuccess { lensUrl = it; load(it) }
                .onFailure {
                    debugLog("Upload failed", it)
                    failure = Failure(errorMessage(it)) { searchImage(crop, current) }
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
                canTranslate = select.words.isNotEmpty()
            }
    }

    private fun analyze(screen: Bitmap, r: Rect) {
        val current = ++session
        val crop = Bitmap.createBitmap(screen, r.left, r.top, r.width(), r.height())
        actions.clear()
        readJob?.cancel()
        awaiting = false
        results = null
        translation = null
        pageUrl = null
        parsing = false
        thumbnail = crop.asImageBitmap()
        searchImage(crop, current)
        val image = InputImage.fromBitmap(crop, 0)
        ocr.process(image).addOnSuccessListener { result ->
            val text = result.text
            if (current != session || text.isBlank()) return@addOnSuccessListener
            addText(text)
        }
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
            translateLabel = "Translate screen"
            return
        }
        translating = true
        translateLabel = "Translating\u2026"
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
                translating = false
                translateLabel = "Show original"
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
            translating = false
            translateLabel = if (result == null) "Translation unavailable" else "Show original"
        }
    }

    private fun showText(text: String) {
        session++
        loading = false
        lensUrl = null
        readJob?.cancel()
        awaiting = false
        browsing = false
        parsing = false
        pageUrl = null
        translation = null
        thumbnail = null
        results = null
        failure = null
        input.setTextAndPlaceCursorAtEnd(text)
        actions.clear()
        addText(text)
    }

    private fun addText(text: String) {
        add("Search") { lensUrl = null; input.setTextAndPlaceCursorAtEnd(text); submit() }
        add("Translate") {
            translateLines(listOf(Word(text, Rect(), 1)), settings.settings.value.target) { result ->
                if (!isDestroyed) translation = result?.firstOrNull()?.text ?: "Translation unavailable"
            }
        }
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
        super.onDestroy()
    }
}
