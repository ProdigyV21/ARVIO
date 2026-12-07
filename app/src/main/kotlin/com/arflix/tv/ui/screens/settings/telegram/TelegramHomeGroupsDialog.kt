package com.arflix.tv.ui.screens.settings.telegram

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arflix.tv.ui.theme.MotionDialog as Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.arflix.tv.R
import com.arflix.tv.data.telegram.TelegramPickableChat
import com.arflix.tv.ui.components.LoadingIndicator
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.BackgroundElevated
import com.arflix.tv.ui.theme.Pink
import com.arflix.tv.ui.theme.SuccessGreen
import com.arflix.tv.ui.theme.TextPrimary
import com.arflix.tv.ui.theme.TextSecondary

/** Settings → Telegram → Groups on Home: tick the chats that get a card in Home's Telegram row. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun TelegramHomeGroupsDialog(
    chats: List<TelegramPickableChat>?,
    selectedIds: Set<Long>,
    onToggle: (TelegramPickableChat, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        BackHandler(onBack = onDismiss)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.6f)),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth(0.9f)
                    .fillMaxHeight(0.86f)
                    .background(BackgroundElevated, RoundedCornerShape(16.dp))
                    .padding(20.dp)
            ) {
                Text(
                    text = stringResource(R.string.telegram_home_groups_title),
                    style = ArflixTypography.cardTitle.copy(fontSize = 18.sp),
                    color = TextPrimary
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.telegram_home_groups_desc),
                    style = ArflixTypography.caption.copy(fontSize = 12.sp),
                    color = TextSecondary
                )
                Spacer(Modifier.height(14.dp))

                val firstFocus = remember { FocusRequester() }
                val doneFocus = remember { FocusRequester() }
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        chats == null -> Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            LoadingIndicator()
                            Spacer(Modifier.height(10.dp))
                            Text(
                                stringResource(R.string.telegram_home_groups_loading),
                                style = ArflixTypography.caption.copy(fontSize = 13.sp),
                                color = TextSecondary
                            )
                        }
                        chats.isEmpty() -> Text(
                            stringResource(R.string.telegram_home_groups_empty),
                            style = ArflixTypography.caption.copy(fontSize = 13.sp),
                            color = TextSecondary,
                            modifier = Modifier.align(Alignment.Center)
                        )
                        else -> LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            itemsIndexed(chats, key = { _, chat -> chat.id }) { index, chat ->
                                ChatRow(
                                    chat = chat,
                                    selected = chat.id in selectedIds,
                                    modifier = if (index == 0) Modifier.focusRequester(firstFocus) else Modifier,
                                    onClick = { onToggle(chat, chat.id !in selectedIds) }
                                )
                            }
                        }
                    }
                }
                LaunchedEffect(chats == null) {
                    runCatching {
                        if (chats.isNullOrEmpty()) doneFocus.requestFocus() else firstFocus.requestFocus()
                    }
                }

                Spacer(Modifier.height(14.dp))
                var doneFocused by remember { mutableStateOf(false) }
                Box(
                    modifier = Modifier
                        .align(Alignment.End)
                        .focusRequester(doneFocus)
                        .onFocusChanged { doneFocused = it.isFocused }
                        .background(
                            if (doneFocused) Pink.copy(alpha = 0.3f) else Pink.copy(alpha = 0.12f),
                            RoundedCornerShape(8.dp)
                        )
                        .border(
                            width = if (doneFocused) 2.dp else 1.dp,
                            color = if (doneFocused) Pink else Pink.copy(alpha = 0.35f),
                            shape = RoundedCornerShape(8.dp)
                        )
                        .clickable { onDismiss() }
                        .padding(horizontal = 24.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = stringResource(R.string.telegram_home_groups_done).uppercase(),
                        style = ArflixTypography.label.copy(fontSize = 12.sp),
                        color = Pink
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ChatRow(
    chat: TelegramPickableChat,
    selected: Boolean,
    modifier: Modifier,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .background(
                if (focused) Pink.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.04f),
                RoundedCornerShape(10.dp)
            )
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = if (focused) Pink else Color.White.copy(alpha = 0.08f),
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = chat.title,
                style = ArflixTypography.cardTitle.copy(fontSize = 14.sp),
                color = if (focused) Pink else TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = stringResource(
                    when (chat.kind) {
                        TelegramPickableChat.Kind.SAVED_MESSAGES -> R.string.telegram_chat_kind_saved
                        TelegramPickableChat.Kind.CHANNEL -> R.string.telegram_chat_kind_channel
                        TelegramPickableChat.Kind.GROUP -> R.string.telegram_chat_kind_group
                    }
                ),
                style = ArflixTypography.caption.copy(fontSize = 12.sp),
                color = TextSecondary
            )
        }
        Spacer(Modifier.width(12.dp))
        Box(
            modifier = Modifier
                .size(24.dp)
                .background(
                    if (selected) SuccessGreen.copy(alpha = 0.25f) else Color.Transparent,
                    RoundedCornerShape(6.dp)
                )
                .border(1.5.dp, if (selected) SuccessGreen else TextSecondary.copy(alpha = 0.6f), RoundedCornerShape(6.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (selected) {
                Icon(Icons.Default.Check, contentDescription = null, tint = SuccessGreen, modifier = Modifier.size(18.dp))
            }
        }
    }
}
