package com.example.pdfwala.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.example.pdfwala.data.repository.ThemePreferencesRepositoryImpl
import com.example.pdfwala.domain.model.ThemeMode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class ThemePreferencesRepositoryTest {

    @get:Rule
    val tmpFolder: TemporaryFolder = TemporaryFolder()

    private val testDispatcher = UnconfinedTestDispatcher()
    private val testScope = TestScope(testDispatcher + Job())

    private fun createTestRepository(): ThemePreferencesRepositoryImpl {
        val testDataStore: DataStore<Preferences> = PreferenceDataStoreFactory.create(
            scope = testScope,
            produceFile = { tmpFolder.newFile("test_user_preferences.preferences_pb") }
        )
        return ThemePreferencesRepositoryImpl(testDataStore)
    }

    @Test
    fun initialThemeMode_isSystem() = testScope.runTest {
        val repository = createTestRepository()
        val initialMode = repository.themeMode.first()
        assertEquals(ThemeMode.SYSTEM, initialMode)
    }

    @Test
    fun setThemeMode_persistsCorrectlyInIsolatedDataStore() = testScope.runTest {
        val repository = createTestRepository()
        repository.setThemeMode(ThemeMode.LIGHT)
        val updatedMode = repository.themeMode.first()
        assertEquals(ThemeMode.LIGHT, updatedMode)
    }
}
