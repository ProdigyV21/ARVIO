# ============================================
# ARVIO ProGuard/R8 Rules
# Production-ready optimization rules
# ============================================

# ============================================
# General Android optimizations
# ============================================
-optimizationpasses 5
-dontusemixedcaseclassnames
-verbose

# Keep source file names and line numbers for crash reports
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# ============================================
# Log stripping for release builds
# Remove debug/verbose/info logs for maximum performance
# ============================================
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}

# Also strip debug/verbose/info custom AppLogger methods
-assumenosideeffects class com.arflix.tv.util.AppLogger {
    public static void v(...);
    public static void d(...);
    public static void i(...);
}

# Strip Kotlin debug assertions in release
-assumenosideeffects class kotlin.jvm.internal.Intrinsics {
    public static void checkNotNull(...);
    public static void checkNotNullParameter(...);
    public static void checkNotNullExpressionValue(...);
    public static void checkParameterIsNotNull(...);
    public static void checkExpressionValueIsNotNull(...);
}

# ============================================
# Kotlin specific rules
# ============================================
-keep class kotlin.Metadata { *; }
-keepclassmembers class kotlin.Metadata {
    public <methods>;
}

# Kotlin coroutines
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-keepclassmembernames class kotlinx.** {
    volatile <fields>;
}

# ============================================
# Retrofit / OkHttp
# ============================================
-keep,allowobfuscation,allowoptimization interface * {
    @retrofit2.http.* <methods>;
}

-keepattributes Signature
-keepattributes Exceptions

# OkHttp platform used only on JVM and when Conscrypt dependency is available
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# ============================================
# Gson serialization
# ============================================
-keepattributes *Annotation*
-keep class com.google.gson.** { *; }
-keep class com.arflix.tv.data.model.** { *; }
-keep class com.arflix.tv.data.api.** { *; }

# Addon entries from storage and account sync are parsed through these (AddonPayloadParsing.kt).
-keep class com.arflix.tv.data.repository.StoredAddonPayload { *; }
-keep class com.arflix.tv.data.repository.ManifestPayload { *; }
-keep class com.arflix.tv.data.repository.CatalogPayload { *; }
-keep class com.arflix.tv.data.repository.ExtraPayload { *; }
-keep class com.arflix.tv.data.repository.AddonLiveStream { *; }
-keep class com.arflix.tv.data.repository.AddonLiveStreamCache$Stored { *; }

# Xtream VOD/series/category catalogues are read through Gson as XtreamDiskCache<T>
# (TypeToken.getParameterized). R8 full mode drops the class Signature of a class that
# is not kept, so Gson saw a class without type parameters and threw before any network
# call: no IPTV movies or series at all in the Play 2.6 build (issue #1210).
-keep,allowobfuscation class com.arflix.tv.data.repository.XtreamDiskCache { *; }

# Manual Xtream VOD links (#1218) are stored as JSON and must read back after app updates.
-keep class com.arflix.tv.data.repository.IptvManualVodLink { *; }

# Links to other apps are saved with a title's source list.
-keep class com.arflix.tv.data.repository.AddonNotice { *; }

# Calendar's persisted schedule is read through Gson, including after app updates.
-keep class com.arflix.tv.data.repository.CalendarTvSchedule { *; }

# SIMKL playback checkpoints must retain stable JSON fields in optimized releases.
-keep class com.arflix.tv.data.repository.simkl.SimklSyncService$PersistedSimklSnapshot { *; }

# Complete sports catalogue cache is deserialized reflectively in signed builds.
-keep class com.arflix.tv.ui.screens.tv.live.SportsScheduleSnapshot { *; }
-keep class com.arflix.tv.ui.screens.tv.live.SportsScheduleKey { *; }
-keep class com.arflix.tv.ui.screens.tv.live.SportsGuideEvent { *; }
-keep enum com.arflix.tv.ui.screens.tv.live.GuideSport { *; }

# Keep generic type information for Gson
-keep class com.google.gson.reflect.TypeToken { *; }
-keep class * extends com.google.gson.reflect.TypeToken

# Prevent R8 from removing fields used by Gson reflection
-keepclassmembers,allowobfuscation class * {
    @com.google.gson.annotations.SerializedName <fields>;
}

# Keep enum field names for Gson (used in Trakt outbox persistence)
-keepclassmembers enum com.arflix.tv.data.repository.TraktOutboxAction { *; }

# ============================================
# ExoPlayer / Media3
# ============================================
-keep class androidx.media3.** { *; }
-keep interface androidx.media3.** { *; }
-dontwarn androidx.media3.**

# FFmpeg decoder extension
-keep class org.jellyfin.media3.** { *; }
-dontwarn org.jellyfin.media3.**

# ============================================
# Sideload plugin runtime / extractor stack
# ============================================
# CloudStream/NewPipe/Jackson pull a few optional JVM helper integrations that
# are not available or not needed on Android release builds. Keep R8 strict for
# app code, but suppress those optional adapter references so sideload release
# minification can complete.
-dontwarn com.google.re2j.**
-dontwarn com.sun.jna.**
-dontwarn edu.umd.cs.findbugs.annotations.**
-dontwarn javax.script.**
-dontwarn org.mozilla.javascript.**

# CloudStream API & Dependencies (External plugins are compiled against these)
-keep class com.lagradost.** { *; }
-keep interface com.lagradost.** { *; }
-dontwarn com.lagradost.**

-keep class org.jsoup.** { *; }
-keep interface org.jsoup.** { *; }
-dontwarn org.jsoup.**

-keep class com.fasterxml.jackson.** { *; }
-keep interface com.fasterxml.jackson.** { *; }
-dontwarn com.fasterxml.jackson.**

# ============================================
# App code (both flavors)
# ============================================
# App classes may be renamed, inlined and shrunk, but every field and constructor of a
# class that survives keeps its name and generic signature: many app types (outside
# data.model / data.api) are read and written with Gson by field name, persisted in
# DataStore, or synced to the cloud. Keeping constructors stops R8 full mode from
# treating a Gson-only class as never instantiated, and keeps Kotlin default values.
-keepclassmembers class com.arflix.tv.** {
    <fields>;
    <init>(...);
}

# Retrofit suspend functions in R8 full mode (bundled in Retrofit 2.10+, this is 2.9).
-keep,allowobfuscation,allowshrinking interface retrofit2.Call
-keep,allowobfuscation,allowshrinking class retrofit2.Response
-keep,allowobfuscation,allowshrinking class kotlin.coroutines.Continuation

# The sideload flavor still keeps every app, Hilt, Compose and Coil class whole
# (proguard-sideload-keep.pro). The Play flavor relies on the libraries' own
# consumer rules for Hilt/Dagger, Compose and Coil so R8 can optimize that code.

# Suppress warnings for Hilt generated classes
-dontwarn com.arflix.tv.**_GeneratedInjector
-dontwarn dagger.hilt.internal.aggregatedroot.codegen.**
-dontwarn hilt_aggregated_deps.**
-dontwarn androidx.compose.**

# ============================================
# AndroidX / Lifecycle
# ============================================
-keep class * extends androidx.lifecycle.ViewModel { *; }
-keep class * extends androidx.lifecycle.AndroidViewModel { *; }

# ============================================
# Supabase
# ============================================
-keep class io.github.jan.supabase.** { *; }
-dontwarn io.github.jan.supabase.**

# Ktor (used by Supabase)
-keep class io.ktor.** { *; }
-dontwarn io.ktor.**

# ============================================
# Google Cast SDK
# ============================================
-keep class com.google.android.gms.cast.** { *; }
-keep class com.google.android.gms.cast.framework.** { *; }
-keep class com.arflix.tv.cast.CastOptionsProvider { *; }
-dontwarn com.google.android.gms.cast.**

# ============================================
# Google Sign-In / Credentials
# ============================================
-keep class com.google.android.gms.auth.** { *; }
-keep class androidx.credentials.** { *; }
-dontwarn com.google.android.gms.**

# ============================================
# Firebase Crashlytics
# ============================================
-keepattributes SourceFile,LineNumberTable
-keep public class * extends java.lang.Exception
-keep class com.google.firebase.crashlytics.** { *; }

-dontwarn coil.**

# ============================================
# Warnings to suppress
# ============================================
-dontwarn org.slf4j.**
-dontwarn java.lang.invoke.StringConcatFactory
-dontwarn javax.annotation.**
-dontwarn kotlin.reflect.jvm.internal.**

# Retrofit needs generic signatures on service methods such as
# Response<List<TraktWatchlistItem>>. Keep these after all other attribute
# rules so release minification cannot strip them and break live Trakt sync.
-keepattributes Signature,*Annotation*,InnerClasses,EnclosingMethod,Exceptions,SourceFile,LineNumberTable

# ============================================
# TDLib — preserve all JNI callback classes
# The native layer calls back into Java by exact name; obfuscation breaks it.
# ============================================
-keep class org.drinkless.tdlib.** { *; }
-dontwarn org.drinkless.tdlib.**

# ============================================
# org.json — Android provides these at runtime; any bundled copy must not be
# renamed or R8 will produce org.json.b/c names that collide with the system
# classes and fail ART bytecode verification (VerifyError on app launch).
# ============================================
-keep class org.json.** { *; }

# ============================================
# App-specific keeps
# ============================================
# Keep app exception classes for crash reporting
-keep class com.arflix.tv.util.AppException { *; }
-keep class com.arflix.tv.util.AppException$* { *; }

# Keep sealed classes for proper when() handling
-keep class com.arflix.tv.util.Result { *; }
-keep class com.arflix.tv.util.Result$* { *; }
-keep class com.arflix.tv.util.UiState { *; }
-keep class com.arflix.tv.util.UiState$* { *; }

# ============================================
# android-youtube-player (IFrame API)
# ============================================
-keep class com.pierfrancescosoffritti.androidyoutubeplayer.** { *; }
-keepnames class com.pierfrancescosoffritti.youtubeplayer.* { *; }
-dontwarn com.pierfrancescosoffritti.androidyoutubeplayer.**

# sherpa-onnx (audio subtitle sync speech recognition): JNI reads config fields by name.
-keep class com.k2fsa.sherpa.onnx.** { *; }
-keep interface com.k2fsa.sherpa.onnx.** { *; }

# ONNX Runtime (the dub made on the device): JNI creates its objects and reads their fields by name.
-keep class ai.onnxruntime.** { *; }
-keep interface ai.onnxruntime.** { *; }

# ComposeAccessibilityGate reads these Compose internals by name (guarded; a rename only disables it).
-keepnames class androidx.compose.ui.platform.AndroidComposeView
-keepclassmembernames class androidx.compose.ui.platform.AndroidComposeView { *** composeAccessibilityDelegate; }
-keepclassmembernames class androidx.compose.ui.platform.AndroidComposeViewAccessibilityDelegateCompat { *** _enabledServices; }
