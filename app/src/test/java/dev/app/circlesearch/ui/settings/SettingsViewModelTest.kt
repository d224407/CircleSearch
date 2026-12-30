package dev.app.circlesearch.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsViewModelTest {
    private val repository = FakeSettingsRepository()
    private val viewModel = SettingsViewModel(repository)

    @Test
    fun updateIsReflectedInUiState() {
        viewModel.update { it.copy(opacity = 40) }

        assertEquals(40, viewModel.uiState.value.opacity)
        assertEquals(40, repository.settings.value.opacity)
    }
}
