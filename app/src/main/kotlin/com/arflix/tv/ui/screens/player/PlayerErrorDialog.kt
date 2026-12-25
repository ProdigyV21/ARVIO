package com.arflix.tv.ui.screens.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.arflix.tv.R
import com.arflix.tv.ui.skin.LocalAccentColorOverride
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.BackgroundElevated
import com.arflix.tv.ui.theme.Motion
import com.arflix.tv.ui.theme.TextPrimary
import com.arflix.tv.ui.theme.TextSecondary
import com.arflix.tv.ui.theme.animateFocusScale

internal enum class PlayerErrorAction { RETRY, PLAY_ANYWAY, OPEN_ADDONS, BACK }

private val NO_STREAMS_MESSAGES = setOf(
    R.string.player_error_no_streams_from_addons,
    R.string.player_error_no_streams_media_servers,
    R.string.player_error_no_streams_other_source
)

/**
 * The buttons of the player's error window, in order; the first one has focus. An empty search
 * also leads to the addons, and without any source that is the only thing that helps, so there it
 * replaces Retry.
 */
internal fun playerErrorActions(
    error: PlayerMessage?,
    isSetupError: Boolean,
    canOpenAddons: Boolean
): List<PlayerErrorAction> = buildList {
    if (!isSetupError) add(PlayerErrorAction.RETRY)
    if (error == IPTV_ACCOUNT_BUSY_MESSAGE) add(PlayerErrorAction.PLAY_ANYWAY)
    val nothingFound = (error as? PlayerMessage.Res)?.resourceId in NO_STREAMS_MESSAGES
    if (canOpenAddons && (isSetupError || nothingFound)) add(PlayerErrorAction.OPEN_ADDONS)
    add(PlayerErrorAction.BACK)
}

/** The TV player's error window: a blue "add a source" guide, or a red playback error. */
@Composable
internal fun PlayerErrorDialog(
    error: PlayerMessage?,
    isSetupError: Boolean,
    actions: List<PlayerErrorAction>,
    focusedIndex: Int,
    onAction: (PlayerErrorAction) -> Unit
) {
    AnimatedVisibility(
        visible = error != null,
        enter = fadeIn(tween(150)),
        exit = fadeOut(tween(200))
    ) {
        val accentColor = if (isSetupError) Color(0xFF3B82F6) else Color(0xFFEF4444) // blue vs red
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.9f)),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    // Three buttons don't fit the narrow window in longer languages.
                    .width(if (actions.size > 2) 620.dp else 480.dp)
                    .background(BackgroundElevated, RoundedCornerShape(16.dp))
                    .border(1.dp, accentColor.copy(alpha = 0.3f), RoundedCornerShape(16.dp))
                    .padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .background(accentColor.copy(alpha = 0.15f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isSetupError) Icons.Default.Settings else Icons.Default.ErrorOutline,
                        contentDescription = stringResource(if (isSetupError) R.string.player_cd_setup else R.string.player_cd_error),
                        tint = accentColor,
                        modifier = Modifier.size(40.dp)
                    )
                }

                Spacer(modifier = Modifier.height(24.dp))

                Text(
                    text = stringResource(playerErrorTitleRes(isSetupError, error)),
                    style = ArflixTypography.sectionTitle,
                    color = TextPrimary,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = error?.localizedText() ?: stringResource(R.string.player_error_generic),
                    style = ArflixTypography.body,
                    color = TextSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(32.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    actions.forEachIndexed { index, action ->
                        ErrorButton(
                            text = stringResource(
                                when (action) {
                                    PlayerErrorAction.RETRY -> R.string.retry
                                    PlayerErrorAction.PLAY_ANYWAY -> R.string.iptv_account_play_anyway
                                    PlayerErrorAction.OPEN_ADDONS -> R.string.mplayer_open_addons
                                    PlayerErrorAction.BACK -> R.string.back
                                }
                            ).uppercase(),
                            icon = if (action == PlayerErrorAction.RETRY) Icons.Default.Refresh else null,
                            isFocused = focusedIndex == index,
                            isPrimary = index == 0,
                            onClick = { onAction(action) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ErrorButton(
    text: String,
    icon: ImageVector? = null,
    isFocused: Boolean,
    isPrimary: Boolean,
    onClick: () -> Unit
) {
    val btnAccent = LocalAccentColorOverride.current ?: Color.White
    val scale by animateFocusScale(isFocused, Motion.FocusScale.BUTTON, label = "scale")

    Box(
        modifier = Modifier
            .focusable()
            .clickable { onClick() }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .background(
                when {
                    isFocused -> Color.White
                    isPrimary -> Color.White.copy(alpha = 0.1f)
                    else -> Color.Transparent
                },
                RoundedCornerShape(8.dp)
            )
            .border(
                width = 1.dp,
                color = when {
                    isFocused -> Color.White
                    isPrimary -> btnAccent.copy(alpha = 0.5f)
                    else -> Color.White.copy(alpha = 0.3f)
                },
                shape = RoundedCornerShape(8.dp)
            )
            .padding(horizontal = 24.dp, vertical = 12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            icon?.let {
                Icon(
                    imageVector = it,
                    contentDescription = null,
                    tint = if (isFocused) Color.Black else if (isPrimary) btnAccent else TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
            Text(
                text = text,
                style = ArflixTypography.button,
                color = if (isFocused) Color.Black else if (isPrimary) btnAccent else TextSecondary
            )
        }
    }
}
