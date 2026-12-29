plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "dev.hyperqcy.bluetooth"
    compileSdk = 37

    defaultConfig {
        minSdk = 35
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        // The connection tests run code that logs and reads the clock.
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    api(project(":core:protocol"))
    implementation(libs.kotlinx.coroutines.android)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.mockito.core)
}
