package dev.app.circlesearch.data

import org.junit.Assert.assertEquals
import org.junit.Test

class DefaultSettingsRepositoryTest {
    @Test
    fun emptyPreferencesGiveDefaults() {
        val repository = DefaultSettingsRepository(FakeSharedPreferences())

        assertEquals(UserSettings(), repository.settings.value)
    }

    @Test
    fun storedValuesAreRead() {
        val prefs = FakeSharedPreferences(mutableMapOf("size" to 64, "target" to "vi"))

        val settings = DefaultSettingsRepository(prefs).settings.value

        assertEquals(64, settings.size)
        assertEquals("vi", settings.target)
    }

    @Test
    fun writesFromAnotherInstanceAreSeen() {
        val prefs = FakeSharedPreferences()
        val observer = DefaultSettingsRepository(prefs)

        DefaultSettingsRepository(prefs).update { it.copy(size = 70) }

        assertEquals(70, observer.settings.value.size)
    }

    @Test
    fun resultOptionsAreRestored() {
        val prefs = FakeSharedPreferences()

        DefaultSettingsRepository(prefs).update { it.copy(columns = 3, webFirst = true) }
        val settings = DefaultSettingsRepository(prefs).settings.value

        assertEquals(3, settings.columns)
        assertEquals(true, settings.webFirst)
    }

    @Test
    fun oldSafeSearchSwitchBecomesFilter() {
        val prefs = FakeSharedPreferences(mutableMapOf("safeSearch" to true))

        assertEquals(1, DefaultSettingsRepository(prefs).settings.value.safeSearch)
    }

    @Test
    fun updateWritesOnlyChangedKeys() {
        val prefs = FakeSharedPreferences()
        val repository = DefaultSettingsRepository(prefs)

        repository.update { it.copy(edge = true) }

        assertEquals(listOf("edge"), prefs.written)
        assertEquals(true, repository.settings.value.edge)
    }
}
