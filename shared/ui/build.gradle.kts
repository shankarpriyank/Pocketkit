import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// The whole Pocketkit UI in Compose Multiplatform: theme, components, every screen and navigation.
plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinSerialization)
}

kotlin {
    androidTarget {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "PocketkitUi"
            isStatic = true
        }
    }

    sourceSets {
        commonMain.dependencies {
            api(projects.core.engineApi)
            api(projects.core.registry)
            api(projects.core.storage)
            api(projects.core.files)
            implementation(projects.engines.text)
            implementation(projects.engines.textPlatform)
            implementation(projects.engines.developer)
            implementation(projects.engines.data)
            implementation(projects.engines.security)
            implementation(projects.engines.utilities)

            api(compose.runtime)
            api(compose.foundation)
            implementation(compose.material3)
            api(compose.ui)
            implementation(compose.components.resources)
            implementation(libs.navigation.compose)
            implementation(libs.lifecycle.viewmodel.compose)
            implementation(libs.lifecycle.runtime.compose)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
        }
        androidMain.dependencies {
            implementation(libs.androidx.activity.compose)
            implementation(libs.androidx.core.ktx)
            implementation(libs.kotlinx.coroutines.android)
        }
    }
}

android {
    namespace = "app.pocketkit.ui"
    compileSdk = libs.versions.android.compileSdk.get().toInt()
    defaultConfig { minSdk = libs.versions.android.minSdk.get().toInt() }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

compose.resources {
    publicResClass = false
    packageOfResClass = "app.pocketkit.ui.generated"
    generateResClass = always
}
