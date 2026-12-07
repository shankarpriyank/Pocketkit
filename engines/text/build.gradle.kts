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
            // The fixtures are read through the property above; declaring them makes a new fixture rerun the tests.
            inputs.dir(rootProject.file("parity/fixtures")).withPropertyName("fixtures").withPathSensitivity(PathSensitivity.RELATIVE)
            // POCKETKIT_DUMP=<file> writes every fuzz-corpus difference there (the assertion shows the first few).
            System.getenv("POCKETKIT_DUMP")?.let { systemProperty("pocketkit.dumpFailures", it) }
        }
    }
    iosArm64()
    iosSimulatorArm64()

    sourceSets {
        commonMain.dependencies {
            api(projects.core.engineApi)
        }
        jvmTest.dependencies {
            implementation(kotlin("test-junit"))
            implementation(libs.kotlinx.serialization.json)
        }
    }
}
