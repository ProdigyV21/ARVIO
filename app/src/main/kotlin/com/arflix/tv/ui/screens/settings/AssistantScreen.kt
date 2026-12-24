package com.arflix.tv.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import coil.compose.AsyncImage
import com.arflix.tv.BuildConfig
import com.arflix.tv.R
import com.arflix.tv.data.assistant.ArvioAssistant
import com.arflix.tv.data.assistant.AssistantCatalog
import com.arflix.tv.data.assistant.AssistantChange
import com.arflix.tv.data.assistant.AssistantError
import com.arflix.tv.data.assistant.AssistantProposal
import com.arflix.tv.server.PhoneInputServer
import com.arflix.tv.ui.components.PhoneInputButton
import com.arflix.tv.ui.components.PhoneInputPanel
import com.arflix.tv.ui.components.SettingsRow
import com.arflix.tv.ui.components.TextInputModal
import com.arflix.tv.ui.screens.search.rememberVoiceSearch
import com.arflix.tv.ui.skin.resolveAccentColor
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.MotionDialog as Dialog
import com.arflix.tv.ui.theme.Pink
import com.arflix.tv.ui.theme.TextPrimary
import com.arflix.tv.ui.theme.TextSecondary
import com.arflix.tv.ui.theme.appBackgroundDark
import com.arflix.tv.ui.theme.contrastingContentColor
import com.arflix.tv.util.LocalDeviceType
import java.util.Locale
import kotlin.math.abs

/** Builds without ARVIO's Premium server don't offer the assistant. */
internal val ASSISTANT_AVAILABLE = BuildConfig.PREMIUM_AI_URL.isNotBlank()

private const val POSTER_URL = "https://image.tmdb.org/t/p/w185"
private const val MAX_NAMES = 4

/** The one row of the Assistant section in Settings; the assistant itself opens on top. */
@Composable
internal fun AssistantSettings(isFocused: Boolean, onOpen: () -> Unit) {
    SettingsRow(
        title = stringResource(R.string.assistant_title),
        subtitle = stringResource(R.string.assistant_open_desc),
        value = stringResource(R.string.settings_open),
        isFocused = isFocused,
        onClick = onOpen,
    )
}

/**
 * The assistant: say which catalog you want or how Live TV should look, see what it
 * proposes, and only then add it. On a TV the words come from the on-screen keyboard, the
 * microphone or the phone.
 */
@Composable
internal fun AssistantDialog(viewModel: AssistantViewModel = hiltViewModel(), onDismiss: () -> Unit) {
    val touch = LocalDeviceType.current.isTouchDevice()
    val state by viewModel.state.collectAsState()
    var draft by rememberSaveable { mutableStateOf("") }
    var typing by remember { mutableStateOf(false) }
    val voice = rememberVoiceSearch(
        onPartial = { draft = it },
        // What was heard is shown first: a wrong word would cost a request.
        onResult = { draft = it; typing = !touch },
    )
    val ask: (String) -> Unit = { text ->
        typing = false
        if (!state.working && text.isNotBlank()) {
            draft = ""
            viewModel.ask(text)
        }
    }
    val focus = remember { AssistantFocus() }
    LaunchedEffect(Unit) { viewModel.refresh() }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = !touch),
    ) {
        if (!touch && !typing) FocusNextStep(state, focus)
        Box(Modifier.fillMaxSize().background(appBackgroundDark()), contentAlignment = Alignment.TopCenter) {
            BoxWithConstraints(
                modifier = Modifier
                    .widthIn(max = 860.dp)
                    .fillMaxHeight()
                    .systemBarsPadding()
                    .imePadding()
                    .padding(horizontal = if (touch) 16.dp else 32.dp, vertical = if (touch) 12.dp else 24.dp),
            ) {
                val roomForHeader = maxHeight >= 200.dp
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    // A phone on its side with the keyboard open has room for little more than the question.
                    if (roomForHeader) AssistantHeader(state, onClose = onDismiss.takeIf { touch })
                    AssistantConversation(
                        state = state,
                        actionFocus = focus.action,
                        onExample = { draft = it; typing = !touch },
                        onApply = viewModel::apply,
                        onUndo = viewModel::undo,
                        modifier = Modifier.weight(1f),
                    )
                    if (state.working) LinearProgressIndicator(Modifier.fillMaxWidth(), color = resolveAccentColor(Pink), trackColor = Color.White.copy(alpha = 0.1f))
                    val blocked = state.blocked
                    val speak = voice::toggle.takeIf { voice.isAvailable }
                    when {
                        blocked != null -> AssistantBlocked(blocked, focus.input, onRetry = viewModel::refresh, onClose = onDismiss)
                        touch -> AssistantTouchInput(draft, { draft = it }, { ask(draft) }, speak, voice.isListening)
                        else -> AssistantTvInput(draft, focus.input, onType = { typing = true }, onPhone = ask, speak, voice.isListening)
                    }
                }
            }
            if (!touch) TextInputModal(
                isVisible = typing,
                title = stringResource(R.string.assistant_hint),
                initialValue = draft,
                onConfirm = ask,
                onCancel = { typing = false },
            )
        }
    }
}

private class AssistantFocus {
    /** The Add/Apply button of the newest answer. */
    val action = FocusRequester()
    /** Where the next question starts. */
    val input = FocusRequester()
}

/** On a TV something always has focus: the button for a new proposal, otherwise the question field. */
@Composable
private fun FocusNextStep(state: AssistantUiState, focus: AssistantFocus) {
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    val newest = state.exchanges.lastOrNull()
    val decide = !state.working && newest?.proposal?.hasProposal == true && newest.step != AssistantExchange.Step.APPLIED
    LaunchedEffect(windowFocused, state.exchanges.size, state.working, decide, state.blocked) {
        if (!windowFocused) return@LaunchedEffect
        withFrameNanos { }
        runCatching { (if (decide) focus.action else focus.input).requestFocus() }
    }
}

@Composable
private fun AssistantHeader(state: AssistantUiState, onClose: (() -> Unit)?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.assistant_title), style = ArflixTypography.sectionTitle.copy(fontSize = 24.sp), color = TextPrimary)
            state.usage?.let { usage ->
                val text = if (usage.ownKey) stringResource(R.string.assistant_usage_own_key) else stringResource(R.string.assistant_usage, usage.used, usage.limit)
                Text(text, style = ArflixTypography.caption, color = TextSecondary)
            }
        }
        if (onClose != null) AssistantIconButton(Icons.Default.Close, stringResource(R.string.close), onClose)
    }
}

@Composable
private fun AssistantConversation(
    state: AssistantUiState,
    actionFocus: FocusRequester,
    onExample: (String) -> Unit,
    onApply: () -> Unit,
    onUndo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scroll = rememberScrollState()
    LaunchedEffect(state.exchanges.size, state.working) {
        if (state.exchanges.isEmpty()) return@LaunchedEffect
        withFrameNanos { }
        scroll.animateScrollTo(scroll.maxValue)
    }
    Column(modifier.fillMaxWidth().verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (state.exchanges.isEmpty()) {
            Text(stringResource(R.string.assistant_desc), style = ArflixTypography.body, color = TextSecondary)
            if (state.blocked == null) {
                Text(stringResource(R.string.assistant_examples), style = ArflixTypography.caption, color = TextSecondary)
                listOf(R.string.assistant_example_1, R.string.assistant_example_2, R.string.assistant_example_3, R.string.assistant_example_4).forEach { id ->
                    val example = stringResource(id)
                    AssistantButton(example, onClick = { onExample(example) }, modifier = Modifier.fillMaxWidth())
                }
            }
        }
        state.exchanges.forEach { exchange ->
            Text(
                text = exchange.message,
                style = ArflixTypography.body,
                color = TextPrimary,
                modifier = Modifier
                    .align(Alignment.End)
                    .padding(start = 48.dp)
                    .background(Color.White.copy(alpha = 0.12f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 9.dp),
            )
            exchange.proposal?.let { proposal ->
                if (proposal.reply.isNotBlank()) Text(proposal.reply, style = ArflixTypography.body, color = TextPrimary)
                proposal.catalogs.forEach { AssistantCatalogCard(it) }
                if (proposal.changes.isNotEmpty()) AssistantChangesCard(proposal)
                AssistantDecision(exchange, proposal, exchange === state.current, state.working, actionFocus, onApply, onUndo)
            }
            exchange.error?.let { Text(assistantErrorText(it), style = ArflixTypography.body, color = TextSecondary) }
        }
        if (state.working && state.exchanges.lastOrNull()?.let { it.proposal == null && it.error == null } == true) {
            Text(stringResource(R.string.assistant_working), style = ArflixTypography.body, color = TextSecondary)
        }
    }
}

/** Nothing has changed until the first button here is pressed; afterwards it offers the way back. */
@Composable
private fun AssistantDecision(
    exchange: AssistantExchange,
    proposal: AssistantProposal,
    current: Boolean,
    working: Boolean,
    focus: FocusRequester,
    onApply: () -> Unit,
    onUndo: () -> Unit,
) {
    val usable = proposal.changes.isNotEmpty() || proposal.catalogs.any { it.count > 0 }
    if (!usable) return
    val applied = exchange.step == AssistantExchange.Step.APPLIED
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (exchange.step != AssistantExchange.Step.PROPOSED) {
            Text(stringResource(if (applied) R.string.done else R.string.assistant_undone), style = ArflixTypography.body, color = TextSecondary)
        }
        if (current && applied) {
            AssistantButton(stringResource(R.string.assistant_undo), onClick = { if (!working) onUndo() })
        } else if (current) {
            AssistantButton(
                text = stringResource(if (proposal.changes.isEmpty()) R.string.add else R.string.assistant_apply),
                onClick = { if (!working) onApply() },
                modifier = Modifier.focusRequester(focus),
                primary = true,
            )
        }
    }
}

@Composable
private fun AssistantCatalogCard(catalog: AssistantCatalog) {
    AssistantCard {
        Text(catalog.title, style = ArflixTypography.cardTitle, color = TextPrimary)
        val facts = listOfNotNull(
            stringResource(R.string.assistant_count, catalog.count),
            if (catalog.live && catalog.count > 0) stringResource(R.string.assistant_live) else null,
        )
        Text(facts.joinToString(" · "), style = ArflixTypography.caption, color = TextSecondary)
        if (catalog.preview.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(catalog.preview) { title ->
                    Column(Modifier.width(76.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        AsyncImage(
                            model = title.posterPath.takeIf { it.isNotBlank() }?.let { POSTER_URL + it },
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.08f)),
                        )
                        Text(title.title, style = ArflixTypography.caption.copy(fontSize = 11.sp), color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            listOfNotNull(title.year.takeIf { it > 0 }?.toString(), title.rating.takeIf { it.isNotBlank() }?.let { "★ $it" }).joinToString(" "),
                            style = ArflixTypography.caption.copy(fontSize = 11.sp),
                            color = TextSecondary,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
        if (catalog.notFound.isNotEmpty()) {
            Text(stringResource(R.string.assistant_not_found, shortList(catalog.notFound)), style = ArflixTypography.caption, color = TextSecondary)
        }
    }
}

@Composable
private fun AssistantChangesCard(proposal: AssistantProposal) {
    AssistantCard {
        proposal.changes.forEach { change ->
            Text("• " + describe(change, proposal), style = ArflixTypography.body, color = TextPrimary)
        }
    }
}

/** A block of the answer. On a TV it takes focus, so Up reaches the part that has scrolled away. */
@Composable
private fun AssistantCard(content: @Composable () -> Unit) {
    val touch = LocalDeviceType.current.isTouchDevice()
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color.White.copy(alpha = 0.05f), shape)
            .border(1.dp, Color.White.copy(alpha = if (focused) 0.7f else 0.08f), shape)
            .then(if (touch) Modifier else Modifier.onFocusChanged { focused = it.isFocused }.focusable())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) { content() }
}

@Composable
private fun AssistantBlocked(error: AssistantError, focus: FocusRequester, onRetry: () -> Unit, onClose: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(assistantErrorText(error), style = ArflixTypography.body, color = TextPrimary)
        val nothingToRetry = error == AssistantError.MONTHLY_LIMIT
        AssistantButton(
            text = stringResource(if (nothingToRetry) R.string.close else R.string.retry),
            onClick = if (nothingToRetry) onClose else onRetry,
            modifier = Modifier.focusRequester(focus),
        )
    }
}

@Composable
private fun AssistantTvInput(
    draft: String,
    focus: FocusRequester,
    onType: () -> Unit,
    onPhone: (String) -> Unit,
    onSpeak: (() -> Unit)?,
    listening: Boolean,
) {
    var phone by remember { mutableStateOf(false) }
    val hint = stringResource(R.string.assistant_hint)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            AssistantButton(
                text = if (listening && draft.isBlank()) stringResource(R.string.search_voice_listening) else draft.ifBlank { hint },
                onClick = onType,
                modifier = Modifier.weight(1f).focusRequester(focus),
            )
            if (onSpeak != null) AssistantButton(stringResource(R.string.assistant_speak), onSpeak, icon = Icons.Default.Mic)
            PhoneInputButton(revealed = phone, onClick = { phone = !phone })
        }
        if (phone) PhoneInputPanel(
            title = stringResource(R.string.assistant_title),
            fields = listOf(PhoneInputServer.Field(hint, multiline = true)),
            onValues = { values ->
                phone = false
                onPhone(values.firstOrNull().orEmpty())
            },
        )
    }
}

@Composable
private fun AssistantTouchInput(
    draft: String,
    onDraft: (String) -> Unit,
    onAsk: () -> Unit,
    onSpeak: (() -> Unit)?,
    listening: Boolean,
) {
    val focusManager = LocalFocusManager.current
    val send = { focusManager.clearFocus(); onAsk() }
    val shape = RoundedCornerShape(22.dp)
    Row(
        modifier = Modifier.fillMaxWidth().background(Color.White.copy(alpha = 0.08f), shape).padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicTextField(
            value = draft,
            onValueChange = { onDraft(it.take(ArvioAssistant.MAX_MESSAGE_CHARS)) },
            modifier = Modifier.weight(1f).heightIn(min = 48.dp).padding(vertical = 13.dp),
            textStyle = ArflixTypography.body.copy(color = TextPrimary),
            cursorBrush = SolidColor(TextPrimary),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { send() }),
            maxLines = 4,
            decorationBox = { field ->
                Box {
                    if (draft.isEmpty()) {
                        Text(
                            stringResource(if (listening) R.string.search_voice_listening else R.string.assistant_hint),
                            style = ArflixTypography.body,
                            color = TextSecondary,
                        )
                    }
                    field()
                }
            },
        )
        if (onSpeak != null) AssistantIconButton(Icons.Default.Mic, stringResource(R.string.assistant_speak), onSpeak)
        AssistantIconButton(Icons.AutoMirrored.Filled.Send, stringResource(R.string.assistant_ask), send)
    }
}

@Composable
private fun AssistantIconButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier.size(48.dp).clip(RoundedCornerShape(24.dp)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = label, tint = TextPrimary, modifier = Modifier.size(22.dp)) }
}

@Composable
private fun AssistantButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    icon: ImageVector? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val background = when {
        focused -> Color.White
        primary && LocalDeviceType.current.isTouchDevice() -> resolveAccentColor(Pink)
        else -> Color.White.copy(alpha = if (primary) 0.2f else 0.08f)
    }
    val content = if (background.alpha == 1f) contrastingContentColor(background) else TextPrimary
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = modifier
            .clip(shape)
            .background(background, shape)
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .heightIn(min = 44.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(18.dp))
        Text(text, style = ArflixTypography.body, color = content, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun assistantErrorText(error: AssistantError): String = when (error) {
    AssistantError.SIGNED_OUT, AssistantError.NO_PREMIUM -> stringResource(R.string.assistant_error_premium, stringResource(R.string.ai_subtitles_section))
    AssistantError.OWN_KEY_FAILED -> stringResource(R.string.assistant_error_own_key, stringResource(R.string.ai_subtitles_section))
    AssistantError.MONTHLY_LIMIT -> stringResource(R.string.assistant_error_limit, stringResource(R.string.ai_subtitles_section))
    AssistantError.UNAVAILABLE -> stringResource(R.string.assistant_error_unavailable)
    AssistantError.OFFLINE -> stringResource(R.string.assistant_error_offline)
    AssistantError.FAILED -> stringResource(R.string.assistant_error_failed)
}

/** One proposed change in words, with the names the member knows. */
@Composable
private fun describe(change: AssistantChange, proposal: AssistantProposal): String {
    val names = shortList(change.targets.map(proposal::nameOf))
    return when (change.type) {
        "group_hide" -> stringResource(R.string.assistant_change_group_hide, names)
        "group_show" -> stringResource(R.string.assistant_change_group_show, names)
        "group_show_only" -> stringResource(R.string.assistant_change_group_show_only, names)
        "group_rename", "catalog_rename" -> stringResource(R.string.assistant_change_rename, names, change.name)
        "catalog_remove" -> stringResource(R.string.assistant_change_remove, names)
        "catalog_move" -> stringResource(R.string.assistant_change_move, names, change.position)
        "group_order", "channel_order" -> stringResource(R.string.assistant_change_first, names)
        "group_favorite", "channel_favorite" -> stringResource(R.string.assistant_change_favorite, names)
        "group_unfavorite", "channel_unfavorite" -> stringResource(R.string.assistant_change_unfavorite, names)
        "guide_use" -> stringResource(R.string.assistant_change_guide_use, names, proposal.nameOf(change.source))
        "guide_none" -> stringResource(R.string.assistant_change_guide_none, names)
        "guide_reset" -> stringResource(R.string.assistant_change_guide_reset, names)
        "guide_offset" -> stringResource(R.string.assistant_change_guide_offset, names, guideShift(change.minutes))
        else -> names
    }
}

@Composable
private fun shortList(names: List<String>): String {
    val shown = names.take(MAX_NAMES).joinToString(", ")
    return if (names.size > MAX_NAMES) stringResource(R.string.assistant_more, shown, names.size - MAX_NAMES) else shown
}

/** "+1:30", or "0:00" for the guide's own times. The mark keeps the sign in front in Arabic and Hebrew. */
internal fun guideShift(minutes: Int): String {
    val sign = if (minutes > 0) "+" else if (minutes < 0) "-" else ""
    return "\u200E" + String.format(Locale.ROOT, "%s%d:%02d", sign, abs(minutes) / 60, abs(minutes) % 60)
}
