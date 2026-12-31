@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package dev.app.circlesearch

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.alpha
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.app.circlesearch.data.DefaultSettingsRepository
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
        setContent { AppTheme { if (ready) SettingsScreen() else SetupScreen() } }
    }

    override fun onResume() {
        super.onResume()
        checkSetup()
    }

    private var ready by mutableStateOf(false)

    private var assistant by mutableStateOf(false)
    private var accessibility by mutableStateOf(false)

    // Either entry point is enough
    private fun checkSetup() {
        assistant = getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_ASSISTANT)
        val enabled = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        val service = ComponentName(this, CaptureService::class.java)
        accessibility = enabled.orEmpty().split(':').any { ComponentName.unflattenFromString(it) == service }
        ready = assistant || accessibility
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
                Card(
                    Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Text(stringResource(R.string.ready), Modifier.padding(20.dp), style = MaterialTheme.typography.titleLarge)
                }

                Header(stringResource(R.string.how_to_open))
                Link(0, R.string.accessibility, accessibility, Settings.ACTION_ACCESSIBILITY_SETTINGS)
                Link(1, R.string.assistant, assistant, Settings.ACTION_VOICE_INPUT_SETTINGS)
                Toggle(2, 3, stringResource(R.string.edge_hold), state.edge) { on -> viewModel.update { it.copy(edge = on) } }

                Header(stringResource(R.string.floating_button))
                if (state.button) Box(Modifier.fillMaxWidth().height(96.dp), contentAlignment = Alignment.Center) {
                    Surface(
                        Modifier.size(state.size.dp).alpha(state.opacity / 100f),
                        shape = CircleShape, color = MaterialTheme.colorScheme.primary
                    ) { Icon(painterResource(R.drawable.ic_search), null, Modifier.padding(12.dp)) }
                }
                Toggle(0, 3, stringResource(R.string.show_button), state.button) { on -> viewModel.update { it.copy(button = on) } }
                SliderItem(1, stringResource(R.string.size), state.size, 40..80) { v -> viewModel.update { it.copy(size = v) } }
                SliderItem(2, stringResource(R.string.opacity), state.opacity, 20..100) { v -> viewModel.update { it.copy(opacity = v) } }

                Header(stringResource(R.string.privacy))
                Toggle(0, 2, stringResource(R.string.lens_detect), state.lens, stringResource(R.string.uploads)) { on ->
                    viewModel.update { it.copy(lens = on) }
                }
                Toggle(1, 2, stringResource(R.string.lens_translate), state.lensTranslate, stringResource(R.string.uploads)) { on ->
                    viewModel.update { it.copy(lensTranslate = on) }
                }

                Header(stringResource(R.string.language))
                val device = stringResource(R.string.device_language)
                val languages = remember(device) {
                    listOf<Pair<String?, String>>(null to device) + TranslateLanguage.getAllLanguages()
                        .map { it to Locale.forLanguageTag(it).displayName }.sortedBy { it.second }
                }
                PickerItem(0, stringResource(R.string.translate_to), languages, state.target) { code ->
                    viewModel.update { it.copy(target = code) }
                }
                val scripts = listOf("Latin", "Chinese", "Japanese", "Korean", "Devanagari")
                    .mapIndexed { index, name -> index to name }
                PickerItem(1, stringResource(R.string.screen_text), scripts, state.script) { script ->
                    viewModel.update { it.copy(script = script) }
                }
            }
        }
    }

    @Composable
    private fun <T> PickerItem(index: Int, title: String, options: List<Pair<T, String>>, selected: T, onPick: (T) -> Unit) {
        var open by remember { mutableStateOf(false) }
        var query by remember { mutableStateOf("") }
        SegmentedListItem(
            onClick = { query = ""; open = true },
            shapes = ListItemDefaults.segmentedShapes(index, 2),
            trailingContent = { Text(options.firstOrNull { it.first == selected }?.second.orEmpty()) }
        ) { Text(title) }
        if (open) ModalBottomSheet(onDismissRequest = { open = false }) {
            OutlinedTextField(
                query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                placeholder = { Text(stringResource(R.string.search)) }, singleLine = true
            )
            LazyColumn {
                items(options.filter { it.second.contains(query, ignoreCase = true) }) { (value, name) ->
                    ListItem(
                        headlineContent = { Text(name) },
                        trailingContent = { RadioButton(selected = value == selected, onClick = null) },
                        modifier = Modifier.clickable { open = false; onPick(value) }
                    )
                }
            }
        }
    }

    @Composable
    private fun Header(title: String) = Text(
        title,
        Modifier.padding(start = 16.dp, top = 20.dp, bottom = 8.dp),
        color = MaterialTheme.colorScheme.primary,
        style = MaterialTheme.typography.titleSmallEmphasized
    )

    @Composable
    private fun Link(index: Int, title: Int, on: Boolean, action: String) = SegmentedListItem(
        onClick = { startActivity(Intent(action)) },
        shapes = ListItemDefaults.segmentedShapes(index, 3),
        supportingContent = { Text(stringResource(if (on) R.string.on else R.string.off)) },
        trailingContent = { Icon(painterResource(R.drawable.ic_chevron), null) }
    ) { Text(stringResource(title)) }

    @Composable
    private fun Toggle(index: Int, count: Int, title: String, on: Boolean, note: String? = null, onChange: (Boolean) -> Unit) {
        SegmentedListItem(
            checked = on,
            onCheckedChange = onChange,
            shapes = ListItemDefaults.segmentedShapes(index, count),
            supportingContent = note?.let { { Text(it) } },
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
