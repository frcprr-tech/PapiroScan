// Nota AGP 9.5+: Kotlin viene integrado (Built-in Kotlin). NO aplicar org.jetbrains.kotlin.android.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
}
