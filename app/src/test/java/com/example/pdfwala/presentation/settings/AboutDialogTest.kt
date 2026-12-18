package com.example.pdfwala.presentation.settings

import android.content.Intent
import com.example.pdfwala.BuildConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AboutDialogTest {

    @Test
    fun createFeedbackEmailIntent_usesSendToAndConfiguredEmail() {
        val intent = createFeedbackEmailIntent()

        assertEquals(Intent.ACTION_SENDTO, intent.action)
        assertEquals("mailto", intent.data?.scheme)
        assertEquals("newstartofvk@gmail.com", intent.data?.schemeSpecificPart?.substringBefore("?"))
        assertTrue(intent.data.toString().contains("subject=PDFwala%20-%20Feedback"))
    }

    @Test
    fun buildConfig_providesVersionAndBuildValues() {
        val versionName: String = BuildConfig.VERSION_NAME
        val versionCode: Int = BuildConfig.VERSION_CODE
        assertTrue(versionName.isNotBlank())
        assertTrue(versionCode.toString().isNotBlank())
    }

    @Test
    fun privacyPolicySections_coverRequiredTopicsWithoutMisleadingClaims() {
        val fullPolicy = privacyPolicySections.joinToString("\n") { section ->
            "${section.title}\n${section.paragraphs.joinToString("\n")}"
        }

        assertTrue(fullPolicy.contains("Storage Access Framework"))
        assertTrue(fullPolicy.contains("pdfwala_database"))
        assertTrue(fullPolicy.contains("Google AdMob"))
        assertTrue(fullPolicy.contains("User Messaging Platform"))
        assertTrue(fullPolicy.contains("android.permission.INTERNET"))
        assertTrue(fullPolicy.contains("com.google.android.gms.permission.AD_ID"))
        assertTrue(fullPolicy.contains("android.permission.ACCESS_ADSERVICES_AD_ID"))
        assertTrue(fullPolicy.contains("android.permission.ACCESS_ADSERVICES_ATTRIBUTION"))
        assertTrue(fullPolicy.contains("android.permission.ACCESS_ADSERVICES_TOPICS"))
        assertTrue(fullPolicy.contains("excludes its local Room database (pdfwala_database and associated SQLite files) from Android cloud backup and device-to-device transfer"))
        assertTrue(fullPolicy.contains("theme preferences"))
        assertTrue(fullPolicy.contains("select your PDF documents"))
        assertTrue(fullPolicy.contains("bookmarks and reading progress are not restored"))
        assertTrue(fullPolicy.contains("India"))
        assertTrue(fullPolicy.contains("newstartofvk@gmail.com"))
        assertFalse(fullPolicy.contains("collects no data", ignoreCase = true))
    }

    @Test
    fun openSourceLicences_containsVerifiedLibrariesWithoutDuplicatesAndSeparatesProprietarySdks() {
        assertTrue(verifiedOpenSourceLicences.isNotEmpty())
        assertTrue(verifiedProprietarySdkNotices.isNotEmpty())

        val combined = verifiedOpenSourceLicences + verifiedProprietarySdkNotices
        assertEquals(
            combined.size,
            combined.map { it.libraryName }.distinct().size,
        )

        combined.forEach { entry ->
            assertTrue(entry.libraryName.isNotBlank())
            assertTrue(entry.artifacts.isNotBlank())
            assertTrue(entry.licenceName.isNotBlank())
            assertTrue(entry.noticeText.isNotBlank())
        }

        assertTrue(verifiedOpenSourceLicences.any { it.licenceName.contains("BSD 3-Clause") })
        assertTrue(verifiedOpenSourceLicences.any { it.licenceName == "MIT License" })
        assertTrue(verifiedOpenSourceLicences.any { it.licenceName.contains("Bouncy Castle") })
        assertFalse(verifiedOpenSourceLicences.any { it.artifacts.contains("play-services-ads") })
        assertTrue(verifiedProprietarySdkNotices.any { it.artifacts.contains("play-services-ads") })
    }
}
