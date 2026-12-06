package com.example.pdfwala.data.ads

import android.app.Activity
import android.content.Context
import android.util.Log
import com.google.android.gms.ads.MobileAds
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class ConsentUiState(
    val canRequestAds: Boolean = false,
    val isAdsInitialized: Boolean = false,
    val isPrivacyOptionsRequired: Boolean = false,
    val isConsentChecked: Boolean = false,
    val lastError: String? = null
)

interface ConsentGateway {
    fun canRequestAds(): Boolean
    fun isPrivacyOptionsRequired(): Boolean
    fun requestConsentInfoUpdate(
        activity: Activity,
        onSuccess: () -> Unit,
        onFailure: (String) -> Unit
    )
    fun loadAndShowConsentFormIfRequired(
        activity: Activity,
        onDismissed: (String?) -> Unit
    )
    fun showPrivacyOptionsForm(
        activity: Activity,
        onDismissed: (String?) -> Unit
    )
}

interface MobileAdsGateway {
    suspend fun initialize()
}

class UmpConsentGateway(private val applicationContext: Context) : ConsentGateway {

    private val consentInformation: ConsentInformation by lazy {
        UserMessagingPlatform.getConsentInformation(applicationContext)
    }

    override fun canRequestAds(): Boolean = runCatching {
        consentInformation.canRequestAds()
    }.getOrDefault(false)

    override fun isPrivacyOptionsRequired(): Boolean = runCatching {
        consentInformation.privacyOptionsRequirementStatus ==
            ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
    }.getOrDefault(false)

    override fun requestConsentInfoUpdate(
        activity: Activity,
        onSuccess: () -> Unit,
        onFailure: (String) -> Unit
    ) {
        try {
            UmpDebugConfig.maybeResetConsent(activity, consentInformation)
            val params = UmpDebugConfig.buildConsentRequestParameters(activity)
            consentInformation.requestConsentInfoUpdate(
                activity,
                params,
                { onSuccess() },
                { requestError -> onFailure(requestError.message) }
            )
        } catch (t: Throwable) {
            onFailure(t.localizedMessage ?: "Consent update failed")
        }
    }

    override fun loadAndShowConsentFormIfRequired(
        activity: Activity,
        onDismissed: (String?) -> Unit
    ) {
        try {
            UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { formError ->
                onDismissed(formError?.message)
            }
        } catch (t: Throwable) {
            onDismissed(t.localizedMessage ?: "Failed to load consent form")
        }
    }

    override fun showPrivacyOptionsForm(
        activity: Activity,
        onDismissed: (String?) -> Unit
    ) {
        try {
            UserMessagingPlatform.showPrivacyOptionsForm(activity) { formError ->
                onDismissed(formError?.message)
            }
        } catch (t: Throwable) {
            onDismissed(t.localizedMessage ?: "Failed to display privacy options")
        }
    }
}

class GoogleMobileAdsGateway(private val applicationContext: Context) : MobileAdsGateway {
    override suspend fun initialize() {
        suspendCancellableCoroutine { continuation ->
            try {
                MobileAds.initialize(applicationContext) {
                    if (continuation.isActive) {
                        continuation.resume(Unit)
                    }
                }
            } catch (t: Throwable) {
                if (continuation.isActive) {
                    continuation.resumeWithException(t)
                }
            }
        }
    }
}

class AdConsentController(
    private val consentGateway: ConsentGateway,
    private val mobileAdsGateway: MobileAdsGateway,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val _uiState = MutableStateFlow(ConsentUiState())
    val uiState: StateFlow<ConsentUiState> = _uiState.asStateFlow()

    private val requestInFlight = AtomicBoolean(false)
    private val adsInitializeStarted = AtomicBoolean(false)

    fun refreshConsentIfNeeded(activity: Activity) {
        val current = _uiState.value
        if (current.isConsentChecked && current.canRequestAds && current.lastError == null) {
            ensureMobileAdsInitialized()
            return
        }
        if (!requestInFlight.compareAndSet(false, true)) {
            return
        }

        consentGateway.requestConsentInfoUpdate(
            activity = activity,
            onSuccess = {
                consentGateway.loadAndShowConsentFormIfRequired(activity) { formError ->
                    requestInFlight.set(false)
                    syncStateAfterConsentCheck(errorMessage = formError)
                }
            },
            onFailure = { updateError ->
                requestInFlight.set(false)
                Log.w(TAG, "Consent info update unavailable: $updateError")
                syncStateAfterConsentCheck(errorMessage = updateError)
            }
        )
    }

    fun showPrivacyOptionsForm(
        activity: Activity,
        onCompleted: (String?) -> Unit = {}
    ) {
        consentGateway.showPrivacyOptionsForm(activity) { formError ->
            syncStateAfterConsentCheck(errorMessage = formError)
            onCompleted(formError)
        }
    }

    private fun syncStateAfterConsentCheck(errorMessage: String?) {
        val canRequest = consentGateway.canRequestAds()
        val privacyRequired = consentGateway.isPrivacyOptionsRequired()
        Log.i(
            TAG,
            "Consent state updated: canRequestAds=$canRequest privacyOptionsRequired=$privacyRequired hasError=${errorMessage != null}"
        )

        _uiState.update { current ->
            current.copy(
                canRequestAds = canRequest,
                isAdsInitialized = if (canRequest) current.isAdsInitialized else false,
                isPrivacyOptionsRequired = privacyRequired,
                isConsentChecked = true,
                lastError = errorMessage
            )
        }

        if (canRequest) {
            ensureMobileAdsInitialized()
        }
    }

    private fun ensureMobileAdsInitialized() {
        if (_uiState.value.isAdsInitialized || !_uiState.value.canRequestAds) {
            return
        }
        if (adsInitializeStarted.compareAndSet(false, true)) {
            scope.launch(ioDispatcher) {
                try {
                    mobileAdsGateway.initialize()
                    Log.i(TAG, "MobileAds SDK initialized after consent approval")
                    _uiState.update { current ->
                        if (current.canRequestAds) {
                            current.copy(isAdsInitialized = true)
                        } else {
                            current
                        }
                    }
                } catch (t: Throwable) {
                    Log.w(TAG, "MobileAds initialization failed safely", t)
                    adsInitializeStarted.set(false)
                }
            }
        }
    }

    companion object {
        private const val TAG = "AdConsentController"
    }
}
