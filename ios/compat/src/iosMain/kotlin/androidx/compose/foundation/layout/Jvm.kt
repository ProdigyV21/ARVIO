@file:Suppress("unused")
package androidx.compose.foundation.layout

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity

val WindowInsets.Companion.isImeVisible: Boolean @Composable get() = WindowInsets.ime.getBottom(LocalDensity.current) > 0
