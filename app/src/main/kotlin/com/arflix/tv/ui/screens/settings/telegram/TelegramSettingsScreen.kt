package com.arflix.tv.ui.screens.settings.telegram

import androidx.activity.compose.BackHandler
import android.graphics.Bitmap
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.arflix.tv.R
import com.arflix.tv.data.telegram.TelegramAuthState
import com.arflix.tv.data.telegram.TelegramConfig
import com.arflix.tv.ui.components.LoadingIndicator
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.BackgroundElevated
import com.arflix.tv.ui.theme.ErrorRed
import com.arflix.tv.ui.theme.Pink
import com.arflix.tv.ui.theme.SuccessGreen
import com.arflix.tv.ui.theme.TextPrimary
import com.arflix.tv.ui.theme.TextSecondary
import com.arflix.tv.ui.theme.appBackgroundDark
import androidx.compose.foundation.layout.PaddingValues
import com.arflix.tv.ui.screens.settings.SettingsPageBackArrow
import com.arflix.tv.ui.screens.settings.leftLeavesSettingsPage
import com.arflix.tv.util.LocalDeviceType
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TelegramSettingsScreen(
    onBack: () -> Unit,
    showHeader: Boolean = true,
    viewModel: TelegramSettingsViewModel = hiltViewModel()
) {
    val authState by viewModel.authState.collectAsState()
    val cacheSizeBytes by viewModel.cacheSizeBytes.collectAsState()
    val searchOnClickOnly by viewModel.searchOnClickOnly.collectAsState()
    val homeGroups by viewModel.homeGroups.collectAsState()
    var showDisconnectConfirm by remember { mutableStateOf(false) }
    var showHomeGroupsPicker by remember { mutableStateOf(false) }
    val isMobile = LocalDeviceType.current.isTouchDevice()
    if (showDisconnectConfirm) {
        BackHandler { showDisconnectConfirm = false }
    } else if (showHeader) {
        BackHandler { onBack() }
    }

    val rootModifier = if (showHeader) {
        Modifier
            .fillMaxSize()
            .background(appBackgroundDark())
    } else {
        Modifier.fillMaxSize()
    }

    val contentPadding = if (isMobile && !showHeader) {
        PaddingValues(horizontal = 20.dp, vertical = 8.dp)
    } else {
        PaddingValues(horizontal = 32.dp, vertical = 24.dp)
    }

    Box(modifier = rootModifier) {
        // The sign-in steps hold text fields, where Left moves the cursor.
        val typing = authState is TelegramAuthState.WaitPhone || authState is TelegramAuthState.WaitCode ||
            authState is TelegramAuthState.WaitPassword
        Box(modifier = Modifier.fillMaxSize().padding(contentPadding)
            .leftLeavesSettingsPage(enabled = showHeader && !isMobile && !typing, onBack = onBack)) {
            Column(modifier = Modifier.fillMaxSize()) {
                if (showHeader) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 24.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SettingsPageBackArrow(onBack)
                        Text(
                            text = "Telegram",
                            style = ArflixTypography.sectionTitle,
                            color = TextPrimary
                        )
                    }
                }

                when (val state = authState) {
                is TelegramAuthState.Idle -> IdleContent(onConnect = { viewModel.startAuth() })
                is TelegramAuthState.Initializing -> LoadingContent(stringResource(R.string.telegram_connecting))
                is TelegramAuthState.WaitPhone -> {
                    if (isMobile) {
                        PhoneContent(onSubmit = { viewModel.submitPhone(it) })
                    } else {
                        LaunchedEffect(Unit) { viewModel.startQrAuth() }
                        LoadingContent(stringResource(R.string.telegram_preparing_qr))
                    }
                }
                is TelegramAuthState.WaitQr -> QrContent(link = state.link)
                is TelegramAuthState.WaitCode -> CodeContent(
                    codeLength = state.codeLength,
                    onSubmit = { viewModel.submitCode(it) }
                )
                is TelegramAuthState.WaitPassword -> PasswordContent(
                    onSubmit = { viewModel.submitPassword(it) }
                )
                is TelegramAuthState.Ready -> ConnectedContent(
                    firstName = state.firstName,
                    cacheSizeBytes = cacheSizeBytes,
                    searchOnClickOnly = searchOnClickOnly,
                    homeGroupCount = homeGroups.size,
                    onOpenHomeGroups = {
                        viewModel.loadPickableChats()
                        showHomeGroupsPicker = true
                    },
                    onDisconnect = { showDisconnectConfirm = true },
                    onClearCache = { viewModel.clearCache() },
                    onToggleSearchOnClickOnly = { viewModel.setSearchOnClickOnly(!searchOnClickOnly) }
                )
                is TelegramAuthState.Error -> ErrorContent(
                    message = state.message,
                    onRetry = { viewModel.startAuth() }
                )
            }
        }
        } // inner padded Box

        if (showHomeGroupsPicker && authState is TelegramAuthState.Ready) {
            val chats by viewModel.pickableChats.collectAsState()
            TelegramHomeGroupsDialog(
                chats = chats,
                selectedIds = homeGroups.map { it.id }.toSet(),
                onToggle = { chat, selected -> viewModel.setHomeGroupSelected(chat, selected) },
                onDismiss = { showHomeGroupsPicker = false }
            )
        }

        if (showDisconnectConfirm) {
            DisconnectConfirmDialog(
                onConfirm = {
                    showDisconnectConfirm = false
                    viewModel.disconnect()
                },
                onDismiss = { showDisconnectConfirm = false }
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun IdleContent(onConnect: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.height(40.dp))
        Text(
            text = stringResource(R.string.telegram_connect_title),
            style = ArflixTypography.cardTitle.copy(fontSize = 22.sp),
            color = TextPrimary
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = stringResource(R.string.telegram_connect_desc),
            style = ArflixTypography.caption.copy(fontSize = 14.sp),
            color = TextSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 32.dp)
        )
        Spacer(modifier = Modifier.height(24.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth(0.72f)
                .background(Color.White.copy(alpha = 0.04f), RoundedCornerShape(12.dp))
                .border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(12.dp))
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Text(
                text = stringResource(R.string.telegram_disclaimer),
                style = ArflixTypography.caption.copy(fontSize = 11.sp),
                color = TextSecondary.copy(alpha = 0.7f),
                textAlign = TextAlign.Center
            )
        }
        Spacer(modifier = Modifier.height(24.dp))
        if (!TelegramConfig.isConfigured) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.72f)
                    .background(ErrorRed.copy(alpha = 0.12f), RoundedCornerShape(12.dp))
                    .border(1.dp, ErrorRed.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Text(
                    text = stringResource(R.string.telegram_not_configured),
                    style = ArflixTypography.caption.copy(fontSize = 12.sp),
                    color = ErrorRed,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        } else {
            ActionButton(label = stringResource(R.string.connect).uppercase(), onClick = onConnect)
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun LoadingContent(message: String) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.height(56.dp))
        LoadingIndicator(color = Pink, size = 40.dp, strokeWidth = 3.dp)
        Spacer(modifier = Modifier.height(16.dp))
        Text(text = message, style = ArflixTypography.caption.copy(fontSize = 14.sp), color = TextSecondary)
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun QrContent(link: String) {
    val qrBitmap = remember(link) { generateQrBitmap(link, 400) }
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.height(24.dp))
        Text(
            text = stringResource(R.string.telegram_scan_title),
            style = ArflixTypography.cardTitle.copy(fontSize = 20.sp),
            color = TextPrimary
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.telegram_scan_instructions),
            style = ArflixTypography.caption.copy(fontSize = 13.sp),
            color = TextSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(0.6f)
        )
        Spacer(modifier = Modifier.height(24.dp))
        if (qrBitmap != null) {
            Box(
                modifier = Modifier
                    .size(200.dp)
                    .background(Color.White, RoundedCornerShape(12.dp))
                    .padding(12.dp)
            ) {
                Image(
                    bitmap = qrBitmap.asImageBitmap(),
                    contentDescription = stringResource(R.string.telegram_qr_code_desc),
                    modifier = Modifier.fillMaxSize()
                )
            }
        } else {
            LoadingIndicator(color = Pink, size = 40.dp, strokeWidth = 3.dp)
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.telegram_qr_expires),
            style = ArflixTypography.caption.copy(fontSize = 11.sp),
            color = TextSecondary.copy(alpha = 0.6f)
        )
    }
}

private fun generateQrBitmap(content: String, size: Int): Bitmap? = try {
    val bitMatrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size)
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.RGB_565)
    for (x in 0 until size) {
        for (y in 0 until size) {
            bmp.setPixel(x, y, if (bitMatrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
        }
    }
    bmp
} catch (e: Exception) {
    if (e is kotlinx.coroutines.CancellationException) throw e

    null
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PhoneContent(onSubmit: (String) -> Unit) {
    var phone by remember { mutableStateOf("+") }
    var isSubmitting by remember { mutableStateOf(false) }
    var showValidation by remember { mutableStateOf(false) }

    val digits = phone.filter { it.isDigit() }
    val isValid = phone.startsWith("+") && digits.length >= 7
    val showError = showValidation && !isValid

    fun trySubmit() {
        showValidation = true
        if (isValid && !isSubmitting) {
            isSubmitting = true
            onSubmit(phone)
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.height(40.dp))
        Text(
            text = stringResource(R.string.telegram_phone_title),
            style = ArflixTypography.cardTitle.copy(fontSize = 22.sp),
            color = TextPrimary
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.telegram_phone_desc),
            style = ArflixTypography.caption.copy(fontSize = 13.sp),
            color = TextSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 32.dp)
        )
        Spacer(modifier = Modifier.height(24.dp))
        TextField(
            value = phone,
            onValueChange = { phone = it },
            label = { Text(stringResource(R.string.telegram_phone_label)) },
            placeholder = { Text("+1 650 555 1234", color = TextSecondary.copy(alpha = 0.35f)) },
            supportingText = {
                if (showError) {
                    Text(stringResource(R.string.telegram_phone_error), color = Pink)
                } else {
                    Text(stringResource(R.string.telegram_phone_format), color = TextSecondary.copy(alpha = 0.5f))
                }
            },
            isError = showError,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Phone,
                imeAction = ImeAction.Done
            ),
            keyboardActions = KeyboardActions(onDone = { trySubmit() }),
            singleLine = true,
            colors = inputColors(),
            modifier = Modifier.fillMaxWidth(0.75f)
        )
        Spacer(modifier = Modifier.height(20.dp))
        if (isSubmitting) {
            LoadingIndicator(color = Pink, size = 32.dp, strokeWidth = 2.5.dp)
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.telegram_sending_code),
                style = ArflixTypography.caption.copy(fontSize = 13.sp),
                color = TextSecondary
            )
        } else {
            ActionButton(label = stringResource(R.string.telegram_send_code), onClick = ::trySubmit)
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun CodeContent(codeLength: Int, onSubmit: (String) -> Unit) {
    var code by remember { mutableStateOf("") }
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.height(40.dp))
        Row(
            modifier = Modifier
                .background(SuccessGreen.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
                .border(1.dp, SuccessGreen.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Text(text = "✓  ", style = ArflixTypography.caption.copy(fontSize = 14.sp), color = SuccessGreen)
            Text(
                text = stringResource(R.string.telegram_code_sent),
                style = ArflixTypography.caption.copy(fontSize = 13.sp),
                color = SuccessGreen
            )
        }
        Spacer(modifier = Modifier.height(20.dp))
        Text(
            text = stringResource(R.string.telegram_code_title),
            style = ArflixTypography.cardTitle.copy(fontSize = 22.sp),
            color = TextPrimary
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.telegram_code_desc, codeLength),
            style = ArflixTypography.caption.copy(fontSize = 13.sp),
            color = TextSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 32.dp)
        )
        Spacer(modifier = Modifier.height(24.dp))
        TextField(
            value = code,
            onValueChange = { if (it.length <= codeLength) code = it },
            label = { Text(stringResource(R.string.telegram_code_label)) },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Number,
                imeAction = ImeAction.Done
            ),
            keyboardActions = KeyboardActions(onDone = { if (code.length == codeLength) onSubmit(code) }),
            singleLine = true,
            colors = inputColors(),
            modifier = Modifier.fillMaxWidth(0.55f)
        )
        Spacer(modifier = Modifier.height(20.dp))
        ActionButton(label = stringResource(R.string.confirm).uppercase()) { if (code.isNotBlank()) onSubmit(code) }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PasswordContent(onSubmit: (String) -> Unit) {
    var password by remember { mutableStateOf("") }
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.height(40.dp))
        Text(
            text = stringResource(R.string.telegram_2fa_title),
            style = ArflixTypography.cardTitle.copy(fontSize = 20.sp),
            color = TextPrimary
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.telegram_2fa_desc),
            style = ArflixTypography.caption.copy(fontSize = 13.sp),
            color = TextSecondary
        )
        Spacer(modifier = Modifier.height(24.dp))
        TextField(
            value = password,
            onValueChange = { password = it },
            label = { Text(stringResource(R.string.telegram_password_label)) },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                imeAction = ImeAction.Done
            ),
            keyboardActions = KeyboardActions(onDone = { onSubmit(password) }),
            singleLine = true,
            colors = inputColors(),
            modifier = Modifier.fillMaxWidth(0.55f)
        )
        Spacer(modifier = Modifier.height(20.dp))
        ActionButton(label = stringResource(R.string.confirm).uppercase(), onClick = { onSubmit(password) })
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ConnectedContent(
    firstName: String,
    cacheSizeBytes: Long,
    searchOnClickOnly: Boolean,
    homeGroupCount: Int,
    onOpenHomeGroups: () -> Unit,
    onDisconnect: () -> Unit,
    onClearCache: () -> Unit,
    onToggleSearchOnClickOnly: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.height(40.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(SuccessGreen.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
                .border(1.dp, SuccessGreen.copy(alpha = 0.2f), RoundedCornerShape(12.dp))
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = stringResource(R.string.connected),
                    style = ArflixTypography.cardTitle.copy(fontSize = 15.sp),
                    color = SuccessGreen
                )
                Text(
                    text = stringResource(R.string.telegram_signed_in_as, firstName),
                    style = ArflixTypography.caption.copy(fontSize = 13.sp),
                    color = TextSecondary
                )
            }
            var disconnectFocused by remember { mutableStateOf(false) }
            Box(
                modifier = Modifier
                    .onFocusChanged { disconnectFocused = it.isFocused }
                    .background(
                        if (disconnectFocused) Pink.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.08f),
                        RoundedCornerShape(8.dp)
                    )
                    .border(
                        width = 2.dp,
                        color = if (disconnectFocused) Pink else Color.Transparent,
                        shape = RoundedCornerShape(8.dp)
                    )
                    .clickable { onDisconnect() }
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Text(
                    text = stringResource(R.string.telegram_disconnect_btn),
                    style = ArflixTypography.label.copy(fontSize = 11.sp),
                    color = if (disconnectFocused) Pink else TextSecondary
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        var cacheFocused by remember { mutableStateOf(false) }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { cacheFocused = it.isFocused }
                .clickable { if (cacheSizeBytes > 0L) onClearCache() }
                .background(
                    if (cacheFocused) Pink.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.04f),
                    RoundedCornerShape(12.dp)
                )
                .border(
                    width = if (cacheFocused) 2.dp else 1.dp,
                    color = if (cacheFocused) Pink else Color.White.copy(alpha = 0.08f),
                    shape = RoundedCornerShape(12.dp)
                )
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = stringResource(R.string.telegram_video_cache),
                    style = ArflixTypography.cardTitle.copy(fontSize = 14.sp),
                    color = if (cacheFocused) Pink else TextPrimary
                )
                Text(
                    text = formatCacheSize(cacheSizeBytes),
                    style = ArflixTypography.caption.copy(fontSize = 13.sp),
                    color = TextSecondary
                )
            }
            if (cacheSizeBytes > 0L) {
                Text(
                    text = stringResource(R.string.telegram_clear_cache_btn),
                    style = ArflixTypography.label.copy(fontSize = 11.sp),
                    color = Pink
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        var searchModeFocused by remember { mutableStateOf(false) }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { searchModeFocused = it.isFocused }
                .clickable { onToggleSearchOnClickOnly() }
                .background(
                    if (searchModeFocused) Pink.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.04f),
                    RoundedCornerShape(12.dp)
                )
                .border(
                    width = if (searchModeFocused) 2.dp else 1.dp,
                    color = if (searchModeFocused) Pink else Color.White.copy(alpha = 0.08f),
                    shape = RoundedCornerShape(12.dp)
                )
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.telegram_search_on_click_title),
                    style = ArflixTypography.cardTitle.copy(fontSize = 14.sp),
                    color = if (searchModeFocused) Pink else TextPrimary
                )
                Text(
                    text = stringResource(R.string.telegram_search_on_click_desc),
                    style = ArflixTypography.caption.copy(fontSize = 13.sp),
                    color = TextSecondary
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = stringResource(if (searchOnClickOnly) R.string.on else R.string.off),
                style = ArflixTypography.label.copy(fontSize = 11.sp),
                color = if (searchOnClickOnly) SuccessGreen else TextSecondary
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        var homeGroupsFocused by remember { mutableStateOf(false) }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { homeGroupsFocused = it.isFocused }
                .clickable { onOpenHomeGroups() }
                .background(
                    if (homeGroupsFocused) Pink.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.04f),
                    RoundedCornerShape(12.dp)
                )
                .border(
                    width = if (homeGroupsFocused) 2.dp else 1.dp,
                    color = if (homeGroupsFocused) Pink else Color.White.copy(alpha = 0.08f),
                    shape = RoundedCornerShape(12.dp)
                )
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.telegram_home_groups_title),
                    style = ArflixTypography.cardTitle.copy(fontSize = 14.sp),
                    color = if (homeGroupsFocused) Pink else TextPrimary
                )
                Text(
                    text = stringResource(R.string.telegram_home_groups_desc),
                    style = ArflixTypography.caption.copy(fontSize = 13.sp),
                    color = TextSecondary
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = if (homeGroupCount > 0) {
                    stringResource(R.string.telegram_home_groups_count, homeGroupCount)
                } else {
                    stringResource(R.string.telegram_home_groups_none)
                },
                style = ArflixTypography.label.copy(fontSize = 11.sp),
                color = if (homeGroupCount > 0) SuccessGreen else TextSecondary
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ErrorContent(message: String, onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.height(40.dp))
        Icon(imageVector = Icons.Default.Close, contentDescription = null, tint = Pink, modifier = Modifier.size(40.dp))
        Spacer(modifier = Modifier.height(12.dp))
        Text(text = stringResource(R.string.telegram_connection_failed), style = ArflixTypography.cardTitle.copy(fontSize = 18.sp), color = TextPrimary)
        Spacer(modifier = Modifier.height(8.dp))
        Text(text = message, style = ArflixTypography.caption.copy(fontSize = 13.sp), color = TextSecondary)
        Spacer(modifier = Modifier.height(24.dp))
        ActionButton(label = stringResource(R.string.telegram_try_again), onClick = onRetry)
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ActionButton(label: String, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .onFocusChanged { focused = it.isFocused }
            .background(Pink.copy(alpha = if (focused) 0.35f else 0.15f), CircleShape)
            .border(if (focused) 2.dp else 1.dp, if (focused) Pink else Pink.copy(alpha = 0.4f), CircleShape)
            .clickable { onClick() }
            .padding(horizontal = 24.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = ArflixTypography.label.copy(fontSize = 13.sp, letterSpacing = 0.8.sp),
            color = Pink
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun DisconnectConfirmDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val focusRequester = remember { FocusRequester() }
    var focusedButton by remember { mutableIntStateOf(0) } // 0 = cancel, 1 = disconnect
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }

    BackHandler {
        onDismiss()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.65f))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 360.dp)
                .background(BackgroundElevated, RoundedCornerShape(16.dp))
                .clickable(enabled = false) {}
                .focusRequester(focusRequester)
                .focusable()
                .onKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                    when (event.key) {
                        Key.Back, Key.Escape -> { onDismiss(); true }
                        Key.DirectionLeft  -> { focusedButton = if (isRtl) 1 else 0; true }
                        Key.DirectionRight -> { focusedButton = if (isRtl) 0 else 1; true }
                        Key.Enter, Key.DirectionCenter -> {
                            if (focusedButton == 0) onDismiss() else onConfirm()
                            true
                        }
                        else -> false
                    }
                }
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = stringResource(R.string.telegram_disconnect_confirm_title),
                style = ArflixTypography.cardTitle.copy(fontSize = 18.sp),
                color = TextPrimary
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.telegram_disconnect_confirm_desc),
                style = ArflixTypography.caption.copy(fontSize = 13.sp),
                color = TextSecondary,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(24.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .background(
                            if (focusedButton == 0) Color.White.copy(alpha = 0.15f) else Color.White.copy(alpha = 0.06f),
                            RoundedCornerShape(8.dp)
                        )
                        .border(
                            width = if (focusedButton == 0) 2.dp else 0.dp,
                            color = if (focusedButton == 0) Color.White.copy(alpha = 0.5f) else Color.Transparent,
                            shape = RoundedCornerShape(8.dp)
                        )
                        .clickable { onDismiss() }
                        .padding(vertical = 13.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.cancel).uppercase(),
                        style = ArflixTypography.label.copy(fontSize = 12.sp),
                        color = TextPrimary
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .background(
                            if (focusedButton == 1) Pink.copy(alpha = 0.3f) else Pink.copy(alpha = 0.12f),
                            RoundedCornerShape(8.dp)
                        )
                        .border(
                            width = if (focusedButton == 1) 2.dp else 1.dp,
                            color = if (focusedButton == 1) Pink else Pink.copy(alpha = 0.35f),
                            shape = RoundedCornerShape(8.dp)
                        )
                        .clickable { onConfirm() }
                        .padding(vertical = 13.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.telegram_disconnect_btn),
                        style = ArflixTypography.label.copy(fontSize = 12.sp),
                        color = Pink
                    )
                }
            }
        }
    }
}

private fun formatCacheSize(bytes: Long): String = when {
    bytes <= 0 -> "Empty"
    bytes >= 1_000_000_000 -> "%.1f GB".format(bytes / 1_000_000_000.0)
    bytes >= 1_000_000 -> "%.1f MB".format(bytes / 1_000_000.0)
    bytes >= 1_000 -> "%.0f KB".format(bytes / 1_000.0)
    else -> "$bytes B"
}

@Composable
private fun inputColors() = TextFieldDefaults.colors(
    focusedContainerColor = BackgroundElevated,
    unfocusedContainerColor = BackgroundElevated,
    focusedTextColor = TextPrimary,
    unfocusedTextColor = TextPrimary,
    focusedLabelColor = Pink,
    unfocusedLabelColor = TextSecondary
)
