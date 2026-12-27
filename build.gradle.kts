plugins {
    id("com.android.application") version "9.5.3" apply false
    // Compose compiler plugin. Version must match the Kotlin Gradle plugin (KGP)
    // that AGP's built-in Kotlin support uses (2.2.10 for AGP 9.0-9.5).
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.10" apply false
}
