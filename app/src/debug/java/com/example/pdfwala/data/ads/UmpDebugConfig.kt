package com.example.pdfwala.data.ads

import android.app.Activity
import android.util.Log
import com.google.android.ump.ConsentDebugSettings
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters

internal object UmpDebugConfig {
    private const val TAG = "UmpDebugConfig"
    private const val EXTRA_UMP_RESET_CONSENT = "ump_reset_consent"
    private const val EXTRA_UMP_DEBUG_GEOGRAPHY = "ump_debug_geography"
    private const val EXTRA_UMP_TEST_DEVICE_ID = "ump_test_device_id"

    fun maybeResetConsent(activity: Activity, consentInformation: ConsentInformation) {
        val intent = activity.intent ?: return
        if (intent.getBooleanExtra(EXTRA_UMP_RESET_CONSENT, false)) {
            intent.removeExtra(EXTRA_UMP_RESET_CONSENT)
            Log.i(TAG, "Resetting UMP consent state for debug verification")
            consentInformation.reset()
        }
    }

    fun buildConsentRequestParameters(activity: Activity): ConsentRequestParameters {
        val intent = activity.intent ?: return ConsentRequestParameters.Builder().build()
        val geographyArg = intent.getStringExtra(EXTRA_UMP_DEBUG_GEOGRAPHY)?.trim()?.uppercase()
        val testDeviceId = intent.getStringExtra(EXTRA_UMP_TEST_DEVICE_ID)?.trim()

        if (geographyArg.isNullOrEmpty() && testDeviceId.isNullOrEmpty()) {
            return ConsentRequestParameters.Builder().build()
        }

        val debugBuilder = ConsentDebugSettings.Builder(activity)
        when (geographyArg) {
            "EEA" -> debugBuilder.setDebugGeography(ConsentDebugSettings.DebugGeography.DEBUG_GEOGRAPHY_EEA)
            "REGULATED_US_STATE", "US" ->
                debugBuilder.setDebugGeography(ConsentDebugSettings.DebugGeography.DEBUG_GEOGRAPHY_REGULATED_US_STATE)
            "OTHER" -> debugBuilder.setDebugGeography(ConsentDebugSettings.DebugGeography.DEBUG_GEOGRAPHY_OTHER)
            "DISABLED" -> debugBuilder.setDebugGeography(ConsentDebugSettings.DebugGeography.DEBUG_GEOGRAPHY_DISABLED)
        }
        if (!testDeviceId.isNullOrEmpty()) {
            debugBuilder.addTestDeviceHashedId(testDeviceId)
        }
        Log.i(TAG, "Using UMP debug geography=${geographyArg ?: "DEFAULT"} hasTestDevice=${!testDeviceId.isNullOrEmpty()}")
        return ConsentRequestParameters.Builder()
            .setConsentDebugSettings(debugBuilder.build())
            .build()
    }
}
