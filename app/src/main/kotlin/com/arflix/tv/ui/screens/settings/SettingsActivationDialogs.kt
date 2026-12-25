package com.arflix.tv.ui.screens.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.arflix.tv.R
import com.arflix.tv.server.PhoneInputServer
import com.arflix.tv.ui.components.LoadingIndicator
import com.arflix.tv.ui.components.PhoneInputOnDemand
import com.arflix.tv.ui.components.QrCodeImage
import com.arflix.tv.ui.skin.resolveAccentColor
import com.arflix.tv.ui.theme.AccentGreen
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.BackgroundElevated
import com.arflix.tv.ui.theme.Pink
import com.arflix.tv.ui.theme.TextPrimary
import com.arflix.tv.ui.theme.TextSecondary
import com.arflix.tv.ui.theme.contrastingContentColor
import com.arflix.tv.util.LocalDeviceType

/**
 * Builds the Trakt activation URL that already carries the user code, e.g.
 * `https://trakt.tv/activate/AB12CD34`. Trakt redirects such a link to its sign-in page and keeps
 * the code in `callbackURL`, so the user never has to type it. Falls back to the plain
 * verification URL when no code is available yet.
 */
internal fun traktActivationUrl(verificationUrl: String, userCode: String): String {
    val base = verificationUrl.trim().trimEnd('/')
    val code = userCode.trim()
    if (base.isEmpty()) return ""
    return if (code.isEmpty()) base else "$base/$code"
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun TraktActivationModal(
    verificationUrl: String,
    userCode: String,
    onDismiss: () -> Unit,
    title: String? = null,
    instruction: String? = null,
    onOpenUrl: (() -> Unit)? = null,
    openUrlLabel: String? = null,
    showCopyCode: Boolean = true,
    secondaryActionLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null,
    qrData: String? = null,
    expiresAtMillis: Long? = null,
    outcome: TraktAuthOutcome? = null,
    onRetry: (() -> Unit)? = null
) {
    val resolvedTitle = title ?: stringResource(R.string.settings_connect_trakt)
    val resolvedInstruction = instruction ?: stringResource(R.string.settings_trakt_instruction, verificationUrl)
    val resolvedOpenUrlLabel = openUrlLabel ?: stringResource(R.string.settings_open_auth_page)
    val accentColor = resolveAccentColor(fallback = Pink)
    val accentContentColor = contrastingContentColor(accentColor)
    val focusRequester = remember { FocusRequester() }
    val retryFocusRequester = remember { FocusRequester() }
    val cancelFocusRequester = remember { FocusRequester() }
    val hasSecondaryAction = !secondaryActionLabel.isNullOrBlank() && onSecondaryAction != null
    val isMobile = LocalDeviceType.current.isTouchDevice()
    val qrContainerSize = if (isMobile) 0.dp else 224.dp
    val qrBitmapSizePx = if (isMobile) 0 else 512
    // Services that can embed the user code in the QR payload pass it via [qrData]; everyone
    // else keeps scanning the bare verification URL.
    val qrPayload = qrData?.takeIf { it.isNotBlank() } ?: verificationUrl
    val clipboardManager = LocalClipboardManager.current
    // Only callers that know when their code dies pass [expiresAtMillis]. Without it neither the
    // countdown nor the progress bar is drawn, so the Plex dialog looks as before.
    val totalMillis = remember(expiresAtMillis) {
        expiresAtMillis?.let { (it - System.currentTimeMillis()).coerceAtLeast(1L) }
    }
    var remainingMillis by remember(expiresAtMillis) {
        mutableLongStateOf(totalMillis ?: 0L)
    }

    if (expiresAtMillis != null) {
        LaunchedEffect(expiresAtMillis) {
            while (true) {
                remainingMillis = (expiresAtMillis - System.currentTimeMillis()).coerceAtLeast(0L)
                if (remainingMillis <= 0L) break
                kotlinx.coroutines.delay(1_000L)
            }
        }
    }

    com.arflix.tv.ui.theme.MotionDialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false
        )
    ) {
        // Dialog content has its own composition. Request focus only after its targets attach.
        LaunchedEffect(userCode, outcome, hasSecondaryAction) {
            if (outcome == TraktAuthOutcome.EXPIRED) {
                retryFocusRequester.requestFocus()
            } else if (hasSecondaryAction && !isMobile) {
                cancelFocusRequester.requestFocus()
            } else {
                focusRequester.requestFocus()
            }
        }
        ModalScrim(onDismiss = onDismiss) {
            Column(
                modifier = Modifier
                    .then(
                        if (isMobile) Modifier.fillMaxWidth(0.92f).widthIn(max = 520.dp)
                        else Modifier.width(560.dp)
                    )
                    .background(BackgroundElevated, RoundedCornerShape(16.dp))
                    .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(16.dp))
                    .padding(if (isMobile) 20.dp else 28.dp)
                    .focusRequester(focusRequester)
                    .focusable()
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (event.key) {
                            Key.Back, Key.Escape -> {
                                onDismiss()
                                true
                            }
                            Key.Enter, Key.DirectionCenter -> {
                                // The expired panel has its own buttons; swallowing OK here
                                // would dismiss the dialog instead of retrying.
                                if (outcome == TraktAuthOutcome.EXPIRED || hasSecondaryAction) {
                                    false
                                } else {
                                    onDismiss()
                                    true
                                }
                            }
                            else -> false
                        }
                    }
            ) {
                Text(
                    text = resolvedTitle,
                    style = ArflixTypography.sectionTitle,
                    color = TextPrimary
                )
                if (outcome == null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = resolvedInstruction,
                        style = ArflixTypography.body,
                        color = TextSecondary
                    )
                }
                Spacer(modifier = Modifier.height(24.dp))

                if (outcome != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        val isConnected = outcome == TraktAuthOutcome.CONNECTED
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .background(
                                    if (isConnected) {
                                        AccentGreen // Green checkmark
                                    } else {
                                        Color.White.copy(alpha = 0.08f)
                                    },
                                    RoundedCornerShape(percent = 50)
                                )
                                .then(
                                    if (isConnected) {
                                        Modifier
                                    } else {
                                        Modifier.border(
                                            1.dp,
                                            TextPrimary.copy(alpha = 0.24f),
                                            RoundedCornerShape(percent = 50)
                                        )
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isConnected) {
                                    Icons.Default.Check
                                } else {
                                    Icons.Default.Schedule
                                },
                                contentDescription = null,
                                tint = if (isConnected) {
                                    BackgroundElevated
                                } else {
                                    TextPrimary.copy(alpha = 0.70f)
                                },
                                modifier = Modifier.size(if (isConnected) 26.dp else 24.dp)
                            )
                        }
                        Text(
                            text = stringResource(
                                if (isConnected) {
                                    R.string.settings_trakt_connected
                                } else {
                                    R.string.settings_trakt_code_expired
                                }
                            ),
                            style = ArflixTypography.sectionTitle,
                            color = TextPrimary
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(24.dp)
                    ) {
                        if (!isMobile && qrPayload.isNotBlank()) {
                            Box(
                                modifier = Modifier
                                    .size(qrContainerSize)
                                    .background(Color.White, RoundedCornerShape(16.dp))
                                    .padding(12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                QrCodeImage(
                                    data = qrPayload,
                                    sizePx = qrBitmapSizePx,
                                    modifier = Modifier.fillMaxSize(),
                                    foreground = android.graphics.Color.BLACK,
                                    background = android.graphics.Color.WHITE
                                )
                            }
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = userCode,
                                style = ArflixTypography.heroTitle.copy(fontSize = 42.sp),
                                color = accentColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.settings_waiting_for_authorization),
                                    style = ArflixTypography.caption,
                                    color = TextSecondary.copy(alpha = 0.78f),
                                    modifier = Modifier.weight(1f)
                                )
                                if (totalMillis != null) {
                                    val remainingSeconds = remainingMillis / 1000L
                                    Text(
                                        text = "%d:%02d".format(
                                            remainingSeconds / 60,
                                            remainingSeconds % 60
                                        ),
                                        style = ArflixTypography.caption.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontFeatureSettings = "tnum"
                                        ),
                                        color = TextSecondary.copy(alpha = 0.78f)
                                    )
                                }
                            }
                            if (totalMillis != null) {
                                Spacer(modifier = Modifier.height(12.dp))
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .background(
                                            Color.White.copy(alpha = 0.20f),
                                            RoundedCornerShape(percent = 50)
                                        )
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(
                                                (remainingMillis.toFloat() / totalMillis.toFloat())
                                                    .coerceIn(0f, 1f)
                                            )
                                            .fillMaxHeight()
                                            .background(accentColor, RoundedCornerShape(percent = 50))
                                    )
                                }
                            }
                        }
                    }
                }

                if (outcome == TraktAuthOutcome.CONNECTED) {
                    // Nothing to do here: the dialog closes itself in two seconds.
                    return@Column
                }

                Spacer(modifier = Modifier.height(28.dp))

                if (outcome == TraktAuthOutcome.EXPIRED) {
                    if (isMobile) {
                        ActivationDialogButton(
                            label = stringResource(R.string.retry),
                            isPrimary = true,
                            accentColor = accentColor,
                            accentContentColor = accentContentColor,
                            fillWidth = true,
                            focusRequester = retryFocusRequester,
                            onClick = { onRetry?.invoke() }
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        ActivationDialogButton(
                            label = stringResource(R.string.cancel),
                            isPrimary = false,
                            accentColor = accentColor,
                            accentContentColor = accentContentColor,
                            fillWidth = true,
                            focusRequester = null,
                            onClick = onDismiss
                        )
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            ActivationDialogButton(
                                label = stringResource(R.string.retry),
                                isPrimary = true,
                                accentColor = accentColor,
                                accentContentColor = accentContentColor,
                                fillWidth = false,
                                focusRequester = retryFocusRequester,
                                onClick = { onRetry?.invoke() }
                            )
                            ActivationDialogButton(
                                label = stringResource(R.string.cancel),
                                isPrimary = false,
                                accentColor = accentColor,
                                accentContentColor = accentContentColor,
                                fillWidth = false,
                                focusRequester = null,
                                onClick = onDismiss
                            )
                        }
                    }
                    return@Column
                }

                if (isMobile && onOpenUrl != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(accentColor, RoundedCornerShape(12.dp))
                            .clickable { onOpenUrl() }
                            .padding(vertical = 13.dp, horizontal = 18.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = resolvedOpenUrlLabel,
                            style = ArflixTypography.button,
                            color = accentContentColor
                        )
                    }

                    if (showCopyCode) {
                        Spacer(modifier = Modifier.height(10.dp))

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
                                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(12.dp))
                                .clickable { clipboardManager.setText(androidx.compose.ui.text.AnnotatedString(userCode)) }
                                .padding(vertical = 12.dp, horizontal = 18.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(R.string.settings_copy_code),
                                style = ArflixTypography.button,
                                color = Color.White
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                }

                if (isMobile && !secondaryActionLabel.isNullOrBlank() && onSecondaryAction != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
                            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(12.dp))
                            .clickable { onSecondaryAction() }
                            .padding(vertical = 12.dp, horizontal = 18.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = secondaryActionLabel,
                            style = ArflixTypography.button,
                            color = Color.White
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                }

                if (!isMobile && !secondaryActionLabel.isNullOrBlank() && onSecondaryAction != null) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ActivationDialogButton(
                            label = stringResource(R.string.cancel),
                            isPrimary = true,
                            accentColor = accentColor,
                            accentContentColor = accentContentColor,
                            fillWidth = false,
                            focusRequester = cancelFocusRequester,
                            onClick = onDismiss
                        )
                        ActivationDialogButton(
                            label = secondaryActionLabel,
                            isPrimary = false,
                            accentColor = accentColor,
                            accentContentColor = accentContentColor,
                            fillWidth = false,
                            focusRequester = null,
                            onClick = onSecondaryAction
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .background(
                                if (isMobile && onOpenUrl != null) Color.White.copy(alpha = 0.08f) else accentColor,
                                RoundedCornerShape(12.dp)
                            )
                            .then(if (isMobile && onOpenUrl != null) Modifier.fillMaxWidth() else Modifier)
                            .clickable { onDismiss() }
                            .padding(vertical = 12.dp, horizontal = 18.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.cancel),
                            style = ArflixTypography.button,
                            color = if (isMobile && onOpenUrl != null) TextPrimary else accentContentColor
                        )
                    }
                }
            }
        }
    }
}

/**
 * A button for the activation dialog's expired panel. It draws its own focus ring because the
 * dialog stops handling the OK key once two buttons compete for it, so the remote user has to see
 * which one is selected.
 */
@Composable
private fun ActivationDialogButton(
    label: String,
    isPrimary: Boolean,
    accentColor: Color,
    accentContentColor: Color,
    fillWidth: Boolean,
    focusRequester: FocusRequester?,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .then(if (fillWidth) Modifier.fillMaxWidth() else Modifier)
            .then(
                if (isFocused) {
                    Modifier.border(3.dp, Color.White, RoundedCornerShape(16.dp))
                } else {
                    Modifier
                }
            )
            .padding(3.dp)
    ) {
        Box(
            modifier = Modifier
                .then(if (fillWidth) Modifier.fillMaxWidth() else Modifier)
                .background(
                    if (isPrimary) accentColor else Color.White.copy(alpha = 0.08f),
                    RoundedCornerShape(12.dp)
                )
                .then(
                    if (isPrimary) {
                        Modifier
                    } else {
                        Modifier.border(
                            1.dp,
                            Color.White.copy(alpha = 0.14f),
                            RoundedCornerShape(12.dp)
                        )
                    }
                )
                .then(
                    if (focusRequester != null) {
                        Modifier.focusRequester(focusRequester)
                    } else {
                        Modifier
                    }
                )
                .onFocusChanged { isFocused = it.isFocused }
                .clickable { onClick() }
                .padding(vertical = 12.dp, horizontal = 18.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = ArflixTypography.button,
                color = if (isPrimary) accentContentColor else TextPrimary
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun MdbListConnectDialog(
    connecting: Boolean,
    onConnect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var apiKey by remember { mutableStateOf("") }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        modifier = com.arflix.tv.ui.theme.motionEnterModifier(),
        title = { Text(stringResource(R.string.mdblist_connect_title)) },
        text = {
            Column {
                androidx.compose.material3.TextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    singleLine = true,
                    enabled = !connecting,
                    label = { Text(stringResource(R.string.mdblist_key_hint)) },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.mdblist_key_help),
                    style = ArflixTypography.caption,
                    color = TextSecondary
                )
                // On a TV, on demand: or paste the key on the phone.
                Spacer(modifier = Modifier.height(12.dp))
                PhoneInputOnDemand(
                    title = stringResource(R.string.mdblist_connect_title),
                    fields = listOf(PhoneInputServer.Field(stringResource(R.string.mdblist_key_hint), apiKey, secret = true)),
                    onValues = { values -> values.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }?.let { apiKey = it } },
                )
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(
                onClick = { if (apiKey.isNotBlank()) onConnect(apiKey) },
                enabled = !connecting && apiKey.isNotBlank()
            ) { Text(stringResource(R.string.connect)) }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun DiscordActivationModal(
    authUrl: String,
    isLoading: Boolean,
    onDismiss: () -> Unit
) {
    val accentColor = Color(0xFF5865F2) // Discord Blurple
    val focusRequester = remember { FocusRequester() }
    val qrContainerSize = 190.dp
    val qrBitmapSizePx = 512

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    BackHandler {
        onDismiss()
    }

    com.arflix.tv.ui.theme.MotionDialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false
        )
    ) {
        ModalScrim(onDismiss = onDismiss) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .focusRequester(focusRequester)
                    .focusable()
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (event.key) {
                            Key.Back, Key.Escape -> {
                                onDismiss()
                                true
                            }
                            else -> false
                        }
                    }
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .width(580.dp)
                        .background(BackgroundElevated, RoundedCornerShape(16.dp))
                        .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(16.dp))
                        .pointerInput(Unit) {
                            detectTapGestures { /* consume tap events to prevent scrim dismissal */ }
                        }
                        .padding(28.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .background(accentColor.copy(alpha = 0.18f), RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_discord),
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column {
                            Text(
                                text = stringResource(R.string.discord_connect_title),
                                style = ArflixTypography.sectionTitle,
                                color = TextPrimary
                            )
                            Text(
                                text = stringResource(R.string.discord_rpc_subtitle),
                                style = ArflixTypography.caption.copy(fontSize = 12.sp),
                                color = TextSecondary
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = stringResource(R.string.discord_qr_explanation),
                        style = ArflixTypography.body.copy(fontSize = 14.sp, lineHeight = 20.sp),
                        color = TextSecondary
                    )
                    Spacer(modifier = Modifier.height(22.dp))

                    // TV QR Code & Instructions
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        if (authUrl.isNotBlank()) {
                            Box(
                                modifier = Modifier
                                    .size(qrContainerSize)
                                    .background(Color.White, RoundedCornerShape(16.dp))
                                    .padding(12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                QrCodeImage(
                                    data = authUrl,
                                    sizePx = qrBitmapSizePx,
                                    modifier = Modifier.fillMaxSize(),
                                    foreground = android.graphics.Color.BLACK,
                                    background = android.graphics.Color.WHITE
                                )
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.Center
                        ) {
                            if (isLoading) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    LoadingIndicator(size = 20.dp, color = accentColor)
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = stringResource(R.string.discord_connecting),
                                        style = ArflixTypography.body,
                                        color = TextPrimary
                                    )
                                }
                            } else {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    LoadingIndicator(size = 18.dp, color = accentColor)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = stringResource(R.string.discord_waiting_approval),
                                        style = ArflixTypography.caption,
                                        color = TextSecondary.copy(alpha = 0.85f)
                                    )
                                }
                                Spacer(modifier = Modifier.height(14.dp))
                                Text(
                                    text = stringResource(R.string.discord_qr_instructions),
                                    style = ArflixTypography.caption.copy(fontSize = 12.sp, lineHeight = 18.sp),
                                    color = TextSecondary.copy(alpha = 0.7f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
