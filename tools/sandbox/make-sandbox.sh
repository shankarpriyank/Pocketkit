#!/bin/zsh
# Creates a small standalone Gradle build that compiles and tests ONE engine port against the
# real engine-api sources, with its own build folder, so several ports can build at the same time
# without sharing (and locking) the main project's build.
#
# Usage: tools/sandbox/make-sandbox.sh <sandbox-dir> <main-src-dir> <test-src-dir>
#   <main-src-dir>  your engine's commonMain folder in the real project (created if missing)
#   <test-src-dir>  your engine's jvmTest folder in the real project (created if missing)
#
# Then: cd <sandbox-dir> && ./gradlew :engine:jvmTest            (parity tests)
#       cd <sandbox-dir> && ./gradlew :engine:compileKotlinIosArm64 (proves the code is common Kotlin)
# Add sandbox-only dependencies in <sandbox-dir>/engine/build.gradle.kts and list them in your report.
set -e
REAL=${0:A:h:h:h}
SB=${1:?sandbox dir}
MAIN=${2:A}
TEST=${3:A}
mkdir -p "$SB/engine-api" "$SB/engine" "$MAIN" "$TEST"
cp "$REAL/gradlew" "$SB/"
mkdir -p "$SB/gradle/wrapper" && cp "$REAL/gradle/wrapper/"* "$SB/gradle/wrapper/"
cp "$REAL/gradle.properties" "$SB/gradle.properties"

cat > "$SB/settings.gradle.kts" <<KTS
rootProject.name = "pocketkit-sandbox"
pluginManagement { repositories { mavenCentral(); gradlePluginPortal(); google() } }
dependencyResolutionManagement { repositories { mavenCentral(); google() } }
include(":engine-api", ":engine")
KTS

cat > "$SB/build.gradle.kts" <<KTS
plugins { id("org.jetbrains.kotlin.multiplatform") version "2.2.21" apply false }
KTS

cat > "$SB/engine-api/build.gradle.kts" <<KTS
plugins { id("org.jetbrains.kotlin.multiplatform") }
kotlin {
    jvm()
    iosArm64()
    sourceSets {
        commonMain {
            kotlin.srcDir("$REAL/core/engine-api/src/commonMain/kotlin")
            dependencies { api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2") }
        }
        jvmMain { kotlin.srcDir("$REAL/core/engine-api/src/jvmMain/kotlin") }
        iosMain { kotlin.srcDir("$REAL/core/engine-api/src/iosMain/kotlin") }
    }
}
KTS

cat > "$SB/engine/build.gradle.kts" <<KTS
plugins { id("org.jetbrains.kotlin.multiplatform") }
kotlin {
    jvm {
        testRuns["test"].executionTask.configure {
            useJUnit()
            systemProperty("pocketkit.fixtures", "$REAL/parity/fixtures")
        }
    }
    iosArm64()
    sourceSets {
        commonMain {
            kotlin.srcDir("$MAIN")
            dependencies {
                api(project(":engine-api"))
                // Sandbox-only dependencies go here. List each one in your report.
            }
        }
        jvmTest {
            kotlin.srcDir("$TEST")
            dependencies {
                implementation(kotlin("test-junit"))
                implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
            }
        }
    }
}
KTS
echo "Sandbox ready at $SB"
echo "  main sources: $MAIN"
echo "  test sources: $TEST"
