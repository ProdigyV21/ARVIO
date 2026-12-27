package com.arflix.tv.ui.screens.player.subtitles.bilingual

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arflix.tv.ui.theme.MotionDialog as Dialog
import androidx.compose.ui.window.DialogProperties
import com.arflix.tv.R
import com.arflix.tv.ui.components.MobileSettingsRow
import com.arflix.tv.ui.components.SettingsRow
import com.arflix.tv.ui.theme.BackgroundDark

fun bilingualSummaryValue(settings: BilingualSubtitleSettings): String =
    if (!settings.smartEnabled) bt("Off") else when (settings.generationMode) {
        BilingualGenerationMode.AUTO -> bt("Auto")
        BilingualGenerationMode.MERGE -> bt("Merge")
        BilingualGenerationMode.AI_TRANSLATE -> bt("AI Translate")
    }

/** Row of the phone settings that opens the full bilingual settings in a full-screen dialog. */
@Composable
fun BilingualSettingsRow(showDivider: Boolean) {
    val context = LocalContext.current
    val store = remember { BilingualSubtitleSettingsStore.from(context) }
    val settings by store.settings.collectAsState()
    var open by rememberSaveable { mutableStateOf(false) }

    MobileSettingsRow(
        title = stringResource(R.string.subtitles_two_languages),
        subtitle = stringResource(R.string.subtitles_two_languages_desc),
        value = bilingualSummaryValue(settings),
        isToggle = false,
        showDivider = showDivider,
        onClick = { open = true }
    )

    if (open) {
        BilingualSettingsDialog(onDismiss = { open = false }, inPlayer = false)
    }
}

/** TV Settings row inside the Subtitles section that opens [BilingualSettingsDialog]. */
@Composable
fun BilingualTvSettingsRow(
    isFocused: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val store = remember { BilingualSubtitleSettingsStore.from(context) }
    val settings by store.settings.collectAsState()
    SettingsRow(
        icon = Icons.Default.Subtitles,
        title = stringResource(R.string.subtitles_two_languages),
        subtitle = stringResource(R.string.subtitles_two_languages_desc),
        value = bilingualSummaryValue(settings),
        isFocused = isFocused,
        onClick = onClick,
        modifier = modifier,
    )
}

/** Full-screen dialog wrapping [BilingualSubtitleSettingsPanel] for both Settings and TV/Player. */
@Composable
fun BilingualSettingsDialog(
    onDismiss: () -> Unit,
    aiAvailable: Boolean? = null,
    aiTranslating: Boolean = false,
    onEnableAiTranslation: (() -> Unit)? = null,
    inPlayer: Boolean = aiAvailable != null,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        BackHandler(onBack = onDismiss)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(BackgroundDark)
                .safeDrawingPadding()
        ) {
            Column(modifier = Modifier.align(Alignment.TopCenter).widthIn(max = 720.dp).fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        stringResource(R.string.subtitles_two_languages),
                        color = Color.White,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    var closeFocused by remember { mutableStateOf(false) }
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = bt("Close"),
                        tint = Color.White,
                        modifier = Modifier
                            .onFocusChanged { closeFocused = it.isFocused }
                            .then(
                                if (closeFocused) Modifier.border(2.dp, Color.White, CircleShape)
                                else Modifier
                            )
                            .clickable { onDismiss() }
                            .padding(6.dp)
                    )
                }
                BilingualSubtitleSettingsPanel(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    aiAvailable = aiAvailable,
                    aiTranslating = aiTranslating,
                    onEnableAiTranslation = onEnableAiTranslation,
                    inPlayer = inPlayer,
                )
            }
        }
    }
}
