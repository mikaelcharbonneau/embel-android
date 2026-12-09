import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// The Supabase address and publishable key come from embel.properties at the repository's root
// (ignored by git; see README). Without them the app still builds and says it isn't connected.
val embel = Properties().apply {
    val file = rootProject.file("embel.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

fun embelValue(name: String, default: String = ""): String =
    (embel.getProperty(name) ?: default).trim().replace("\\", "\\\\").replace("\"", "\\\"")

android {
    namespace = "com.embel.android"
    // Compose 1.13 (BOM 2026.11.01) needs the 37.1 minor SDK release or newer.
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "com.embel.android"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"

        buildConfigField("String", "SUPABASE_HOST", "\"${embelValue("SUPABASE_HOST")}\"")
        buildConfigField("String", "SUPABASE_PUBLISHABLE_KEY", "\"${embelValue("SUPABASE_PUBLISHABLE_KEY")}\"")
        buildConfigField("String", "EMBEL_WEB_HOST", "\"${embelValue("EMBEL_WEB_HOST", "www.embel.xyz")}\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.browser)
    implementation(libs.androidx.window)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.extended)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.supabase.auth)
    implementation(libs.ktor.client.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.play.billing)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
