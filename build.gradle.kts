// Versions live in gradle/libs.versions.toml. AGP 9 builds Kotlin itself, so there is no
// separate Kotlin Android plugin; the Compose and serialization plugins set the Kotlin version.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
}
