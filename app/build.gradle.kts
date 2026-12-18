plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.example.pdfwala"
    compileSdk = 37

    defaultConfig {
        applicationId = "in.niyammitra.pdfwala"
        minSdk = 28
        targetSdk = 37
        versionCode = 3
        versionName = "1.0.2"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    fun resolveBuildConfigOrEnv(name: String): String? =
        providers.gradleProperty(name).orNull?.trim()?.takeIf { it.isNotEmpty() }
            ?: providers.environmentVariable(name).orNull?.trim()?.takeIf { it.isNotEmpty() }

    val testAdMobAppId = "ca-app-pub-3940256099942544~3347511713"
    val testBannerAdUnitId = "ca-app-pub-3940256099942544/6300978111"
    val testAdMobPublisherPrefix = "ca-app-pub-3940256099942544"
    val appIdRegex = Regex("""^ca-app-pub-\d+~\d+$""")
    val adUnitIdRegex = Regex("""^ca-app-pub-\d+/\d+$""")

    val releaseAdMobAppId = resolveBuildConfigOrEnv("PDFWALA_ADMOB_APP_ID")
    val releaseBannerAdUnitId = resolveBuildConfigOrEnv("PDFWALA_ADMOB_BANNER_UNIT_ID")

    val releaseKeystorePath =
        resolveBuildConfigOrEnv("PDFWALA_KEYSTORE_PATH")
            ?: resolveBuildConfigOrEnv("android.injected.signing.store.file")
    val releaseKeystoreFile = releaseKeystorePath?.let { rootProject.file(it) }
    val releaseKeystorePassword =
        resolveBuildConfigOrEnv("PDFWALA_KEYSTORE_PASSWORD")
            ?: resolveBuildConfigOrEnv("android.injected.signing.store.password")
    val releaseKeyAlias =
        resolveBuildConfigOrEnv("PDFWALA_KEY_ALIAS")
            ?: resolveBuildConfigOrEnv("android.injected.signing.key.alias")
    val releaseKeyPassword =
        resolveBuildConfigOrEnv("PDFWALA_KEY_PASSWORD")
            ?: resolveBuildConfigOrEnv("android.injected.signing.key.password")

    val hasCompleteReleaseSigning =
        releaseKeystoreFile != null &&
            releaseKeystoreFile.isFile &&
            !releaseKeystorePassword.isNullOrEmpty() &&
            !releaseKeyAlias.isNullOrEmpty() &&
            !releaseKeyPassword.isNullOrEmpty()

    signingConfigs {
        if (hasCompleteReleaseSigning) {
            create("release") {
                storeFile = releaseKeystoreFile
                storePassword = releaseKeystorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildFeatures {
        buildConfig = true
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            if (hasCompleteReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            manifestPlaceholders["admobAppId"] =
                releaseAdMobAppId ?: "UNCONFIGURED_RELEASE_ADMOB_APP_ID"
            buildConfigField(
                "String",
                "ADMOB_BANNER_AD_UNIT_ID",
                "\"${releaseBannerAdUnitId ?: "UNCONFIGURED_RELEASE_ADMOB_BANNER_UNIT_ID"}\""
            )
            buildConfigField("boolean", "USING_TEST_ADMOB_IDS", "false")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "src/main/keepRules/rules.keep",
            )
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**", "com.example.pdfwala.**")
            }
        }
        debug {
            applicationIdSuffix = ".debug"
            isMinifyEnabled = false
            isShrinkResources = false
            manifestPlaceholders["admobAppId"] = testAdMobAppId
            buildConfigField("String", "ADMOB_BANNER_AD_UNIT_ID", "\"$testBannerAdUnitId\"")
            buildConfigField("boolean", "USING_TEST_ADMOB_IDS", "true")
        }
    }

    gradle.taskGraph.whenReady {
        val executingReleaseTask = allTasks.any { task ->
            task.project == project && task.name.contains("Release")
        }
        if (executingReleaseTask) {
            val missingOrInvalid = mutableListOf<String>()
            if (releaseAdMobAppId.isNullOrEmpty()) {
                missingOrInvalid += "PDFWALA_ADMOB_APP_ID is not set"
            } else if (
                releaseAdMobAppId == testAdMobAppId ||
                releaseAdMobAppId.startsWith(testAdMobPublisherPrefix) ||
                !appIdRegex.matches(releaseAdMobAppId)
            ) {
                missingOrInvalid += "PDFWALA_ADMOB_APP_ID must be a valid non-test production AdMob App ID"
            }

            if (releaseBannerAdUnitId.isNullOrEmpty()) {
                missingOrInvalid += "PDFWALA_ADMOB_BANNER_UNIT_ID is not set"
            } else if (
                releaseBannerAdUnitId == testBannerAdUnitId ||
                releaseBannerAdUnitId.startsWith(testAdMobPublisherPrefix) ||
                !adUnitIdRegex.matches(releaseBannerAdUnitId)
            ) {
                missingOrInvalid += "PDFWALA_ADMOB_BANNER_UNIT_ID must be a valid non-test production AdMob Banner Unit ID"
            }

            if (releaseKeystorePath.isNullOrEmpty()) {
                missingOrInvalid += "PDFWALA_KEYSTORE_PATH is not set"
            } else if (releaseKeystoreFile == null || !releaseKeystoreFile.isFile) {
                missingOrInvalid += "PDFWALA_KEYSTORE_PATH does not point to an existing keystore file"
            }
            if (releaseKeystorePassword.isNullOrEmpty()) {
                missingOrInvalid += "PDFWALA_KEYSTORE_PASSWORD is not set"
            }
            if (releaseKeyAlias.isNullOrEmpty()) {
                missingOrInvalid += "PDFWALA_KEY_ALIAS is not set"
            }
            if (releaseKeyPassword.isNullOrEmpty()) {
                missingOrInvalid += "PDFWALA_KEY_PASSWORD is not set"
            }

            if (missingOrInvalid.isNotEmpty()) {
                throw GradleException(
                    "Release build blocked: production AdMob IDs and release signing must be configured via external Gradle properties, environment variables, or Android Studio's Generate Signed App Bundle / APK wizard (no fallback to test IDs or debug signing):\n" +
                        missingOrInvalid.joinToString(separator = "\n") { " - $it" }
                )
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation("androidx.compose.material:material-icons-core")
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.navigation.compose)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.pdfbox.android)
    implementation(libs.androidx.pdf.compose)
    implementation(libs.androidx.pdf.document.service)
    implementation(libs.play.services.ads)
    implementation(libs.play.services.mlkit.document.scanner)
    implementation(libs.user.messaging.platform)

    testImplementation(libs.junit)
    testImplementation(libs.androidx.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)

    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)

    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
