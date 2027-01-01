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
    outputs.dir(layout.buildDirectory.dir("prepared"))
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
    }
}
