package com.example.pdfwala.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import com.example.pdfwala.data.ads.AdConsentController
import com.example.pdfwala.data.ads.GoogleMobileAdsGateway
import com.example.pdfwala.data.ads.UmpConsentGateway
import com.example.pdfwala.data.local.db.PdfDatabase
import com.example.pdfwala.data.repository.BookmarkRepositoryImpl
import com.example.pdfwala.data.repository.PdfRepositoryImpl
import com.example.pdfwala.data.repository.ThemePreferencesRepositoryImpl
import com.example.pdfwala.data.scanner.DocumentScannerClient
import com.example.pdfwala.data.scanner.MlKitDocumentScannerClient
import com.example.pdfwala.data.sharing.AndroidPdfShareGateway
import com.example.pdfwala.data.sharing.PdfShareGateway
import com.example.pdfwala.data.storage.LocalScannedPdfStore
import com.example.pdfwala.data.storage.SafDocumentScanner
import com.example.pdfwala.data.storage.ScannedPdfStore
import com.example.pdfwala.domain.repository.AppSettingsRepository
import com.example.pdfwala.domain.repository.BookmarkRepository
import com.example.pdfwala.domain.repository.PdfRepository
import com.example.pdfwala.domain.usecase.SaveScannedDocumentUseCase
import com.example.pdfwala.domain.usecase.SharePdfUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "user_preferences")

interface AppContainer {
    val appSettingsRepository: AppSettingsRepository
    val pdfRepository: PdfRepository
    val bookmarkRepository: BookmarkRepository
    val adConsentController: AdConsentController
    val scannedPdfStore: ScannedPdfStore
    val documentScannerClient: DocumentScannerClient
    val saveScannedDocumentUseCase: SaveScannedDocumentUseCase
    val pdfShareGateway: PdfShareGateway
    val sharePdfUseCase: SharePdfUseCase
    val applicationScope: CoroutineScope
}

class DefaultAppContainer(private val context: Context) : AppContainer {

    override val applicationScope: CoroutineScope by lazy {
        CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }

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

    override val bookmarkRepository: BookmarkRepository by lazy {
        BookmarkRepositoryImpl(
            bookmarkDao = database.pdfBookmarkDao()
        )
    }

    override val scannedPdfStore: ScannedPdfStore by lazy {
        LocalScannedPdfStore(context.applicationContext)
    }

    override val documentScannerClient: DocumentScannerClient by lazy {
        MlKitDocumentScannerClient()
    }

    override val saveScannedDocumentUseCase: SaveScannedDocumentUseCase by lazy {
        SaveScannedDocumentUseCase(
            scannedPdfStore = scannedPdfStore,
            pdfRepository = pdfRepository
        )
    }

    override val pdfShareGateway: PdfShareGateway by lazy {
        AndroidPdfShareGateway(context.applicationContext)
    }

    override val sharePdfUseCase: SharePdfUseCase by lazy {
        SharePdfUseCase(shareGateway = pdfShareGateway)
    }

    override val adConsentController: AdConsentController by lazy {
        val appContext = context.applicationContext
        AdConsentController(
            consentGateway = UmpConsentGateway(appContext),
            mobileAdsGateway = GoogleMobileAdsGateway(appContext),
            scope = applicationScope
        )
    }
}
