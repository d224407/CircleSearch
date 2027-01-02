@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package dev.app.circlesearch

import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.app.circlesearch.data.DefaultSettingsRepository
import dev.app.circlesearch.data.UserSettings
import dev.app.circlesearch.ui.settings.SettingsViewModel
import com.google.mlkit.nl.translate.TranslateLanguage
import java.util.Locale
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    private val viewModel by viewModels<SettingsViewModel> {
        viewModelFactory {
            initializer {
                SettingsViewModel(DefaultSettingsRepository(getSharedPreferences("settings", MODE_PRIVATE)))
            }
        }
    }

    override fun onCreate(state: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(state)
        setContent {
            val options by viewModel.uiState.collectAsStateWithLifecycle()
            // Keeps the system bar icons readable when the theme differs from the system
            val dark = isDark(options.theme)
            LaunchedEffect(dark) {
                val bars = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
                enableEdgeToEdge(bars, bars)
            }
            AppTheme(options.theme, options.black) { if (ready) SettingsScreen() else SetupScreen() }
        }
    }

    override fun onResume() {
        super.onResume()
        ready = isSetUp()
    }

    private var ready by mutableStateOf(false)

    // Either entry point is enough
    private fun isSetUp(): Boolean {
        if (getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_ASSISTANT)) return true
        val enabled = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        val service = ComponentName(this, CaptureService::class.java)
        return enabled.orEmpty().split(':').any { ComponentName.unflattenFromString(it) == service }
    }

    @Composable
    private fun SettingsScreen() {
        val state by viewModel.uiState.collectAsStateWithLifecycle()
        val behavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
        Scaffold(
            modifier = Modifier.nestedScroll(behavior.nestedScrollConnection),
            topBar = {
                LargeFlexibleTopAppBar(
                    title = { Text(stringResource(R.string.app_name)) },
                    scrollBehavior = behavior
                )
            }
        ) { padding ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(padding).padding(horizontal = 16.dp).padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
            ) {
                Header("Activation")
                Link(0, "Accessibility service", Settings.ACTION_ACCESSIBILITY_SETTINGS)
                Link(1, "Default assistant", Settings.ACTION_VOICE_INPUT_SETTINGS)
                Toggle(2, 3, "Bottom edge hold", state.edge) { on -> viewModel.update { it.copy(edge = on) } }

                Header("Floating button")
                Toggle(0, 3, "Show button", state.button) { on -> viewModel.update { it.copy(button = on) } }
                SliderItem(1, "Size", state.size, 40..80) { v -> viewModel.update { it.copy(size = v) } }
                SliderItem(2, "Opacity", state.opacity, 20..100) { v -> viewModel.update { it.copy(opacity = v) } }

                Header("Search")
                Toggle(0, 3, "Upload screen for Lens detection", state.lens) { on ->
                    viewModel.update { it.copy(lens = on) }
                }
                Toggle(1, 3, "Upload screen for Lens translation", state.lensTranslate) { on ->
                    viewModel.update { it.copy(lensTranslate = on) }
                }
                LanguageItem(2, 3, state.target) { code -> viewModel.update { it.copy(target = code) } }

                Header(stringResource(R.string.advanced))
                Toggle(0, 2, stringResource(R.string.keep_open), state.keepOpen) { on ->
                    viewModel.update { it.copy(keepOpen = on) }
                }
                Toggle(1, 2, stringResource(R.string.full_results), state.fullResults) { on ->
                    viewModel.update { it.copy(fullResults = on) }
                }

                Header(stringResource(R.string.results))
                val switches = listOf(
                    Option(R.string.ai_overview, state.aiOverview) { s, on -> s.copy(aiOverview = on) },
                    Option(R.string.visual_matches, state.visualMatches) { s, on -> s.copy(visualMatches = on) },
                    Option(R.string.web_results, state.webResults) { s, on -> s.copy(webResults = on) },
                    Option(R.string.web_first, state.webFirst) { s, on -> s.copy(webFirst = on) },
                    Option(R.string.site_icons, state.siteIcons) { s, on -> s.copy(siteIcons = on) },
                    Option(R.string.details, state.details) { s, on -> s.copy(details = on) }
                )
                val count = switches.size + 3
                switches.forEachIndexed { index, option ->
                    Toggle(index, count, stringResource(option.title), option.on) { on ->
                        viewModel.update { option.set(it, on) }
                    }
                }
                PickItem(
                    count - 3, count, stringResource(R.string.safe_search),
                    stringArrayResource(R.array.safe_search_modes).toList(), state.safeSearch
                ) { i -> viewModel.update { it.copy(safeSearch = i) } }
                PickItem(
                    count - 2, count, stringResource(R.string.columns), listOf("2", "3"), state.columns - 2
                ) { i -> viewModel.update { it.copy(columns = i + 2) } }
                PickItem(
                    count - 1, count, stringResource(R.string.lens_tab),
                    stringArrayResource(R.array.lens_tabs).toList(), state.lensTab
                ) { i -> viewModel.update { it.copy(lensTab = i) } }

                Header(stringResource(R.string.appearance))
                PickItem(
                    0, 2, stringResource(R.string.theme),
                    stringArrayResource(R.array.themes).toList(), state.theme
                ) { i -> viewModel.update { it.copy(theme = i) } }
                Toggle(1, 2, stringResource(R.string.black), state.black) { on ->
                    viewModel.update { it.copy(black = on) }
                }

                Header("Text recognition")
                val names = listOf("Latin", "Chinese", "Japanese", "Korean", "Devanagari")
                names.forEachIndexed { index, name ->
                    SegmentedListItem(
                        selected = state.script == index,
                        onClick = { viewModel.update { it.copy(script = index) } },
                        shapes = ListItemDefaults.segmentedShapes(index, names.size),
                        trailingContent = { RadioButton(selected = state.script == index, onClick = null) }
                    ) { Text(name) }
                }
            }
        }
    }

    @Composable
    private fun LanguageItem(index: Int, count: Int, target: String?, onPick: (String?) -> Unit) {
        var open by remember { mutableStateOf(false) }
        val languages = remember {
            TranslateLanguage.getAllLanguages().map { it to Locale.forLanguageTag(it).displayName }
                .sortedBy { it.second }
        }
        fun pick(code: String?) {
            open = false
            onPick(code)
        }
        SegmentedListItem(
            onClick = { open = true },
            shapes = ListItemDefaults.segmentedShapes(index, count),
            trailingContent = {
                Text(languages.firstOrNull { it.first == target }?.second ?: "Device language")
                DropdownMenu(open, { open = false }) {
                    DropdownMenuItem(text = { Text("Device language") }, onClick = { pick(null) })
                    languages.forEach { (code, name) ->
                        DropdownMenuItem(text = { Text(name) }, onClick = { pick(code) })
                    }
                }
            }
        ) { Text("Translate to") }
    }

    private class Option(val title: Int, val on: Boolean, val set: (UserSettings, Boolean) -> UserSettings)

    @Composable
    private fun PickItem(
        index: Int, count: Int, title: String, options: List<String>, selected: Int, onPick: (Int) -> Unit
    ) {
        var open by remember { mutableStateOf(false) }
        SegmentedListItem(
            onClick = { open = true },
            shapes = ListItemDefaults.segmentedShapes(index, count),
            trailingContent = {
                Text(options.getOrElse(selected) { options.first() })
                DropdownMenu(open, { open = false }) {
                    options.forEachIndexed { i, name ->
                        DropdownMenuItem(text = { Text(name) }, onClick = {
                            open = false
                            onPick(i)
                        })
                    }
                }
            }
        ) { Text(title) }
    }

    @Composable
    private fun Header(title: String) = Text(
        title,
        Modifier.padding(start = 16.dp, top = 20.dp, bottom = 8.dp),
        color = MaterialTheme.colorScheme.primary,
        style = MaterialTheme.typography.titleSmallEmphasized
    )

    @Composable
    private fun Link(index: Int, title: String, action: String) = SegmentedListItem(
        onClick = { startActivity(Intent(action)) },
        shapes = ListItemDefaults.segmentedShapes(index, 3),
        trailingContent = { Icon(painterResource(R.drawable.ic_chevron), null) }
    ) { Text(title) }

    @Composable
    private fun Toggle(index: Int, count: Int, title: String, on: Boolean, onChange: (Boolean) -> Unit) {
        SegmentedListItem(
            checked = on,
            onCheckedChange = onChange,
            shapes = ListItemDefaults.segmentedShapes(index, count),
            trailingContent = {
                Switch(
                    checked = on,
                    onCheckedChange = null,
                    thumbContent = if (on) {
                        { Icon(painterResource(R.drawable.ic_check), null, Modifier.size(SwitchDefaults.IconSize)) }
                    } else null
                )
            }
        ) { Text(title) }
    }

    @Composable
    private fun SliderItem(index: Int, title: String, value: Int, range: IntRange, onSave: (Int) -> Unit) {
        val slider = remember {
            SliderState(value.coerceIn(range).toFloat(), 0, range.first.toFloat()..range.last.toFloat())
        }
        SegmentedListItem(
            onClick = {},
            shapes = ListItemDefaults.segmentedShapes(index, 3),
            trailingContent = { Text(slider.value.roundToInt().toString()) },
            supportingContent = {
                Slider(
                    state = slider,
                    onValueChange = { slider.value = it },
                    onValueChangeFinished = { onSave(slider.value.roundToInt()) }
                )
            }
        ) { Text(title) }
    }
}
