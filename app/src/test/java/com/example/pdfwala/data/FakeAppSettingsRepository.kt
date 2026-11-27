package com.example.pdfwala.data

import com.example.pdfwala.domain.model.ThemeMode
import com.example.pdfwala.domain.repository.AppSettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class FakeAppSettingsRepository(
    initialThemeMode: ThemeMode = ThemeMode.SYSTEM
) : AppSettingsRepository {

    private val _themeMode = MutableStateFlow(initialThemeMode)
    override val themeMode: Flow<ThemeMode> = _themeMode.asStateFlow()

    override suspend fun setThemeMode(mode: ThemeMode) {
        _themeMode.value = mode
    }
}
