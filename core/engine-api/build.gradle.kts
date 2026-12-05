import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Pure Kotlin module: no Android types. The JVM target serves Android and the tests; iOS is ready for later.
plugins {
    alias(libs.plugins.kotlinMultiplatform)
}

kotlin {
    jvm {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
        testRuns["test"].executionTask.configure {
            useJUnit()
            systemProperty("pocketkit.fixtures", rootProject.file("parity/fixtures").absolutePath)
        }
    }
    iosArm64()
    iosSimulatorArm64()

    sourceSets {
        commonMain.dependencies {
            api(libs.kotlinx.coroutines.core)
        }
        jvmTest.dependencies {
            implementation(kotlin("test-junit"))
            implementation(libs.kotlinx.serialization.json)
        }
    }
}
