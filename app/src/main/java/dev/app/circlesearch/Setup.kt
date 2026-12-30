@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package dev.app.circlesearch

import android.content.Intent
import android.provider.Settings
import android.widget.ImageView
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.ui.NavDisplay

private const val CHOOSE = 0
private const val ASSISTANT = 1
private const val GESTURE = 2

@Composable
fun ComponentActivity.SetupScreen() {
    var page by rememberSaveable { mutableIntStateOf(CHOOSE) }
    var agreed by rememberSaveable { mutableStateOf(false) }
    val backStack = if (page == CHOOSE) listOf(CHOOSE) else listOf(CHOOSE, page)
    Scaffold(
        topBar = {
            MediumFlexibleTopAppBar(
                title = {
                    Text(
                        when (page) {
                            ASSISTANT -> "Default assistant"
                            GESTURE -> "Accessibility service"
                            else -> "Set up ${stringResource(R.string.app_name)}"
                        }
                    )
                },
                navigationIcon = {
                    if (page != CHOOSE) IconButton({ page = CHOOSE }) {
                        Icon(painterResource(R.drawable.ic_back), "Back")
                    }
                }
            )
        },
        bottomBar = {
            if (page != CHOOSE) Button(
                onClick = {
                    val action = if (page == ASSISTANT) Settings.ACTION_VOICE_INPUT_SETTINGS
                    else Settings.ACTION_ACCESSIBILITY_SETTINGS
                    startActivity(Intent(action))
                },
                enabled = page == ASSISTANT || agreed,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.navigationBarsPadding().fillMaxWidth().padding(16.dp)
                    .heightIn(min = ButtonDefaults.MediumContainerHeight)
            ) { Text("Go to settings") }
        }
    ) { padding ->
        NavDisplay(
            backStack = backStack,
            modifier = Modifier.fillMaxSize().padding(padding),
            onBack = { page = CHOOSE },
            entryProvider = { key ->
                NavEntry(key) {
                    Column(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
                    ) {
                        when (key) {
                            ASSISTANT -> AssistantSteps()
                            GESTURE -> GestureSteps(agreed) { agreed = it }
                            else -> {
                                Choice(0, R.drawable.ic_mic, "Assistant app") { page = ASSISTANT }
                                Choice(1, R.drawable.ic_touch, "Button or gesture") { page = GESTURE }
                            }
                        }
                    }
                }
            }
        )
    }
}

@Composable
private fun Choice(index: Int, icon: Int, title: String, onClick: () -> Unit) = SegmentedListItem(
    onClick = onClick,
    shapes = ListItemDefaults.segmentedShapes(index, 2),
    leadingContent = { Icon(painterResource(icon), null) },
    trailingContent = { Icon(painterResource(R.drawable.ic_chevron), null) }
) { Text(title) }

@Composable
private fun AssistantSteps() {
    Step(0, 1, stringResource(R.string.app_name), { AppIcon() }) {
        RadioButton(selected = true, onClick = null)
    }
}

@Composable
private fun GestureSteps(agreed: Boolean, onAgree: (Boolean) -> Unit) {
    Step(0, 3, "Accessibility", { Number(1) })
    Step(1, 3, "Installed apps", { Number(2) })
    Step(2, 3, stringResource(R.string.app_name), { AppIcon() }) {
        Switch(checked = true, onCheckedChange = null)
    }
    Row(
        Modifier.fillMaxWidth().padding(top = 16.dp)
            .toggleable(agreed, onValueChange = onAgree).padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = agreed, onCheckedChange = null)
        Text("I agree to use the Accessibility Service")
    }
}

// Static preview of the system settings row
@Composable
private fun Step(
    index: Int, count: Int, title: String,
    leading: @Composable () -> Unit,
    trailing: (@Composable () -> Unit)? = null
) = SegmentedListItem(
    onClick = {},
    shapes = ListItemDefaults.segmentedShapes(index, count),
    leadingContent = leading,
    trailingContent = trailing
) { Text(title) }

@Composable
private fun Number(value: Int) = Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
    Text(value.toString(), style = MaterialTheme.typography.titleMedium)
}

// ImageView renders the adaptive launcher icon
@Composable
private fun AppIcon() = AndroidView(
    { ImageView(it).apply { setImageResource(R.drawable.ic_launcher) } },
    Modifier.size(40.dp)
)
