plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "dev.hyperqcy.hyperos"
    compileSdk = 37

    defaultConfig {
        minSdk = 35
        buildConfigField("String", "VERSION_NAME", "\"1.0.0\"")
        buildConfigField("int", "VERSION_CODE", "1")
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging.resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    packaging.resources.excludes += "/DebugProbesKt.bin"

    lint {
        disable += setOf("OldTargetApi", "ObsoleteSdkInt")
        warningsAsErrors = true
    }
}

dependencies {
    implementation(project(":hyperos:integration"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)
    compileOnly(libs.libxposed.api)
    implementation(libs.dexkit)

    testImplementation(libs.junit)
}
