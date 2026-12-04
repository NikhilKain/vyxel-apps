import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Secrets live in local.properties (never committed) — see README "Building from source"
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun secret(key: String): String = localProps.getProperty(key) ?: ""

val uiPreview = providers.gradleProperty("vyxelUiPreview").orNull == "true"

android {
    namespace = "com.vythera.vyxelapps"
    testBuildType = "release"
    compileSdk {
        version = release(37) {
            minorApiLevel = 0
        }
    }

    defaultConfig {
        applicationId = "com.vythera.vyxelapps"
        manifestPlaceholders["vyxelAppLabel"] = "Vyxel Apps"
        minSdk = 26
        targetSdk = 36
        versionCode = 22
        versionName = "1.1.9"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        // Credentials live in local.properties (never committed); absent in
        // forks/CI, which then produce an unsigned release APK as before.
        create("release") {
            val storePath = localProps.getProperty("signing.storeFile") ?: ""
            if (storePath.isNotEmpty()) {
                storeFile     = file(storePath)
                storePassword = localProps.getProperty("signing.storePassword")
                keyAlias      = localProps.getProperty("signing.keyAlias")
                keyPassword   = localProps.getProperty("signing.keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            if (uiPreview) applicationIdSuffix = ".uipreview"
        }
        release {
            testProguardFiles("test-proguard-rules.pro")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // Signed only when local.properties supplies a key; otherwise unsigned.
            if ((localProps.getProperty("signing.storeFile") ?: "").isNotEmpty())
                signingConfig = signingConfigs.getByName("release")
        }
        // Release-speed side-by-side install of the new UI: optimized like release (debug
        // builds of Compose are several times slower and were mistaken for app lag), but
        // debug-signed under the preview ID so it never replaces the user's real app.
        create("preview") {
            initWith(getByName("release"))
            applicationIdSuffix = ".uipreview"
            manifestPlaceholders["vyxelAppLabel"] = "Vyxel UI Preview"
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
        }
    }
    // One APK per CPU family, plus the universal one.
    //
    // Requested for people who want the smallest download for their phone. The
    // native code here is small (tens of KB across all four ABIs), so the per-ABI
    // files are only slightly smaller than the universal APK — which stays in the
    // release for anyone unsure which to pick, and for the self-updater's fallback.
    // Every file is signed with the same key and carries the same versionCode, so any
    // of them updates any other.
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
            isUniversalApk = true
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    kotlin {
        compilerOptions {
            // The Expressive shell is built on Material 3 Expressive, which is still
            // opt-in on the 1.5.0-alpha line (MaterialExpressiveTheme, MotionScheme,
            // LoadingIndicator, the wavy progress indicators).
            freeCompilerArgs.addAll(
                "-opt-in=androidx.compose.material3.ExperimentalMaterial3Api",
                "-opt-in=androidx.compose.material3.ExperimentalMaterial3ExpressiveApi",
                "-opt-in=androidx.compose.animation.ExperimentalSharedTransitionApi",
                "-opt-in=androidx.compose.foundation.ExperimentalFoundationApi",
                "-opt-in=kotlinx.coroutines.ExperimentalCoroutinesApi",
            )
        }
    }
    testOptions {
        // Pure-logic unit tests touch a few android.* stubs (Log, TextUtils);
        // returning defaults keeps them off Robolectric.
        unitTests.isReturnDefaultValues = true
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {

    implementation("io.coil-kt:coil-compose:2.6.0")

    // --- Expressive UI (com.vythera.vyxelapps.expressive) ---
    // Coil 3 sits alongside Coil 2 rather than replacing it: the Classic UI is built
    // against the Coil 2 API throughout, and the two live in different packages
    // (io.coil-kt vs io.coil-kt.coil3) so they don't collide.
    implementation("io.coil-kt.coil3:coil-compose:3.4.0")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.4.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
    implementation("androidx.datastore:datastore-preferences:1.1.7")
    implementation("io.github.kyant0:backdrop:2.0.0")
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")

    implementation("androidx.work:work-runtime-ktx:2.9.1")
    implementation("androidx.security:security-crypto:1.1.0-alpha06")
    // Sign in with Google (Credential Manager)
    implementation("androidx.credentials:credentials:1.5.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.5.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
    implementation("androidx.core:core-ktx:1.13.1")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.bouncycastle:bcprov-jdk18on:1.85")

    implementation(libs.androidx.compose.foundation.layout)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material3.windowSize)
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.compose.material:material-icons-extended:1.6.8")

    // Networking - for GitHub API calls
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-gson:3.0.0")

// ViewModel - for managing app state
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.3")

// Coroutines - for background API calls
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.ui.text.google.fonts)
    implementation(libs.androidx.compose.material3.adaptive.navigation.suite)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}

