package com.mobyle.nanquim.data.settings.repositories

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AutosaveSettingTest {
    @Test
    fun autosaveIsOnByDefault() {
        assertTrue(AppSettingsRepositoryImpl(MemoryPreferences()).autosave)
    }

    @Test
    fun turningAutosaveOffIsRemembered() {
        val preferences = MemoryPreferences()
        val settings = AppSettingsRepositoryImpl(preferences)
        settings.changeAutosave(false)

        assertFalse(settings.autosave)
        assertFalse(AppSettingsRepositoryImpl(preferences).autosave)
    }
}
