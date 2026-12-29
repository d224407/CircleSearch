@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package dev.app.circlesearch

import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import com.google.mlkit.nl.translate.TranslateLanguage
import java.util.Locale
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    private val prefs by lazy { getSharedPreferences("settings", MODE_PRIVATE) }

    override fun onCreate(state: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(state)
        setContent { AppTheme { if (ready) SettingsScreen() else SetupScreen() } }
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
                Toggle(2, 3, "Bottom edge hold", "edge", false)

                Header("Floating button")
                Toggle(0, 3, "Show button", "button", true)
                SliderItem(1, "Size", "size", 56, 40, 80)
                SliderItem(2, "Opacity", "opacity", 90, 20, 100)

                Header("Search")
                Toggle(0, 3, "Upload screen for Lens detection", "lens", false)
                Toggle(1, 3, "Upload screen for Lens translation", "lensTranslate", false)
                LanguageItem(2, 3)

                Header("Text recognition")
                var script by remember { mutableIntStateOf(prefs.getInt("script", 0)) }
                val names = listOf("Latin", "Chinese", "Japanese", "Korean", "Devanagari")
                names.forEachIndexed { index, name ->
                    SegmentedListItem(
                        selected = script == index,
                        onClick = { script = index; prefs.edit().putInt("script", index).apply() },
                        shapes = ListItemDefaults.segmentedShapes(index, names.size),
                        trailingContent = { RadioButton(selected = script == index, onClick = null) }
                    ) { Text(name) }
                }
            }
        }
    }

    @Composable
    private fun LanguageItem(index: Int, count: Int) {
        var open by remember { mutableStateOf(false) }
        var target by remember { mutableStateOf(prefs.getString("target", null)) }
        val languages = remember {
            TranslateLanguage.getAllLanguages().map { it to Locale.forLanguageTag(it).displayName }
                .sortedBy { it.second }
        }
        fun pick(code: String?) {
            target = code
            open = false
            prefs.edit().putString("target", code).apply()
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
    private fun Toggle(index: Int, count: Int, title: String, key: String, default: Boolean) {
        var on by remember { mutableStateOf(prefs.getBoolean(key, default)) }
        SegmentedListItem(
            checked = on,
            onCheckedChange = { on = it; prefs.edit().putBoolean(key, it).apply() },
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
    private fun SliderItem(index: Int, title: String, key: String, default: Int, from: Int, to: Int) {
        val slider = remember {
            SliderState(prefs.getInt(key, default).coerceIn(from, to).toFloat(), 0, from.toFloat()..to.toFloat())
        }
        SegmentedListItem(
            onClick = {},
            shapes = ListItemDefaults.segmentedShapes(index, 3),
            trailingContent = { Text(slider.value.roundToInt().toString()) },
            supportingContent = {
                Slider(
                    state = slider,
                    onValueChange = { slider.value = it },
                    onValueChangeFinished = { prefs.edit().putInt(key, slider.value.roundToInt()).apply() }
                )
            }
        ) { Text(title) }
    }
}
