# ============================================
# Sideload flavor only: keep app, Hilt, Compose and Coil classes whole.
# ============================================
# This was the original configuration for every build. The Play flavor dropped it
# (December 2026) so R8 can optimize the app's own code and Compose, which Google
# Play checks as "DEX optimization". Sideload keeps it until the Play build has
# proven itself in production.

-keep class com.arflix.tv.** { *; }
-keep interface com.arflix.tv.** { *; }

-keep class dagger.** { *; }
-keep class javax.inject.** { *; }
-keep class dagger.hilt.** { *; }
-keep class dagger.hilt.internal.** { *; }
-keep class dagger.hilt.android.** { *; }
-keep class dagger.hilt.android.internal.** { *; }
-keep class hilt_aggregated_deps.** { *; }
-keep interface hilt_aggregated_deps.** { *; }

-keep class androidx.compose.** { *; }
-keepclasseswithmembers class * {
    @androidx.compose.runtime.Composable <methods>;
}

-keep class coil.** { *; }

# Built-in torrent engine: libtorrent4j's SWIG classes are called from JNI.
-keep class org.libtorrent4j.** { *; }
-dontwarn org.libtorrent4j.**
