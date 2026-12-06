package com.example.pdfwala.data.ads

import android.app.Activity
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters

internal object UmpDebugConfig {
    fun maybeResetConsent(
        @Suppress("UNUSED_PARAMETER") activity: Activity,
        @Suppress("UNUSED_PARAMETER") consentInformation: ConsentInformation
    ) = Unit

    fun buildConsentRequestParameters(
        @Suppress("UNUSED_PARAMETER") activity: Activity
    ): ConsentRequestParameters = ConsentRequestParameters.Builder().build()
}
