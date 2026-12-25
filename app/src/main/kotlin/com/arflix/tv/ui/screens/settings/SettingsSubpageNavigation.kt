package com.arflix.tv.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.arflix.tv.R
import com.arflix.tv.ui.focus.mirrorHorizontalForRtl
import com.arflix.tv.ui.theme.TextPrimary

/**
 * Left on the remote leaves a settings page that is a screen of its own (Telegram, Usenet), as it
 * does on the pages inside the Settings menu. A text field that uses Left itself comes first.
 */
@Composable
internal fun Modifier.leftLeavesSettingsPage(enabled: Boolean, onBack: () -> Unit): Modifier {
    if (!enabled) return this
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    return onKeyEvent { event ->
        val left = event.key.mirrorHorizontalForRtl(isRtl) == Key.DirectionLeft
        // A key held down since the previous page must not close this one.
        if (left && event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) {
            onBack()
            true
        } else false
    }
}

/** The arrow above such a page, with a visible highlight while the remote's cursor is on it. */
@Composable
internal fun SettingsPageBackArrow(onBack: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Icon(
        imageVector = Icons.Default.ArrowBack,
        contentDescription = stringResource(R.string.back),
        tint = if (focused) Color.Black else TextPrimary,
        modifier = Modifier
            .padding(end = 12.dp)
            .onFocusChanged { focused = it.isFocused }
            .clip(CircleShape)
            .background(if (focused) Color.White else Color.Transparent)
            .clickable { onBack() }
            .padding(4.dp)
    )
}
