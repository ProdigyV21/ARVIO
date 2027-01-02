package androidx.compose.ui.platform

import android.content.Context
import android.content.res.Configuration
import android.view.View
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf

val LocalContext = staticCompositionLocalOf<Context> { error("no Context") }
val LocalConfiguration = compositionLocalOf<Configuration> { error("no Configuration") }
val LocalView = staticCompositionLocalOf<View> { error("no View") }
val LocalResources = staticCompositionLocalOf { android.content.res.Resources.system }
