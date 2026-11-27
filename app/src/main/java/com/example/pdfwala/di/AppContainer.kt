package com.example.pdfwala.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import com.example.pdfwala.data.repository.ThemePreferencesRepositoryImpl
import com.example.pdfwala.domain.repository.AppSettingsRepository

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "user_preferences")

interface AppContainer {
    val appSettingsRepository: AppSettingsRepository
}

class DefaultAppContainer(private val context: Context) : AppContainer {

    override val appSettingsRepository: AppSettingsRepository by lazy {
        ThemePreferencesRepositoryImpl(context.applicationContext.dataStore)
    }
}
