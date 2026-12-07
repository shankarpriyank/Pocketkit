import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// The platform side of the text engine's WordSegmenter: word breaks with ICU's dictionaries, so
// Chinese, Japanese, Thai, Lao, Khmer and Burmese count like the site's Intl.Segmenter. Android uses
// android.icu.text.BreakIterator; iOS uses Foundation's word enumeration (the closest it has).
plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidLibrary)
}

kotlin {
    androidTarget {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }
    iosArm64()
    iosSimulatorArm64()

    sourceSets {
        commonMain.dependencies {
            api(projects.engines.text)
        }
    }
}

android {
    namespace = "app.pocketkit.textplatform"
    compileSdk = libs.versions.android.compileSdk.get().toInt()
    defaultConfig { minSdk = libs.versions.android.minSdk.get().toInt() }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
