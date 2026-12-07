rootProject.name = "Pocketkit"

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}

// Pure Kotlin Multiplatform modules (no Android types): JVM for tests and Android, iOS for later.
include(":core:engine-api")
include(":core:registry")
include(":engines:text")
include(":engines:developer")
include(":engines:data")
include(":engines:security")
include(":engines:utilities")

// Multiplatform modules with Android-specific code.
include(":core:storage")
include(":core:files")
include(":engines:text-platform")
include(":shared:ui")

// The Android app: entry points, manifest, services, widget.
include(":androidApp")
include(":parity:android")
