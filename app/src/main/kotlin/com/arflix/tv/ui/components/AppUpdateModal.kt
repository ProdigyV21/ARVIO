package com.arflix.tv.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arflix.tv.ui.focus.isRtlLayout
import com.arflix.tv.ui.focus.mirrorHorizontalForRtl
import com.arflix.tv.ui.theme.MotionDialog as Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.ExperimentalTvMaterial3Api
import com.arflix.tv.BuildConfig
import com.arflix.tv.R
import com.arflix.tv.util.LocalDeviceType
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.BackgroundElevated
import com.arflix.tv.ui.theme.Pink
import com.arflix.tv.ui.theme.TextPrimary
import com.arflix.tv.ui.theme.TextSecondary
import com.arflix.tv.updater.UpdateStatus
import kotlinx.coroutines.launch

private data class ActionButtonConfig(
    val label: String,
    val action: () -> Unit,
    val highlighted: Boolean = false,
    val enabled: Boolean = true
)

// Real release notes are 3-15 KB; this only guards layout time against a runaway release body.
private const val MAX_UPDATE_NOTES_CHARS = 20_000

/** How long after returning from Android's install confirmation before "Retry install" shows. */
private const val RETRY_AFTER_RETURN_MS = 10_000L

/**
 * D-pad scroll step for the release notes. Returns null when the notes cannot move in that
 * direction, so the key falls through to the existing focus handling.
 */
internal fun updateNotesScrollDelta(scrollDown: Boolean, value: Int, maxValue: Int, stepPx: Float): Float? =
    when {
        scrollDown && value < maxValue -> stepPx
        !scrollDown && value > 0 -> -stepPx
        else -> null
    }

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AppUpdateModal(
    status: UpdateStatus,
    onDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onInstall: () -> Unit,
    onDismiss: () -> Unit,
    onIgnore: () -> Unit
) {
    val isRtl = isRtlLayout()
    val labelClose = stringResource(R.string.close)
    val labelIgnore = stringResource(R.string.update_btn_ignore)
    val labelDownload = stringResource(R.string.update_btn_download)
    val labelInstall = stringResource(R.string.update_btn_install)
    val labelHide = stringResource(R.string.update_btn_hide)
    val labelRetryInstall = stringResource(R.string.update_btn_retry_install)
    val labelCancel = stringResource(R.string.cancel)
    val labelRetry = stringResource(R.string.retry)

    // Back from Android's confirmation: if the user pressed Install, Android closes ARVIO a few
    // seconds later, and a Retry button meanwhile reads as a failure. A cancel is reported within
    // a second (it becomes Failure), so Retry only shows if ARVIO is still here after a while.
    val waitingForAndroid = status is UpdateStatus.Installing && status.preparing == null
    var retryReady by remember(status) { mutableStateOf(false) }
    if (waitingForAndroid) {
        val retryScope = rememberCoroutineScope()
        LifecycleResumeEffect(status) {
            val wait = retryScope.launch {
                delay(RETRY_AFTER_RETURN_MS)
                retryReady = true
            }
            onPauseOrDispose {
                wait.cancel()
                retryReady = false
            }
        }
    }

    val buttons = remember(
        status, retryReady,
        labelClose, labelIgnore, labelDownload, labelInstall,
        labelHide, labelRetryInstall, labelCancel, labelRetry
    ) {
        when (status) {
            is UpdateStatus.UpdateAvailable -> listOf(
                ActionButtonConfig(labelClose, onDismiss),
                ActionButtonConfig(labelIgnore, onIgnore),
                ActionButtonConfig(labelDownload, onDownload, highlighted = true)
            )
            is UpdateStatus.ReadyToInstall -> listOf(
                ActionButtonConfig(labelClose, onDismiss),
                ActionButtonConfig(labelInstall, onInstall, highlighted = true)
            )
            // While the APK is still being handed to Android, or Android may be installing it,
            // there is nothing to retry yet.
            is UpdateStatus.Installing -> if (status.preparing != null || !retryReady) listOf(
                ActionButtonConfig(labelHide, onDismiss, highlighted = true)
            ) else listOf(
                ActionButtonConfig(labelHide, onDismiss),
                ActionButtonConfig(labelRetryInstall, onInstall, highlighted = true)
            )
            is UpdateStatus.Downloading -> listOf(
                ActionButtonConfig(labelHide, onDismiss),
                ActionButtonConfig(labelCancel, onCancelDownload)
            )
            is UpdateStatus.Failure -> listOf(
                ActionButtonConfig(labelClose, onDismiss),
                // After a cancelled install the APK is still here: install it, don't download it.
                ActionButtonConfig(labelRetry, if (status.apkPath != null) onInstall else onDownload, highlighted = true)
            )
            else -> listOf(
                ActionButtonConfig(labelClose, onDismiss)
            )
        }
    }

    var focusedIndex by remember(buttons) { mutableIntStateOf(buttons.lastIndex) }
    val focusRequester = remember { FocusRequester() }
    val notesScrollState = rememberScrollState()
    val scope = rememberCoroutineScope()
    val notesScrollStepPx = with(LocalDensity.current) { 80.dp.toPx() }
    val showNotes = status is UpdateStatus.UpdateAvailable && status.update.notes.isNotBlank()

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    BackHandler {
        onDismiss()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false
        )
    ) {
        ModalScrim(onDismiss = onDismiss) {
            Column(
                modifier = Modifier
                    .then(
                        if (LocalDeviceType.current.isTouchDevice()) Modifier.fillMaxWidth(0.92f).widthIn(max = 600.dp)
                        else Modifier.width(760.dp)
                    )
                    .background(BackgroundElevated, RoundedCornerShape(16.dp))
                    .padding(if (LocalDeviceType.current.isTouchDevice()) 20.dp else 28.dp)
                    .focusRequester(focusRequester)
                    .focusable()
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (event.key.mirrorHorizontalForRtl(isRtl)) {
                            Key.Back, Key.Escape -> { onDismiss(); true }
                            Key.DirectionLeft -> {
                                focusedIndex = (focusedIndex - 1).coerceAtLeast(0)
                                true
                            }
                            Key.DirectionRight -> {
                                focusedIndex = (focusedIndex + 1).coerceAtMost(buttons.lastIndex)
                                true
                            }
                            Key.Enter, Key.DirectionCenter -> {
                                buttons.getOrNull(focusedIndex)?.action?.invoke()
                                true
                            }
                            Key.DirectionUp, Key.DirectionDown -> {
                                val delta = if (showNotes) {
                                    updateNotesScrollDelta(
                                        scrollDown = event.key == Key.DirectionDown,
                                        value = notesScrollState.value,
                                        maxValue = notesScrollState.maxValue,
                                        stepPx = notesScrollStepPx
                                    )
                                } else null
                                if (delta != null) {
                                    // A held key repeats faster than the animation; jump instead of restarting it.
                                    val repeating = event.nativeKeyEvent.repeatCount > 0
                                    scope.launch {
                                        if (repeating) notesScrollState.scrollBy(delta)
                                        else notesScrollState.animateScrollBy(delta, tween(durationMillis = 100))
                                    }
                                }
                                delta != null
                            }
                            else -> false
                        }
                    }
            ) {
                androidx.compose.material3.Text(
                    text = stringResource(R.string.app_update),
                    style = ArflixTypography.sectionTitle,
                    color = TextPrimary
                )
                Spacer(modifier = Modifier.height(10.dp))

                val subtitle = when (status) {
                    is UpdateStatus.Checking -> stringResource(R.string.update_msg_checking)
                    is UpdateStatus.UpdateAvailable -> stringResource(R.string.update_msg_available, status.update.title, status.update.tag)
                    is UpdateStatus.Downloading -> stringResource(R.string.update_msg_downloading)
                    is UpdateStatus.ReadyToInstall -> stringResource(R.string.update_msg_ready_subtitle, status.update.title)
                    is UpdateStatus.Installing ->
                        if (status.preparing != null) stringResource(R.string.update_msg_preparing_install)
                        else stringResource(R.string.update_msg_installing)
                    is UpdateStatus.Failure -> stringResource(R.string.update_msg_failed)
                    is UpdateStatus.Success -> stringResource(R.string.update_msg_uptodate)
                    is UpdateStatus.Idle -> stringResource(R.string.update_msg_no_info)
                }
                androidx.compose.material3.Text(subtitle, style = ArflixTypography.body, color = TextSecondary)

                if (status is UpdateStatus.UpdateAvailable) {
                    Spacer(modifier = Modifier.height(8.dp))
                    androidx.compose.material3.Text(
                        text = stringResource(R.string.update_msg_current_to_latest, BuildConfig.VERSION_NAME, status.update.tag),
                        style = ArflixTypography.caption,
                        color = TextSecondary.copy(alpha = 0.78f)
                    )
                } else if (status is UpdateStatus.Success) {
                    Spacer(modifier = Modifier.height(8.dp))
                    androidx.compose.material3.Text(
                        text = stringResource(R.string.update_msg_current_uptodate, BuildConfig.VERSION_NAME),
                        style = ArflixTypography.caption,
                        color = TextSecondary.copy(alpha = 0.78f)
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                if (status is UpdateStatus.Failure) {
                    androidx.compose.material3.Text(status.message, style = ArflixTypography.body, color = Pink)
                    Spacer(modifier = Modifier.height(12.dp))
                }

                when (status) {
                    is UpdateStatus.Downloading -> {
                        LinearProgressIndicator(
                            progress = status.progress ?: 0f,
                            modifier = Modifier.fillMaxWidth(),
                            color = Pink, // Uses ARVIO's Pink accent instead of SuccessGreen
                            trackColor = Color.White.copy(alpha = 0.08f)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        androidx.compose.material3.Text(
                            text = status.progress?.let { "${(it * 100).toInt()}%" } ?: stringResource(R.string.update_msg_preparing),
                            style = ArflixTypography.caption,
                            color = TextSecondary
                        )
                    }
                    is UpdateStatus.ReadyToInstall -> {
                        androidx.compose.material3.Text(stringResource(R.string.update_msg_ready), style = ArflixTypography.body, color = TextPrimary)
                    }
                    is UpdateStatus.Installing -> {
                        val preparing = status.preparing
                        if (preparing != null) {
                            LinearProgressIndicator(
                                progress = preparing,
                                modifier = Modifier.fillMaxWidth(),
                                color = Pink,
                                trackColor = Color.White.copy(alpha = 0.08f)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            androidx.compose.material3.Text(
                                text = "${(preparing * 100).toInt()}%",
                                style = ArflixTypography.caption,
                                color = TextSecondary
                            )
                        } else {
                            val hint = if (retryReady) R.string.update_msg_installer_hint else R.string.update_msg_android_installing
                            androidx.compose.material3.Text(stringResource(hint), style = ArflixTypography.body, color = TextPrimary)
                        }
                    }
                    is UpdateStatus.UpdateAvailable -> {
                        if (showNotes) {
                            // Only the notes scroll; title and buttons stay on screen on short displays.
                            androidx.compose.material3.Text(
                                text = status.update.notes.take(MAX_UPDATE_NOTES_CHARS),
                                style = ArflixTypography.caption.copy(lineHeight = 18.sp),
                                color = TextSecondary,
                                modifier = Modifier
                                    .weight(1f, fill = false)
                                    .heightIn(max = 260.dp)
                                    .drawWithContent {
                                        drawContent()
                                        // Fade the cut edge so it is visible that the text goes on.
                                        val fade = 24.dp.toPx().coerceAtMost(size.height / 2f)
                                        if (notesScrollState.canScrollBackward) {
                                            drawRect(
                                                brush = Brush.verticalGradient(listOf(BackgroundElevated, Color.Transparent), endY = fade),
                                                size = Size(size.width, fade)
                                            )
                                        }
                                        if (notesScrollState.canScrollForward) {
                                            drawRect(
                                                brush = Brush.verticalGradient(
                                                    listOf(Color.Transparent, BackgroundElevated),
                                                    startY = size.height - fade,
                                                    endY = size.height
                                                ),
                                                topLeft = Offset(0f, size.height - fade),
                                                size = Size(size.width, fade)
                                            )
                                        }
                                    }
                                    .verticalScroll(notesScrollState)
                            )
                        }
                    }
                    else -> {}
                }

                Spacer(modifier = Modifier.height(24.dp))

                // Wraps on narrow phones so the last (primary) button is never squeezed off.
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    buttons.forEachIndexed { index, btn ->
                        UpdateActionButton(
                            label = btn.label,
                            isFocused = focusedIndex == index,
                            onClick = btn.action,
                            highlighted = btn.highlighted,
                            enabled = btn.enabled
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ModalScrim(
    onDismiss: () -> Unit,
    content: @Composable BoxScope.() -> Unit
) {
    val scrimInteraction = remember { MutableInteractionSource() }
    val contentInteraction = remember { MutableInteractionSource() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.72f))
            .clickable(
                interactionSource = scrimInteraction,
                indication = null,
                onClick = onDismiss
            )
            .padding(vertical = 24.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier.clickable(
                interactionSource = contentInteraction,
                indication = null,
                onClick = {}
            ),
            content = content
        )
    }
}

@Composable
private fun UpdateActionButton(
    label: String,
    isFocused: Boolean,
    onClick: () -> Unit,
    highlighted: Boolean = false,
    enabled: Boolean = true
) {
    val background = when {
        !enabled -> Color.White.copy(alpha = 0.06f)
        highlighted && isFocused -> Pink
        isFocused -> Color.White.copy(alpha = 0.16f)
        highlighted -> Pink.copy(alpha = 0.18f)
        else -> Color.White.copy(alpha = 0.08f)
    }
    val textColor = when {
        !enabled -> TextSecondary.copy(alpha = 0.6f)
        highlighted && isFocused -> Color.Black
        highlighted -> Color.White
        isFocused -> TextPrimary
        else -> TextSecondary
    }

    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(background)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        androidx.compose.material3.Text(
            text = label,
            color = textColor,
            style = ArflixTypography.button,
            fontSize = 13.sp
        )
    }
}
