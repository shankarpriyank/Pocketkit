import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Runs every engine's parity tests on Android itself (ART, Android's ICU regex engine, Android's
// number formatting), not just on the desktop JVM. It compiles the engines and their tests from
// the real source folders into one instrumented test APK; the fixtures ship as test assets.
//
//   ./gradlew :parity:android:connectedAndroidTest
plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidLibrary)
}

val engineDirs = listOf("text", "developer", "data", "security", "utilities").map { rootProject.file("engines/$it") }

kotlin {
    androidTarget {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }
    sourceSets {
        commonMain {
            kotlin.srcDir(rootProject.file("core/engine-api/src/commonMain/kotlin"))
            engineDirs.forEach { kotlin.srcDir(it.resolve("src/commonMain/kotlin")) }
            kotlin.srcDir(rootProject.file("engines/text-platform/src/commonMain/kotlin"))
            dependencies { implementation(libs.kotlinx.coroutines.core) }
        }
        androidMain {
            kotlin.srcDir(rootProject.file("core/engine-api/src/jvmMain/kotlin"))
            // The ICU word segmenter (Chinese, Japanese, Thai…), tested against Intl.Segmenter fixtures.
            kotlin.srcDir(rootProject.file("engines/text-platform/src/androidMain/kotlin"))
        }
        val androidInstrumentedTest by getting {
            kotlin.srcDir(rootProject.file("core/engine-api/src/jvmTest/kotlin"))
            engineDirs.forEach { kotlin.srcDir(it.resolve("src/jvmTest/kotlin")) }
            dependencies {
                implementation(kotlin("test-junit"))
                implementation(libs.kotlinx.serialization.json)
                implementation("androidx.test:runner:1.6.2")
                implementation("androidx.test.ext:junit:1.2.1")
            }
        }
    }
}

android {
    namespace = "app.pocketkit.parity"
    compileSdk = libs.versions.android.compileSdk.get().toInt()
    defaultConfig {
        minSdk = libs.versions.android.minSdk.get().toInt()
        testInstrumentationRunner = "app.pocketkit.parity.ParityRunner"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    sourceSets.getByName("androidTest").assets.srcDir(layout.buildDirectory.dir("parityAssets"))
    packaging { resources { excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "META-INF/LICENSE*") } }
}

// The fixtures go into the test APK under assets/fixtures/.
val copyFixtures by tasks.registering(Sync::class) {
    from(rootProject.file("parity/fixtures"))
    into(layout.buildDirectory.dir("parityAssets/fixtures"))
}
tasks.matching { it.name.startsWith("merge") && it.name.contains("AndroidTest") && it.name.endsWith("Assets") }.configureEach { dependsOn(copyFixtures) }
