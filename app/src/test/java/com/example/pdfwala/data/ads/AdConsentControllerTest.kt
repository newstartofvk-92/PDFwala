package com.example.pdfwala.data.ads

import android.app.Activity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

private class FakeConsentGateway : ConsentGateway {
    var canRequestAdsValue = false
    var privacyOptionsRequiredValue = false
    var updateShouldFailWith: String? = null
    var formErrorOnDismiss: String? = null
    var formConsentResult: Boolean? = null
    var privacyRevokeOnShow: Boolean? = null

    var updateRequestCount = 0
    var loadAndShowFormCount = 0
    var showPrivacyFormCount = 0

    override fun canRequestAds(): Boolean = canRequestAdsValue

    override fun isPrivacyOptionsRequired(): Boolean = privacyOptionsRequiredValue

    override fun requestConsentInfoUpdate(
        activity: Activity,
        onSuccess: () -> Unit,
        onFailure: (String) -> Unit
    ) {
        updateRequestCount++
        val error = updateShouldFailWith
        if (error != null) {
            onFailure(error)
        } else {
            onSuccess()
        }
    }

    override fun loadAndShowConsentFormIfRequired(
        activity: Activity,
        onDismissed: (String?) -> Unit
    ) {
        loadAndShowFormCount++
        formConsentResult?.let { canRequestAdsValue = it }
        onDismissed(formErrorOnDismiss)
    }

    override fun showPrivacyOptionsForm(
        activity: Activity,
        onDismissed: (String?) -> Unit
    ) {
        showPrivacyFormCount++
        privacyRevokeOnShow?.let { canRequestAdsValue = it }
        onDismissed(null)
    }
}

private class FakeMobileAdsGateway : MobileAdsGateway {
    var initializeCount = 0
    var shouldThrow = false

    override suspend fun initialize() {
        if (shouldThrow) {
            throw IllegalStateException("GMS unavailable")
        }
        initializeCount++
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class AdConsentControllerTest {

    private fun createActivity(): Activity =
        Robolectric.buildActivity(Activity::class.java).create().get()

    @Test
    fun initialState_cannotRequestAdsAndMobileAdsNotInitialized() = runTest {
        val gateway = FakeConsentGateway()
        val adsGateway = FakeMobileAdsGateway()
        val dispatcher = StandardTestDispatcher(testScheduler)
        val controller = AdConsentController(gateway, adsGateway, TestScope(dispatcher), dispatcher)

        val state = controller.uiState.value
        assertFalse(state.canRequestAds)
        assertFalse(state.isAdsInitialized)
        assertFalse(state.isConsentChecked)
        assertEquals(0, adsGateway.initializeCount)
    }

    @Test
    fun consentRequiredAndGranted_initializesMobileAdsOnce() = runTest {
        val gateway = FakeConsentGateway().apply {
            canRequestAdsValue = false
            formConsentResult = true
            privacyOptionsRequiredValue = true
        }
        val adsGateway = FakeMobileAdsGateway()
        val dispatcher = StandardTestDispatcher(testScheduler)
        val controller = AdConsentController(gateway, adsGateway, TestScope(dispatcher), dispatcher)
        val activity = createActivity()

        controller.refreshConsentIfNeeded(activity)
        advanceUntilIdle()

        val state = controller.uiState.value
        assertTrue(state.isConsentChecked)
        assertTrue(state.canRequestAds)
        assertTrue(state.isAdsInitialized)
        assertTrue(state.isPrivacyOptionsRequired)
        assertEquals(1, gateway.updateRequestCount)
        assertEquals(1, gateway.loadAndShowFormCount)
        assertEquals(1, adsGateway.initializeCount)

        // Calling again must not duplicate initialization or spam UMP update when already resolved
        controller.refreshConsentIfNeeded(activity)
        advanceUntilIdle()
        assertEquals(1, gateway.updateRequestCount)
        assertEquals(1, adsGateway.initializeCount)
    }

    @Test
    fun consentUpdateFailureOffline_doesNotInitializeAdsWhenNeverConsented_andRetriesWhenOnline() = runTest {
        val gateway = FakeConsentGateway().apply {
            canRequestAdsValue = false
            updateShouldFailWith = "No internet connection"
        }
        val adsGateway = FakeMobileAdsGateway()
        val dispatcher = StandardTestDispatcher(testScheduler)
        val controller = AdConsentController(gateway, adsGateway, TestScope(dispatcher), dispatcher)
        val activity = createActivity()

        controller.refreshConsentIfNeeded(activity)
        advanceUntilIdle()

        val offlineState = controller.uiState.value
        assertTrue(offlineState.isConsentChecked)
        assertFalse(offlineState.canRequestAds)
        assertFalse(offlineState.isAdsInitialized)
        assertEquals("No internet connection", offlineState.lastError)
        assertEquals(0, adsGateway.initializeCount)

        // Later network recovers -> retry succeeds
        gateway.updateShouldFailWith = null
        gateway.formConsentResult = true
        controller.refreshConsentIfNeeded(activity)
        advanceUntilIdle()

        val onlineState = controller.uiState.value
        assertTrue(onlineState.canRequestAds)
        assertTrue(onlineState.isAdsInitialized)
        assertEquals(null, onlineState.lastError)
        assertEquals(1, adsGateway.initializeCount)
    }

    @Test
    fun privacyOptionsRevocation_immediatelyDisablesAds() = runTest {
        val gateway = FakeConsentGateway().apply {
            canRequestAdsValue = true
            privacyOptionsRequiredValue = true
        }
        val adsGateway = FakeMobileAdsGateway()
        val dispatcher = StandardTestDispatcher(testScheduler)
        val controller = AdConsentController(gateway, adsGateway, TestScope(dispatcher), dispatcher)
        val activity = createActivity()

        controller.refreshConsentIfNeeded(activity)
        advanceUntilIdle()
        assertTrue(controller.uiState.value.canRequestAds)
        assertTrue(controller.uiState.value.isAdsInitialized)

        // User revokes consent in privacy options form
        gateway.privacyRevokeOnShow = false
        controller.showPrivacyOptionsForm(activity)
        advanceUntilIdle()

        val revokedState = controller.uiState.value
        assertFalse(revokedState.canRequestAds)
        assertFalse(revokedState.isAdsInitialized)
        assertEquals(1, gateway.showPrivacyFormCount)
    }

    @Test
    fun mobileAdsInitFailure_doesNotCrashAndKeepsAdsUninitialized() = runTest {
        val gateway = FakeConsentGateway().apply {
            canRequestAdsValue = true
        }
        val adsGateway = FakeMobileAdsGateway().apply {
            shouldThrow = true
        }
        val dispatcher = StandardTestDispatcher(testScheduler)
        val controller = AdConsentController(gateway, adsGateway, TestScope(dispatcher), dispatcher)
        val activity = createActivity()

        controller.refreshConsentIfNeeded(activity)
        advanceUntilIdle()

        assertTrue(controller.uiState.value.canRequestAds)
        assertFalse(controller.uiState.value.isAdsInitialized)
    }
}
