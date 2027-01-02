@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package dev.app.circlesearch

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner

@Composable
fun AppTheme(theme: Int = 0, black: Boolean = false, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val dark = isDark(theme)
    val scheme = when {
        Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    // Pure black saves power on OLED screens; cards keep their own tone
    val colors = if (dark && black) scheme.copy(
        background = Color.Black, surface = Color.Black,
        surfaceContainerLow = Color.Black, surfaceContainer = Color.Black
    ) else scheme
    MaterialExpressiveTheme(colorScheme = colors, content = content)
}

@Composable
fun isDark(theme: Int) = if (theme == 0) isSystemInDarkTheme() else theme == 2

@Composable
fun SearchButton() {
    FloatingActionButton(
        onClick = {},
        modifier = Modifier.fillMaxSize(),
        elevation = FloatingActionButtonDefaults.elevation(0.dp, 0.dp, 0.dp, 0.dp)
    ) {
        Icon(painterResource(R.drawable.ic_search), contentDescription = null)
    }
}

// Minimal owner so Compose can run in an overlay window
class OverlayOwner : LifecycleOwner, SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val controller = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry get() = controller.savedStateRegistry

    init {
        controller.performRestore(null)
        registry.currentState = Lifecycle.State.RESUMED
    }
}
