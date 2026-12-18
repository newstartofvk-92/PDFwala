package com.example.pdfwala.presentation.main

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.pdfwala.domain.model.ThemeMode
import com.example.pdfwala.domain.repository.AppSettingsRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

class MainViewModel(
    appSettingsRepository: AppSettingsRepository
) : ViewModel() {

    val themeMode: StateFlow<ThemeMode> = appSettingsRepository.themeMode.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = ThemeMode.SYSTEM
    )

    private val _externalPdfUri = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    val externalPdfUri: StateFlow<String?> = _externalPdfUri

    fun onExternalPdfOpened(uri: String) {
        _externalPdfUri.value = uri
    }

    fun onExternalPdfHandled() {
        _externalPdfUri.value = null
    }

    companion object {
        fun factory(appSettingsRepository: AppSettingsRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return MainViewModel(appSettingsRepository) as T
                }
            }
    }
}
