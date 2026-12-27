package com.arflix.tv.ui.screens.settings

import android.text.format.DateUtils
import android.view.WindowManager
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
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
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import coil.compose.AsyncImage
import com.arflix.tv.BuildConfig
import com.arflix.tv.R
import com.arflix.tv.data.assistant.ArvioAssistant
import com.arflix.tv.data.assistant.AssistantCatalog
import com.arflix.tv.data.assistant.AssistantChange
import com.arflix.tv.data.assistant.AssistantError
import com.arflix.tv.data.assistant.AssistantProgramme
import com.arflix.tv.data.assistant.AssistantProposal
import com.arflix.tv.data.assistant.AssistantSetting
import com.arflix.tv.data.model.IptvProgram
import com.arflix.tv.data.model.MediaType
import com.arflix.tv.server.PhoneInputServer
import com.arflix.tv.ui.components.PhoneInputButton
import com.arflix.tv.ui.components.PhoneInputPanel
import com.arflix.tv.ui.components.SettingsRow
import com.arflix.tv.ui.components.TextInputModal
import com.arflix.tv.ui.screens.search.rememberVoiceSearch
import com.arflix.tv.ui.skin.resolveAccentColor
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.Pink
import com.arflix.tv.ui.theme.TextPrimary
import com.arflix.tv.ui.theme.TextSecondary
import com.arflix.tv.ui.theme.appBackgroundDark
import com.arflix.tv.ui.theme.contrastingContentColor
import com.arflix.tv.util.LocalDeviceType
import com.arflix.tv.util.findActivity
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.launch

/** Builds without ARVIO's Premium server don't offer the assistant. */
internal val ASSISTANT_AVAILABLE = BuildConfig.PREMIUM_AI_URL.isNotBlank()

private const val POSTER_URL = "https://image.tmdb.org/t/p/w185"
private const val MAX_NAMES = 4
private const val LONG_REPLY_CHARS = 300

private val ASSISTANT_EXAMPLES = listOf(
    R.string.assistant_example_1, R.string.assistant_example_2, R.string.assistant_example_3,
    R.string.assistant_example_4, R.string.assistant_example_5, R.string.assistant_example_6,
)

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

/** Where answers lead: a title's page, Live TV, one setting. */
internal class AssistantLinks(
    val openTitle: (MediaType, Int) -> Unit,
    val openLiveTv: () -> Unit,
    val openSetting: (AssistantSetting) -> Unit,
)

/**
 * The assistant: ask what to watch, what is on TV or how something in ARVIO works, or say which
 * catalog you want, how Live TV should look or what to set differently. Answers can be opened; a
 * change is shown first and only made after a yes. On a TV the words come from the on-screen
 * keyboard, the microphone or the phone.
 *
 * [question] is asked right away, for someone who already typed it in Search.
 */
@Composable
internal fun AssistantScreen(
    question: String?,
    settingsViewModel: SettingsViewModel,
    onOpenTitle: (MediaType, Int) -> Unit,
    onOpenLiveTv: () -> Unit,
    onOpenSetting: (SettingPlace) -> Unit,
    onBack: () -> Unit,
    viewModel: AssistantViewModel = hiltViewModel(),
) {
    val touch = LocalDeviceType.current.isTouchDevice()
    val state by viewModel.state.collectAsState()
    val settings = rememberAssistantSettings(settingsViewModel)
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
            viewModel.ask(text, settings)
        }
    }
    // Coming back from a title or a setting, the remote continues where it left.
    var opened by rememberSaveable { mutableStateOf<String?>(null) }
    val focus = remember { AssistantFocus() }
    val links = AssistantLinks(
        openTitle = { type, id -> opened = titleKey(type, id); onOpenTitle(type, id) },
        openLiveTv = onOpenLiveTv,
        openSetting = { setting ->
            opened = settingKey(setting)
            settings.placeOf(setting.id)?.let(onOpenSetting)
        },
    )
    if (touch) KeyboardResizesOnly()
    LaunchedEffect(Unit) { viewModel.start(question, settings) }
    // A setting may have been changed by hand on the page this screen opened.
    LifecycleResumeEffect(settingsViewModel) {
        settingsViewModel.reloadSettings()
        onPauseOrDispose { }
    }

    val target = resultKeys(state.exchanges.lastOrNull()?.proposal).let { keys -> opened?.takeIf { it in keys } ?: keys.firstOrNull() }
    if (!touch && !typing) FocusNextStep(state, focus, target)
    CompositionLocalProvider(LocalAssistantResult provides AssistantResultFocus(target, focus.result)) {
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
                    if (roomForHeader) AssistantHeader(state, onClose = onBack.takeIf { touch })
                    AssistantConversation(
                        state = state,
                        actionFocus = focus.action,
                        onExample = ask,
                        onShareHistory = viewModel::setSharesHistory,
                        onApply = { suggestion -> viewModel.apply(settings, suggestion) },
                        onUndo = viewModel::undo,
                        links = links,
                        programmes = AssistantProgrammeActions(viewModel),
                        modifier = Modifier.weight(1f),
                    )
                    if (state.working) LinearProgressIndicator(Modifier.fillMaxWidth(), color = resolveAccentColor(Pink), trackColor = Color.White.copy(alpha = 0.1f))
                    val blocked = state.blocked
                    val speak = voice::toggle.takeIf { voice.isAvailable }
                    when {
                        blocked != null -> AssistantBlocked(blocked, focus.input, onRetry = viewModel::refresh, onClose = onBack)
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

/** Without this Android also slides the window up for the keyboard, on top of imePadding. */
@Composable
private fun KeyboardResizesOnly() {
    val window = LocalContext.current.findActivity()?.window ?: return
    DisposableEffect(window) {
        val before = window.attributes.softInputMode
        @Suppress("DEPRECATION")
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        onDispose { window.setSoftInputMode(before) }
    }
}

private class AssistantFocus {
    /** The Add/Apply button of the newest answer. */
    val action = FocusRequester()
    /** The first thing to open in the newest answer, or the one that was opened last. */
    val result = FocusRequester()
    /** Where the next question starts. */
    val input = FocusRequester()
}

/** Which result of the newest answer the remote starts on. */
private class AssistantResultFocus(val key: String?, val requester: FocusRequester)

private val LocalAssistantResult = compositionLocalOf { AssistantResultFocus(null, FocusRequester()) }

/** Marks this as the result [key], so [FocusNextStep] can find it. Only the newest answer has a target. */
@Composable
private fun Modifier.assistantResult(key: String, newest: Boolean): Modifier {
    val focus = LocalAssistantResult.current
    return if (newest && focus.key == key) focusRequester(focus.requester) else this
}

private fun titleKey(type: MediaType, id: Int) = "title:$type:$id"
private fun programmeKey(programme: AssistantProgramme) = "programme:${programme.ref}"
private fun settingKey(setting: AssistantSetting) = "setting:${setting.id}"

/** Everything in an answer that can be opened, in the order it is shown. */
private fun resultKeys(proposal: AssistantProposal?): List<String> = if (proposal == null) emptyList() else
    proposal.catalogs.flatMap { it.preview }.map { titleKey(it.type, it.id) } +
        proposal.programmes.map(::programmeKey) + proposal.openSettings.map(::settingKey)

/** On a TV something always has focus: the button for a new proposal, else what there is to open, else the question field. */
@Composable
private fun FocusNextStep(state: AssistantUiState, focus: AssistantFocus, result: String?) {
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    val newest = state.exchanges.lastOrNull()
    val decide = !state.working && newest?.proposal?.hasProposal == true && newest.step != AssistantExchange.Step.APPLIED
    // Adding suggestions as a row or taking that back leaves the focus on its button.
    val decided = newest?.step != AssistantExchange.Step.PROPOSED
    LaunchedEffect(windowFocused, state.exchanges.size, state.working, decide, state.blocked) {
        if (!windowFocused) return@LaunchedEffect
        withFrameNanos { }
        val next = when {
            decide -> focus.action
            state.working || state.blocked != null -> focus.input
            decided && newest?.proposal?.hasProposal == false -> focus.action
            result != null && !decided -> focus.result
            else -> focus.input
        }
        if (runCatching { next.requestFocus() }.isFailure) runCatching { focus.input.requestFocus() }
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

/**
 * On a TV the page follows the focus, and the questions and short answers take none. With nothing left
 * to focus above, Up scrolls towards the start instead, and Down goes back to the focused place.
 */
@Composable
internal fun Modifier.remoteReachesText(scroll: ScrollState): Modifier {
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    // Where the page was when Up began to scroll. The focused item is out of sight from then on, so
    // moving the focus from there would jump to the question field below.
    var leftAt by remember { mutableStateOf<Int?>(null) }
    return onFocusChanged { if (!it.hasFocus) leftAt = null }.onKeyEvent { event ->
        if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
        val back = leftAt
        when (event.key) {
            Key.DirectionUp -> when {
                back == null && focusManager.moveFocus(FocusDirection.Up) -> true
                scroll.canScrollBackward -> {
                    if (back == null) leftAt = scroll.value
                    scope.launch { scroll.animateScrollBy(-scroll.viewportSize * 0.7f) }
                    true
                }
                else -> back != null
            }
            Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight -> if (back == null) false else {
                leftAt = null
                scope.launch { scroll.animateScrollTo(back) }
                true
            }
            else -> false
        }
    }
}

@Composable
private fun AssistantConversation(
    state: AssistantUiState,
    actionFocus: FocusRequester,
    onExample: (String) -> Unit,
    onShareHistory: (Boolean) -> Unit,
    onApply: (AssistantCatalog?) -> Unit,
    onUndo: () -> Unit,
    links: AssistantLinks,
    programmes: AssistantProgrammeActions,
    modifier: Modifier = Modifier,
) {
    val scroll = rememberScrollState()
    // Coming back to this screen keeps the place; only something new scrolls into view.
    var shown by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(state.exchanges.size, state.working) {
        val now = "${state.exchanges.size} ${state.working}"
        if (state.exchanges.isEmpty() || now == shown) return@LaunchedEffect
        shown = now
        withFrameNanos { }
        scroll.animateScrollTo(scroll.maxValue)
    }
    val touch = LocalDeviceType.current.isTouchDevice()
    Column(
        modifier.fillMaxWidth().then(if (touch) Modifier else Modifier.remoteReachesText(scroll)).verticalScroll(scroll),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (state.exchanges.isEmpty()) {
            Text(stringResource(R.string.assistant_desc), style = ArflixTypography.body, color = TextSecondary)
            if (state.blocked == null) {
                Text(stringResource(R.string.assistant_examples), style = ArflixTypography.caption, color = TextSecondary)
                ASSISTANT_EXAMPLES.forEach { id ->
                    val example = stringResource(id)
                    AssistantButton(example, onClick = { onExample(example) }, modifier = Modifier.fillMaxWidth())
                }
                AssistantHistorySwitch(state.sharesHistory, onShareHistory)
            }
        }
        state.exchanges.forEachIndexed { index, exchange ->
            val newest = index == state.exchanges.lastIndex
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
                if (proposal.reply.isNotBlank()) AssistantReply(proposal.reply)
                proposal.catalogs.forEach { AssistantCatalogCard(it, newest, links) }
                if (proposal.programmes.isNotEmpty()) AssistantProgrammesCard(proposal.programmes, newest, programmes, links)
                proposal.openSettings.forEach { setting ->
                    AssistantButton(
                        text = stringResource(R.string.assistant_open_setting, setting.name),
                        onClick = { links.openSetting(setting) },
                        modifier = Modifier.assistantResult(settingKey(setting), newest),
                        reach = Modifier.fillMaxWidth(),
                    )
                }
                if (proposal.changes.isNotEmpty()) AssistantChangesCard(proposal)
                AssistantDecision(exchange, proposal, exchange === state.current, state.working, actionFocus, onApply, onUndo)
                // Stays after switching on, so the person sees that it is on.
                val offersHistory = remember { !state.sharesHistory }
                if (newest && offersHistory && proposal.catalogs.any { it.suggestions }) AssistantHistorySwitch(state.sharesHistory, onShareHistory)
            }
            exchange.error?.let { Text(assistantErrorText(it), style = ArflixTypography.body, color = TextSecondary) }
        }
        if (state.working && state.exchanges.lastOrNull()?.let { it.proposal == null && it.error == null } == true) {
            Text(stringResource(R.string.assistant_working), style = ArflixTypography.body, color = TextSecondary)
        }
    }
}

/** Off until the member turns it on: then the titles they watched and saved go to the AI with a question. */
@Composable
private fun AssistantHistorySwitch(on: Boolean, onChange: (Boolean) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color.White.copy(alpha = 0.05f), shape)
            .border(1.dp, Color.White.copy(alpha = if (focused) 0.7f else 0.08f), shape)
            .onFocusChanged { focused = it.isFocused }
            .clickable { onChange(!on) }
            .padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.assistant_history), style = ArflixTypography.body, color = TextPrimary)
            Text(stringResource(R.string.assistant_history_desc), style = ArflixTypography.caption, color = TextSecondary)
        }
        Text(stringResource(if (on) R.string.on else R.string.off), style = ArflixTypography.body, color = if (on) TextPrimary else TextSecondary)
    }
}

/** A long answer, such as a recap, has to be readable to its end with the remote: it takes focus. */
@Composable
private fun AssistantReply(text: String) {
    if (text.length < LONG_REPLY_CHARS) Text(text, style = ArflixTypography.body, color = TextPrimary)
    else AssistantCard { Text(text, style = ArflixTypography.body, color = TextPrimary) }
}

/**
 * Nothing has changed until the first button here is pressed; afterwards it offers the way back.
 * Under suggestions to watch now the button is an extra: keep them as a row on Home.
 */
@Composable
private fun AssistantDecision(
    exchange: AssistantExchange,
    proposal: AssistantProposal,
    current: Boolean,
    working: Boolean,
    focus: FocusRequester,
    onApply: (AssistantCatalog?) -> Unit,
    onUndo: () -> Unit,
) {
    val suggestion = if (proposal.hasProposal) null else proposal.catalogs.firstOrNull { it.count > 0 } ?: return
    val applied = exchange.step == AssistantExchange.Step.APPLIED
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (exchange.step != AssistantExchange.Step.PROPOSED) {
            Text(stringResource(if (applied) R.string.done else R.string.assistant_undone), style = ArflixTypography.body, color = TextSecondary)
        }
        if (current && applied) {
            AssistantButton(
                stringResource(R.string.assistant_undo),
                onClick = { if (!working) onUndo() },
                modifier = if (suggestion == null) Modifier else Modifier.focusRequester(focus),
                reach = Modifier.weight(1f),
            )
        } else if (current) {
            AssistantButton(
                text = stringResource(
                    when {
                        suggestion != null -> R.string.assistant_add_row
                        proposal.changes.isEmpty() -> R.string.add
                        else -> R.string.assistant_apply
                    }
                ),
                onClick = { if (!working) onApply(suggestion) },
                modifier = Modifier.focusRequester(focus),
                primary = suggestion == null,
                reach = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun AssistantCatalogCard(catalog: AssistantCatalog, newest: Boolean, links: AssistantLinks) {
    AssistantCard(focusable = catalog.preview.isEmpty()) {
        Text(catalog.title, style = ArflixTypography.cardTitle, color = TextPrimary)
        val facts = listOfNotNull(
            stringResource(R.string.assistant_count, catalog.count),
            if (catalog.live && catalog.count > 0 && !catalog.suggestions) stringResource(R.string.assistant_live) else null,
        )
        Text(facts.joinToString(" · "), style = ArflixTypography.caption, color = TextSecondary)
        if (catalog.preview.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(catalog.preview, key = { titleKey(it.type, it.id) }) { title ->
                    AssistantPoster(
                        title = title,
                        width = if (catalog.suggestions) 112.dp else 76.dp,
                        onClick = { links.openTitle(title.type, title.id) },
                        modifier = Modifier.assistantResult(titleKey(title.type, title.id), newest),
                    )
                }
            }
        }
        if (catalog.notFound.isNotEmpty()) {
            Text(stringResource(R.string.assistant_not_found, shortList(catalog.notFound)), style = ArflixTypography.caption, color = TextSecondary)
        }
    }
}

/** A title to open, with the reason it was picked when there is one. */
@Composable
private fun AssistantPoster(title: AssistantCatalog.Title, width: Dp, onClick: () -> Unit, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(8.dp)
    Column(
        modifier
            .width(width)
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        AsyncImage(
            model = title.posterPath.takeIf { it.isNotBlank() }?.let { POSTER_URL + it },
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(shape)
                .background(Color.White.copy(alpha = 0.08f))
                .border(2.dp, if (focused) Color.White else Color.Transparent, shape),
        )
        Text(title.title, style = ArflixTypography.caption.copy(fontSize = 11.sp), color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            listOfNotNull(title.year.takeIf { it > 0 }?.toString(), title.rating.takeIf { it.isNotBlank() }?.let { "★ $it" }).joinToString(" "),
            style = ArflixTypography.caption.copy(fontSize = 11.sp),
            color = TextSecondary,
            maxLines = 1,
        )
        if (title.why.isNotBlank()) Text(
            title.why,
            style = ArflixTypography.caption.copy(fontSize = 11.sp, lineHeight = 14.sp),
            color = TextSecondary,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** What can be done with a programme from the guide. */
private class AssistantProgrammeActions(val viewModel: AssistantViewModel)

@Composable
private fun AssistantProgrammesCard(
    programmes: List<AssistantProgramme>,
    newest: Boolean,
    actions: AssistantProgrammeActions,
    links: AssistantLinks,
) {
    val reminded by actions.viewModel.remindedIds.collectAsState()
    val now = System.currentTimeMillis()
    AssistantCard(focusable = false) {
        programmes.forEach { programme ->
            val live = programme.program.isLive(now)
            val watch = { actions.viewModel.watch(programme); links.openLiveTv() }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 6.dp)) {
                Text(programme.program.title, style = ArflixTypography.cardTitle, color = TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(programmeTime(programme.program) + " · " + programme.channelName, style = ArflixTypography.caption, color = TextSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val first = Modifier.assistantResult(programmeKey(programme), newest)
                    if (live) AssistantButton(stringResource(R.string.calendar_tv_watch), watch, first) else {
                        val on = programme.reminderIds().any { it in reminded }
                        AssistantButton(
                            text = stringResource(if (on) R.string.calendar_tv_reminder_on else R.string.calendar_tv_remind),
                            onClick = { actions.viewModel.toggleReminder(programme) },
                            modifier = first,
                            icon = if (on) Icons.Default.NotificationsActive else Icons.Default.NotificationsNone,
                        )
                        AssistantButton(stringResource(R.string.calendar_tv_open_channel), watch)
                    }
                }
            }
        }
    }
}

/** "20:30 - 22:10", with the day in front when it is not today. */
@Composable
private fun programmeTime(program: IptvProgram): String {
    val context = LocalContext.current
    val today = DateUtils.isToday(program.startUtcMillis)
    val flags = DateUtils.FORMAT_SHOW_TIME or if (today) 0 else DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_WEEKDAY
    return DateUtils.formatDateRange(context, program.startUtcMillis, program.endUtcMillis, flags)
}

@Composable
private fun AssistantChangesCard(proposal: AssistantProposal) {
    AssistantCard {
        proposal.changes.forEach { change ->
            Text("• " + describe(change, proposal), style = ArflixTypography.body, color = TextPrimary)
        }
    }
}

/** A block of the answer. On a TV it takes focus when nothing in it does, so Up reaches the part that has scrolled away. */
@Composable
private fun AssistantCard(focusable: Boolean = true, content: @Composable () -> Unit) {
    val touch = LocalDeviceType.current.isTouchDevice()
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color.White.copy(alpha = 0.05f), shape)
            .border(1.dp, Color.White.copy(alpha = if (focused) 0.7f else 0.08f), shape)
            .then(if (touch || !focusable) Modifier else Modifier.onFocusChanged { focused = it.isFocused }.focusable())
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

/**
 * [reach] is for a button alone on its row: on a TV the remote finds it from anywhere above or below
 * that space, where it would otherwise pass a small button at the side. The button looks the same.
 */
@Composable
internal fun AssistantButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    icon: ImageVector? = null,
    reach: Modifier? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val background = when {
        focused -> Color.White
        primary && LocalDeviceType.current.isTouchDevice() -> resolveAccentColor(Pink)
        else -> Color.White.copy(alpha = if (primary) 0.2f else 0.08f)
    }
    val content = if (background.alpha == 1f) contrastingContentColor(background) else TextPrimary
    val shape = RoundedCornerShape(12.dp)
    val button: @Composable (Modifier, Modifier) -> Unit = { outer, press ->
        Row(
            modifier = outer
                .clip(shape)
                .background(background, shape)
                .then(press)
                .heightIn(min = 44.dp)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(18.dp))
            Text(text, style = ArflixTypography.body, color = content, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
    if (reach == null || LocalDeviceType.current.isTouchDevice()) {
        button(modifier, Modifier.onFocusChanged { focused = it.isFocused }.clickable(onClick = onClick))
    } else Box(
        reach.then(modifier)
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = null, indication = null, onClick = onClick),
    ) { button(Modifier, Modifier) }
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
        "setting_set" -> proposal.setting(change.targets.first())?.value.orEmpty().let { before ->
            if (before.isBlank()) stringResource(R.string.assistant_change_setting_to, names, change.name)
            else stringResource(R.string.assistant_change_setting, names, before, change.name)
        }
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
