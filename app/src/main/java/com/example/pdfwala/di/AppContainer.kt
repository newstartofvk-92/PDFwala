package com.example.pdfwala.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import com.example.pdfwala.data.local.db.PdfDatabase
import com.example.pdfwala.data.repository.PdfRepositoryImpl
import com.example.pdfwala.data.repository.ThemePreferencesRepositoryImpl
import com.example.pdfwala.data.storage.SafDocumentScanner
import com.example.pdfwala.domain.repository.AppSettingsRepository
import com.example.pdfwala.domain.repository.PdfRepository

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "user_preferences")

interface AppContainer {
    val appSettingsRepository: AppSettingsRepository
    val pdfRepository: PdfRepository
}

class DefaultAppContainer(private val context: Context) : AppContainer {

    private val database: PdfDatabase by lazy {
        PdfDatabase.getDatabase(context.applicationContext)
    }

    private val safScanner: SafDocumentScanner by lazy {
        SafDocumentScanner(context.applicationContext)
    }

    override val appSettingsRepository: AppSettingsRepository by lazy {
        ThemePreferencesRepositoryImpl(context.applicationContext.dataStore)
    }

    override val pdfRepository: PdfRepository by lazy {
        PdfRepositoryImpl(
            documentDao = database.pdfDocumentDao(),
            folderDao = database.pdfFolderDao(),
            safScanner = safScanner
        )
    }
}
