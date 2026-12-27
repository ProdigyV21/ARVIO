package com.arflix.tv.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arflix.tv.R
import com.arflix.tv.ui.components.setup.SetupField
import com.arflix.tv.ui.components.setup.SetupInputs
import com.arflix.tv.ui.components.setup.SetupMove
import com.arflix.tv.ui.components.setup.SetupSwitch
import com.arflix.tv.ui.components.setup.SetupTextInput
import com.arflix.tv.ui.skin.resolveAccentColor
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.BackgroundDark
import com.arflix.tv.ui.theme.InterHeadingFontFamily
import com.arflix.tv.ui.theme.Pink
import com.arflix.tv.ui.theme.TextPrimary
import com.arflix.tv.ui.theme.TextSecondary
import kotlinx.coroutines.delay
import java.text.Normalizer
import java.util.Locale

/** A setting as "Find a setting" shows it. */
internal data class FindableSetting(
    val id: String,
    val title: String,
    /** The page it stands on, such as "Playback". */
    val where: String,
    val value: String = "",
    /** On or off, for a switch. */
    val checked: Boolean? = null,
    val about: String = "",
    /** Other names people use for it. */
    val alsoCalled: String = "",
)

private val WORD_BREAK = Regex("[^\\p{L}\\p{N}]+")
private val ACCENTS = Regex("\\p{Mn}+")

private fun wordsOf(text: String): List<String> =
    ACCENTS.replace(Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD), "")
        .replace('ı', 'i')
        .split(WORD_BREAK)
        .filter { it.isNotEmpty() }

/** Chinese is written without spaces, so there a word is looked for anywhere. */
private fun writtenWithoutSpaces(word: String) = word.any { it.code in 0x2E80..0x9FFF }

/** The settings that fit every word of [query], the best first; a word may still be half typed. */
internal fun findSettings(query: String, settings: List<FindableSetting>, limit: Int = 30): List<FindableSetting> {
    val wanted = wordsOf(query)
    if (wanted.isEmpty()) return emptyList()
    return settings.mapNotNull { setting ->
        val title = wordsOf(setting.title)
        val names = wordsOf(setting.alsoCalled)
        val rest = wordsOf(setting.about) + wordsOf(setting.where)
        val scores = wanted.map { word ->
            when {
                title.firstOrNull()?.startsWith(word) == true -> 5
                title.any { it.startsWith(word) } -> 4
                names.any { it.startsWith(word) } -> 3
                title.any { word.length > 2 && word in it || writtenWithoutSpaces(word) && word in it } -> 2
                rest.any { it.startsWith(word) || writtenWithoutSpaces(word) && word in it } -> 1
                else -> 0
            }
        }
        if (0 in scores) null else setting to scores.sum()
    }.sortedByDescending { it.second }.take(limit).map { it.first }
}

/**
 * Finds a setting by typing. [results] fit [query]; while nothing is typed they are the settings
 * people look for most. With a remote the search field is place 0 and the results follow it.
 */
@Composable
internal fun FindSettingPanel(
    query: String,
    results: List<FindableSetting>,
    inputs: SetupInputs,
    touch: Boolean,
    /** False while a list of values lies on top. */
    hasFocus: Boolean,
    onQuery: (String) -> Unit,
    onOpen: (FindableSetting) -> Unit,
    onDismiss: () -> Unit,
) {
    var focused by remember { mutableIntStateOf(0) }
    val safeFocused = focused.coerceIn(0, results.size)
    val root = remember { FocusRequester() }
    val typing = inputs.editing != null
    LaunchedEffect(typing, hasFocus) { if (!typing && hasFocus) root.requestFocus() }
    LaunchedEffect(Unit) {
        // The keyboard only comes once the window is really there.
        delay(250)
        inputs.edit(FIELD)
    }
    // Other results: the best one is the first again.
    LaunchedEffect(query) { if (focused > 1) focused = 1 }
    val list = rememberLazyListState()
    LaunchedEffect(safeFocused, results) {
        if (touch || safeFocused == 0) return@LaunchedEffect
        val info = list.layoutInfo
        // The heading is the first thing in the list, so a result has the same number as its place.
        val row = info.visibleItemsInfo.firstOrNull { it.index == safeFocused }
        if (row == null || row.offset < info.viewportStartOffset || row.offset + row.size > info.viewportEndOffset) {
            list.animateScrollToItem(safeFocused, centeredScrollOffset(info.viewportEndOffset - info.viewportStartOffset, row?.size ?: 0))
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BackgroundDark)
            .focusRequester(root)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (inputs.editing != null) return@onPreviewKeyEvent false
                if (isRepeatedSettingsSelect(event)) return@onPreviewKeyEvent true
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionUp -> { focused = (safeFocused - 1).coerceAtLeast(0); true }
                    Key.DirectionDown -> { focused = (safeFocused + 1).coerceAtMost(results.size); true }
                    Key.DirectionLeft, Key.DirectionRight -> true
                    Key.Enter, Key.DirectionCenter, Key.NumPadEnter -> {
                        if (safeFocused == 0) inputs.edit(FIELD) else onOpen(results[safeFocused - 1])
                        true
                    }
                    else -> false
                }
            },
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = if (touch) 640.dp else 620.dp)
                .fillMaxSize()
                .then(if (touch) Modifier.systemBarsPadding().imePadding().padding(horizontal = 16.dp) else Modifier.padding(top = 34.dp)),
        ) {
            if (!touch) {
                Text(
                    stringResource(R.string.find_setting),
                    style = ArflixTypography.sectionTitle.copy(fontFamily = InterHeadingFontFamily, fontSize = 24.sp, letterSpacing = (-0.2).sp),
                    color = TextPrimary,
                )
                Spacer(Modifier.size(12.dp))
            }
            SearchField(query, inputs, touch, focused = !touch && !typing && safeFocused == 0, onQuery = onQuery, onDismiss = onDismiss) {
                inputs.close()
                if (results.isNotEmpty()) focused = 1
            }
            if (results.isEmpty()) {
                Column(Modifier.padding(start = 4.dp, top = 26.dp)) {
                    Text(stringResource(R.string.find_setting_none, query.trim()), style = ArflixTypography.cardTitle.copy(fontSize = 16.sp), color = TextPrimary)
                    Spacer(Modifier.size(4.dp))
                    Text(stringResource(R.string.find_setting_none_about), style = ArflixTypography.body.copy(fontSize = 14.sp), color = TextSecondary)
                }
                return@Column
            }
            LazyColumn(state = list, modifier = Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(top = 14.dp, bottom = 28.dp)) {
                item(contentType = "heading") {
                    if (query.isBlank()) Text(
                        stringResource(R.string.find_setting_often),
                        style = ArflixTypography.caption.copy(fontSize = 13.sp, letterSpacing = 0.sp),
                        color = TextSecondary,
                        modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
                    )
                }
                itemsIndexed(results, key = { _, setting -> setting.id }, contentType = { _, _ -> "setting" }) { index, setting ->
                    FoundSetting(setting, lit = !touch && !typing && safeFocused == index + 1, touch, first = index == 0, last = index == results.lastIndex) { onOpen(setting) }
                }
            }
        }
    }
}

@Composable
private fun SearchField(
    query: String,
    inputs: SetupInputs,
    touch: Boolean,
    focused: Boolean,
    onQuery: (String) -> Unit,
    onDismiss: () -> Unit,
    onDone: () -> Unit,
) {
    val shape = RoundedCornerShape(if (touch) 26.dp else 12.dp)
    val lit = focused || inputs.editing != null
    val accent = resolveAccentColor(fallback = Pink)
    Row(
        modifier = Modifier
            .padding(top = if (touch) 8.dp else 0.dp)
            .fillMaxWidth()
            .background(Color.White.copy(alpha = 0.07f), shape)
            .border(if (lit && !touch) 2.dp else 1.dp, if (lit && !touch) accent else Color.White.copy(alpha = 0.14f), shape)
            .clickable(remember { MutableInteractionSource() }, indication = null) { inputs.edit(FIELD) }
            .heightIn(min = if (touch) 52.dp else 46.dp)
            .padding(horizontal = if (touch) 6.dp else 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (touch) {
            Icon(
                Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), tint = TextPrimary,
                modifier = Modifier.clickable(role = Role.Button, onClick = onDismiss).padding(10.dp).size(24.dp),
            )
            Spacer(Modifier.width(4.dp))
        } else {
            Icon(Icons.Default.Search, null, tint = TextSecondary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(12.dp))
        }
        val field = SetupField(
            id = FIELD,
            label = stringResource(R.string.find_setting),
            value = query,
            hint = stringResource(if (touch) R.string.find_setting else R.string.find_setting_hint),
            onChange = onQuery,
        )
        SetupTextInput(field, inputs, isLast = true, onLeave = { if (it != SetupMove.UP) onDone() }, modifier = Modifier.weight(1f))
        if (touch && query.isNotEmpty()) {
            Icon(
                Icons.Default.Close, stringResource(R.string.find_setting_clear), tint = TextSecondary,
                modifier = Modifier.clickable(role = Role.Button) { onQuery("") }.padding(12.dp).size(20.dp),
            )
        }
    }
}

@Composable
private fun FoundSetting(setting: FindableSetting, lit: Boolean, touch: Boolean, first: Boolean, last: Boolean, onClick: () -> Unit) {
    val round = 14.dp
    val shape = RoundedCornerShape(
        topStart = if (first) round else 0.dp, topEnd = if (first) round else 0.dp,
        bottomStart = if (last) round else 0.dp, bottomEnd = if (last) round else 0.dp,
    )
    val press = if (setting.checked != null) Modifier.toggleable(setting.checked, role = Role.Switch) { onClick() } else Modifier.clickable(role = Role.Button, onClick = onClick)
    Column(Modifier.background(Color.White.copy(alpha = 0.05f), shape)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .choiceSurface(lit)
                .then(press)
                .heightIn(min = if (touch) 58.dp else 50.dp)
                .padding(horizontal = 16.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(setting.title, style = ArflixTypography.cardTitle.copy(fontSize = 15.sp), color = TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(setting.where, style = ArflixTypography.caption.copy(fontSize = 12.sp, letterSpacing = 0.sp), color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(12.dp))
            if (setting.checked != null) {
                SetupSwitch(setting.checked)
            } else {
                Text(
                    setting.value,
                    style = ArflixTypography.body.copy(fontSize = 13.sp),
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = if (touch) 130.dp else 220.dp),
                )
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = TextSecondary, modifier = Modifier.padding(start = 4.dp).size(20.dp))
            }
        }
        if (!last) Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).background(Color.White.copy(alpha = 0.06f)).size(1.dp))
    }
}

private const val FIELD = "find"
