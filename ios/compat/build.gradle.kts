plugins {
    kotlin("multiplatform")
    kotlin("plugin.serialization")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
}
// The names the Android sources expect (android.*, java.*, okhttp3.*, ...), written for iOS.
kotlin {
    iosArm64()
    iosSimulatorArm64()
    applyDefaultHierarchyTemplate()
    compilerOptions {
        // Names that are always in scope on Android (java.lang.*, kotlin.jvm.*) live in package `kotlin` here.
        freeCompilerArgs.addAll("-Xallow-kotlin-package", "-Xexpect-actual-classes", "-Xcontext-parameters", "-Xsuppress-version-warnings")
        optIn.addAll("kotlin.ExperimentalUnsignedTypes", "kotlin.contracts.ExperimentalContracts", "kotlinx.coroutines.DelicateCoroutinesApi", "kotlinx.coroutines.ExperimentalCoroutinesApi", "kotlinx.cinterop.ExperimentalForeignApi", "kotlinx.cinterop.BetaInteropApi",
            "kotlin.experimental.ExperimentalNativeApi", "kotlin.native.runtime.NativeRuntimeApi", "kotlin.concurrent.atomics.ExperimentalAtomicApi", "kotlin.time.ExperimentalTime",
            "androidx.compose.ui.ExperimentalComposeUiApi", "androidx.compose.ui.InternalComposeUiApi", "kotlin.io.encoding.ExperimentalEncodingApi")
    }
    sourceSets {
        iosMain.dependencies {
            api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
            api("org.jetbrains.kotlinx:kotlinx-serialization-json:1.11.0")
            api("com.squareup.okio:okio:3.17.0")
            api("org.jetbrains.compose.runtime:runtime:1.11.1")
            api("org.jetbrains.compose.ui:ui:1.11.1")
            api("org.jetbrains.compose.ui:ui-backhandler:1.11.1")
            api("org.jetbrains.compose.foundation:foundation:1.11.1")
            api("org.jetbrains.compose.animation:animation:1.11.1")
            api("org.jetbrains.compose.material:material:1.11.1")
            api("org.jetbrains.compose.material:material-icons-extended:1.7.3")
            api("org.jetbrains.compose.material3:material3:1.9.0")
            api("org.jetbrains.androidx.lifecycle:lifecycle-viewmodel-compose:2.10.0")
            api("org.jetbrains.androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
            api("org.jetbrains.androidx.navigation:navigation-compose:2.9.2")
            api("androidx.datastore:datastore-preferences-core:1.2.0")
            api("androidx.datastore:datastore-core-okio:1.2.0")
            api("androidx.sqlite:sqlite-bundled:2.6.2")
            api("io.coil-kt.coil3:coil-compose:3.4.0")
            api("io.coil-kt.coil3:coil-svg:3.4.0")
            api("com.fleeksoft.ksoup:ksoup:0.2.6")
            api("io.github.dokar3:quickjs-kt:1.0.5")
        }
    }
}
