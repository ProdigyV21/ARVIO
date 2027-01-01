plugins {
    kotlin("multiplatform")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
}
// What the Xcode project sees of the app: a few calls, and the jobs it has to do for it.
kotlin {
    listOf(iosArm64(), iosSimulatorArm64()).forEach {
        it.binaries.framework {
            baseName = "ArvioApp"
            isStatic = true
            binaryOption("bundleId", "com.arvio.app.core")
        }
    }
    applyDefaultHierarchyTemplate()
    compilerOptions {
        suppressWarnings = true
        freeCompilerArgs.addAll("-Xallow-kotlin-package")
        optIn.addAll("kotlinx.cinterop.ExperimentalForeignApi", "androidx.compose.ui.ExperimentalComposeUiApi", "androidx.compose.ui.InternalComposeUiApi", "kotlinx.coroutines.DelicateCoroutinesApi")
    }
    sourceSets { iosMain.dependencies { implementation(project(":core")) } }
}
