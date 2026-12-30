package dev.app.circlesearch.ui.settings

import dev.app.circlesearch.data.SettingsRepository
import dev.app.circlesearch.data.UserSettings
import kotlinx.coroutines.flow.MutableStateFlow

class FakeSettingsRepository : SettingsRepository {
    override val settings = MutableStateFlow(UserSettings())

    override fun update(transform: (UserSettings) -> UserSettings) {
        settings.value = transform(settings.value)
    }

    private var position: Pair<Int, Int>? = null

    override fun buttonPosition(defaultY: Int) = position ?: (0 to defaultY)

    override fun saveButtonPosition(x: Int, y: Int) {
        position = x to y
    }
}
