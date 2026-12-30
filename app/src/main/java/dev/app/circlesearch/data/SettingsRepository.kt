package dev.app.circlesearch.data

import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class UserSettings(
    val edge: Boolean = false,
    val button: Boolean = true,
    val size: Int = 56,
    val opacity: Int = 90,
    val lens: Boolean = false,
    val lensTranslate: Boolean = false,
    // Null follows the device language
    val target: String? = null,
    val script: Int = 0
)

interface SettingsRepository {
    val settings: StateFlow<UserSettings>

    fun update(transform: (UserSettings) -> UserSettings)
}

class DefaultSettingsRepository(private val prefs: SharedPreferences) : SettingsRepository {
    private val state = MutableStateFlow(read())
    override val settings = state.asStateFlow()

    override fun update(transform: (UserSettings) -> UserSettings) {
        val old = state.value
        val new = transform(old)
        if (new == old) return
        // Only changed keys, so listeners are not triggered for the rest
        prefs.edit().apply {
            if (new.edge != old.edge) putBoolean("edge", new.edge)
            if (new.button != old.button) putBoolean("button", new.button)
            if (new.size != old.size) putInt("size", new.size)
            if (new.opacity != old.opacity) putInt("opacity", new.opacity)
            if (new.lens != old.lens) putBoolean("lens", new.lens)
            if (new.lensTranslate != old.lensTranslate) putBoolean("lensTranslate", new.lensTranslate)
            if (new.target != old.target) putString("target", new.target)
            if (new.script != old.script) putInt("script", new.script)
        }.apply()
        state.value = new
    }

    private fun read(): UserSettings {
        val defaults = UserSettings()
        return UserSettings(
            edge = prefs.getBoolean("edge", defaults.edge),
            button = prefs.getBoolean("button", defaults.button),
            size = prefs.getInt("size", defaults.size),
            opacity = prefs.getInt("opacity", defaults.opacity),
            lens = prefs.getBoolean("lens", defaults.lens),
            lensTranslate = prefs.getBoolean("lensTranslate", defaults.lensTranslate),
            target = prefs.getString("target", defaults.target),
            script = prefs.getInt("script", defaults.script)
        )
    }
}
