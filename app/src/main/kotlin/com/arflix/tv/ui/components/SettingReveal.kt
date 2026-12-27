package com.arflix.tv.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** The name of the setting a link in the phone layout leads to, as its row shows it. */
val LocalSettingToReveal = compositionLocalOf<String?> { null }

/** Scrolls to this row and lights it up for a moment when a link leads to the setting called [title]. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Modifier.revealedAs(title: String): Modifier {
    if (LocalSettingToReveal.current != title) return this
    val requester = remember { BringIntoViewRequester() }
    val glow = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        // The page slides in first; before that it has no fixed place to scroll to.
        delay(PAGE_ARRIVES_MS)
        requester.bringIntoView()
        glow.animateTo(1f, tween(200))
        delay(GLOW_MS)
        glow.animateTo(0f, tween(600))
    }
    return bringIntoViewRequester(requester)
        .drawBehind { drawRoundRect(Color.White.copy(alpha = 0.14f * glow.value), cornerRadius = CornerRadius(10.dp.toPx())) }
}

private const val PAGE_ARRIVES_MS = 350L
private const val GLOW_MS = 1_600L
