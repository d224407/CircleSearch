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
    val script: Int = 0,
    val keepOpen: Boolean = false,
    val fullResults: Boolean = false,
    // 0 follows the system, 1 light, 2 dark
    val theme: Int = 0,
    val black: Boolean = false,
    val aiOverview: Boolean = true,
    val visualMatches: Boolean = true,
    val webResults: Boolean = true,
    val webFirst: Boolean = false,
    val siteIcons: Boolean = true,
    val details: Boolean = true,
    val columns: Int = 2,
    // Index into the Lens tabs: All, Visual, Exact, AI Mode
    val lensTab: Int = 0,
    // 0 leaves it to Google, 1 filters, 2 turns it off
    val safeSearch: Int = 0
)

interface SettingsRepository {
    val settings: StateFlow<UserSettings>

    fun update(transform: (UserSettings) -> UserSettings)

    // Floating button position, kept apart so moving it does not emit settings
    fun buttonPosition(defaultY: Int): Pair<Int, Int>

    fun saveButtonPosition(x: Int, y: Int)
}

class DefaultSettingsRepository(private val prefs: SharedPreferences) : SettingsRepository {
    private val state = MutableStateFlow(read())
    override val settings = state.asStateFlow()

    // SharedPreferences holds listeners weakly, so keep a reference
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> state.value = read() }

    init {
        prefs.registerOnSharedPreferenceChangeListener(listener)
    }

    override fun buttonPosition(defaultY: Int) = prefs.getInt("x", 0) to prefs.getInt("y", defaultY)

    override fun saveButtonPosition(x: Int, y: Int) {
        prefs.edit().putInt("x", x).putInt("y", y).apply()
    }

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
            if (new.keepOpen != old.keepOpen) putBoolean("keepOpen", new.keepOpen)
            if (new.fullResults != old.fullResults) putBoolean("fullResults", new.fullResults)
            if (new.script != old.script) putInt("script", new.script)
            if (new.black != old.black) putBoolean("black", new.black)
            if (new.aiOverview != old.aiOverview) putBoolean("aiOverview", new.aiOverview)
            if (new.visualMatches != old.visualMatches) putBoolean("visualMatches", new.visualMatches)
            if (new.webResults != old.webResults) putBoolean("webResults", new.webResults)
            if (new.webFirst != old.webFirst) putBoolean("webFirst", new.webFirst)
            if (new.siteIcons != old.siteIcons) putBoolean("siteIcons", new.siteIcons)
            if (new.details != old.details) putBoolean("details", new.details)
            if (new.safeSearch != old.safeSearch) putInt("safeMode", new.safeSearch)
            if (new.theme != old.theme) putInt("theme", new.theme)
            if (new.columns != old.columns) putInt("columns", new.columns)
            if (new.lensTab != old.lensTab) putInt("lensTab", new.lensTab)
        }.apply()
        state.value = new
    }

    // 4.5 stored an on/off switch
    private fun legacySafeSearch() = if (prefs.getBoolean("safeSearch", false)) 1 else 0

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
            script = prefs.getInt("script", defaults.script),
            keepOpen = prefs.getBoolean("keepOpen", defaults.keepOpen),
            fullResults = prefs.getBoolean("fullResults", defaults.fullResults),
            black = prefs.getBoolean("black", defaults.black),
            aiOverview = prefs.getBoolean("aiOverview", defaults.aiOverview),
            visualMatches = prefs.getBoolean("visualMatches", defaults.visualMatches),
            webResults = prefs.getBoolean("webResults", defaults.webResults),
            webFirst = prefs.getBoolean("webFirst", defaults.webFirst),
            siteIcons = prefs.getBoolean("siteIcons", defaults.siteIcons),
            details = prefs.getBoolean("details", defaults.details),
            safeSearch = prefs.getInt("safeMode", legacySafeSearch()),
            theme = prefs.getInt("theme", defaults.theme),
            columns = prefs.getInt("columns", defaults.columns),
            lensTab = prefs.getInt("lensTab", defaults.lensTab)
        )
    }
}
