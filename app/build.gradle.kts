import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

/**
 * Optional release signing. Create `keystore.properties` in the repository root (it is
 * gitignored) with:
 *
 *   storeFile=/absolute/path/to/hyperqcy.jks
 *   storePassword=…
 *   keyAlias=hyperqcy
 *   keyPassword=…
 *
 * Without that file a release build is signed with the debug key, so testers can install it
 * and the build stays reproducible on a clean machine.
 */
val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties().also { properties ->
    if (keystorePropertiesFile.exists()) {
        keystorePropertiesFile.inputStream().use { properties.load(it) }
    }
}

android {
    namespace = "dev.hyperqcy"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "dev.hyperqcy"
        minSdk = 35
        targetSdk = 36
        versionCode = 7
        versionName = "4.0"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    /**
     * Release signing uses [keystoreProperties] from the repository root; without that file
     * the release variant is signed with the debug key so test builds stay installable.
     */
    signingConfigs {
        create("release") {
            if (keystorePropertiesFile.exists()) {
                storeFile = file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            // No obfuscation for now: release builds stay byte-comparable with debug and the
            // APK is easy to inspect if a headset misbehaves.
            isMinifyEnabled = false
            isShrinkResources = false
            signingConfig = if (keystorePropertiesFile.exists()) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        // The view model tests run code that reads the clock and builds intents.
        unitTests.isReturnDefaultValues = true
        // PageScreenshots draws every page with Robolectric, which reads the merged resources.
        unitTests.isIncludeAndroidResources = true
        unitTests.all { test ->
            test.maxHeapSize = "1536m"
            // ./gradlew :app:testDebugUnitTest --tests '*PageScreenshots*' -Pscreenshots=<folder>
            providers.gradleProperty("screenshots").orNull?.let { test.systemProperty("screenshots", it) }
            providers.gradleProperty("shotFilter").orNull?.let { test.systemProperty("shotFilter", it) }
        }
    }
}

dependencies {
    implementation(project(":core:protocol"))
    implementation(project(":core:bluetooth"))
    implementation(project(":ui:designsystem"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.ui.tooling.preview)

    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.mockito.core)
    testImplementation(libs.robolectric)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)

    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.compose.ui.test.manifest)
}
