// Android Gradle Plugin 9 includes Kotlin support, so only the Compose compiler plugin is added.
plugins {
    id("com.android.application") version "9.0.1" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.10" apply false
}
