package dev.app.circlesearch.ui.settings

import androidx.lifecycle.ViewModel
import dev.app.circlesearch.data.SettingsRepository
import dev.app.circlesearch.data.UserSettings

class SettingsViewModel(private val repository: SettingsRepository) : ViewModel() {
    val uiState = repository.settings

    fun update(transform: (UserSettings) -> UserSettings) = repository.update(transform)
}
