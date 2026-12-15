plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "dev.hyperqcy.designsystem"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        minSdk = 35
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    api(platform(libs.compose.bom))
    api(libs.compose.ui)
    api(libs.compose.foundation)
    api(libs.compose.foundation.layout)

    api(libs.miuix.ui)
    api(libs.miuix.preference)
    api(libs.miuix.icons)

    // ZeroUI carries both component families (Miuix and Material 3) behind one API.
    api(libs.zeroui.kit)
}
