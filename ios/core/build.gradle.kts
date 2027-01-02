plugins {
    kotlin("multiplatform")
    kotlin("plugin.serialization")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
}
// The app itself: the Android sources, made ready for iOS by tools/prepare.py.
val prepareSources = tasks.register<Exec>("prepareSources") {
    workingDir = rootDir
    commandLine("python3", "tools/prepare.py", "--out", layout.buildDirectory.dir("prepared").get().asFile.path)
    inputs.dir(rootDir.resolve("../app/src/main"))
    inputs.dir(rootDir.resolve("../app/src/sideload"))
    inputs.dir(rootDir.resolve("tools"))
    inputs.dir(rootDir.resolve("overrides"))
    inputs.dir(rootDir.resolve("../web/lib/shared"))
    // Without these a build with keys would take over what one without them made.
    for (k in listOf("APP_ANON_KEY", "SUPABASE_URL", "SUPABASE_ANON_KEY", "GOOGLE_WEB_CLIENT_ID", "TMDB_API_KEY", "TRAKT_CLIENT_ID", "TRAKT_CLIENT_SECRET", "MDBLIST_CLIENT_ID", "TELEGRAM_API_ID", "TELEGRAM_API_HASH", "ARVIO_PARTNER")) inputs.property(k, (System.getenv(k) ?: "").hashCode())
    outputs.dir(layout.buildDirectory.dir("prepared"))
}
// The Android app's own unit tests, run against what iOS makes of the same code.
val prepareTests = tasks.register<Exec>("prepareTests") {
    workingDir = rootDir
    commandLine("python3", "tools/tests.py", "--out", layout.buildDirectory.dir("prepared-tests").get().asFile.path)
    inputs.dir(rootDir.resolve("../app/src/test"))
    inputs.dir(rootDir.resolve("../app/src/testSideload"))
    inputs.dir(rootDir.resolve("tools"))
    outputs.dir(layout.buildDirectory.dir("prepared-tests"))
}
kotlin {
    iosArm64()
    iosSimulatorArm64()
    applyDefaultHierarchyTemplate()
    compilerOptions {
        suppressWarnings = true
        freeCompilerArgs.addAll("-Xallow-kotlin-package", "-Xexpect-actual-classes")
        optIn.addAll("kotlin.ExperimentalUnsignedTypes", "kotlinx.cinterop.ExperimentalForeignApi", "kotlin.time.ExperimentalTime",
            "androidx.compose.ui.ExperimentalComposeUiApi", "androidx.compose.ui.InternalComposeUiApi", "kotlin.io.encoding.ExperimentalEncodingApi")
    }
    sourceSets {
        iosMain {
            kotlin.srcDir(prepareSources.map { layout.buildDirectory.dir("prepared/kotlin") })
            dependencies { api(project(":compat")) }
        }
        iosTest {
            kotlin.srcDir(prepareTests.map { layout.buildDirectory.dir("prepared-tests") })
            dependencies {
                implementation(kotlin("test"))
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
            }
        }
    }
}
tasks.withType<org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeTest>().configureEach {
    ignoreFailures = true
    testLogging { events("failed"); exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.SHORT }
}
