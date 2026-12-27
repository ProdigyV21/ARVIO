package com.arflix.tv.ui.screens.news

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arflix.tv.ui.theme.MotionDialog as Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import com.arflix.tv.R
import com.arflix.tv.data.news.NewsProvider
import com.arflix.tv.data.news.NewsProviders
import com.arflix.tv.data.news.NewsSourceSelection
import com.arflix.tv.data.news.NewsTopic
import com.arflix.tv.ui.components.TextInputModal
import com.arflix.tv.ui.screens.watchlist.OledControl
import com.arflix.tv.ui.skin.resolveAccentColor
import kotlinx.coroutines.delay

/** The two pickers under Settings → News. */
enum class NewsSettingsDialog { TOPICS, SOURCES }

/** Shows [open] (or nothing) and the "add RSS feed" text entry that the sources picker leads to. */
@Composable
fun NewsSettingsDialogHost(open: NewsSettingsDialog?, viewModel: NewsSettingsViewModel, onClose: () -> Unit) {
    val selection by viewModel.selection.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    var addingFeed by rememberSaveable { mutableStateOf(false) }

    when {
        addingFeed -> Dialog(onDismissRequest = { addingFeed = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Box(Modifier.fillMaxSize()) {
                TextInputModal(
                    isVisible = true,
                    title = stringResource(R.string.news_add_feed),
                    hint = stringResource(R.string.news_add_feed_hint),
                    onConfirm = { url ->
                        addingFeed = false
                        if (url.isNotBlank()) viewModel.addCustomProvider(url)
                    },
                    onCancel = { addingFeed = false },
                )
            }
        }
        open == NewsSettingsDialog.TOPICS -> NewsTopicsDialog(selection.topics, viewModel::toggleTopic, onClose)
        open == NewsSettingsDialog.SOURCES -> NewsSourcesDialog(
            selection = selection,
            isProbing = state.isProbingFeed,
            feedError = state.customFeedError,
            onToggle = viewModel::toggleProvider,
            onRemove = viewModel::removeCustomProvider,
            onAddFeed = { viewModel.dismissCustomFeedError(); addingFeed = true },
            onDismiss = { viewModel.dismissCustomFeedError(); onClose() },
        )
    }
}

/** Row value for the Topics setting: "All topics" or the chosen ones. */
@Composable
fun newsTopicsSummary(selection: NewsSourceSelection): String =
    if (selection.topics.isEmpty()) stringResource(R.string.news_topic_all)
    else selection.topics.map { topicLabel(it) }.joinToString(", ")

/** Row value for the Sources setting: the followed providers, in tab order. */
@Composable
fun newsSourcesSummary(selection: NewsSourceSelection): String =
    selection.providers.joinToString(", ") { it.name }.ifEmpty { stringResource(R.string.news_no_sources) }

@Composable
internal fun topicLabel(topic: NewsTopic): String = stringResource(when (topic) {
    NewsTopic.FILM -> R.string.news_topic_film
    NewsTopic.WORLD -> R.string.news_topic_world
    NewsTopic.NATIONAL -> R.string.news_topic_national
    NewsTopic.CLIMATE -> R.string.news_topic_climate
    NewsTopic.GAMING -> R.string.news_topic_gaming
    NewsTopic.POLITICS -> R.string.news_topic_politics
    NewsTopic.BUSINESS -> R.string.news_topic_business
    NewsTopic.TECH -> R.string.news_topic_tech
    NewsTopic.SPORTS -> R.string.news_topic_sports
    NewsTopic.HEALTH -> R.string.news_topic_health
    NewsTopic.SCIENCE -> R.string.news_topic_science
    NewsTopic.ENTERTAINMENT -> R.string.news_topic_entertainment
})

@Composable
private fun NewsDialogFrame(title: String, description: String, testTag: String, fillHeight: Boolean,
                            content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Column(Modifier.widthIn(max = 620.dp).fillMaxWidth(0.92f)
        .then(if (fillHeight) Modifier.fillMaxHeight(0.9f) else Modifier)
        .clip(RoundedCornerShape(16.dp)).background(Color(0xFF141414)).padding(22.dp)
        .testTag(testTag)) {
        Text(title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text(description, color = Color.LightGray, fontSize = 13.sp)
        Spacer(Modifier.height(14.dp))
        content()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NewsTopicsDialog(topics: List<NewsTopic>, onToggleTopic: (NewsTopic?) -> Unit, onDismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(80); runCatching { first.requestFocus() } }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        NewsDialogFrame(stringResource(R.string.news_topics_section), stringResource(R.string.news_topics_desc),
            "news-topics-dialog", fillHeight = false) {
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OledControl(stringResource(R.string.news_topic_all), selected = topics.isEmpty(),
                    modifier = Modifier.focusRequester(first).testTag("news-topic-all"), onClick = { onToggleTopic(null) })
                NewsTopic.entries.forEach { topic ->
                    OledControl(topicLabel(topic), selected = topic in topics,
                        trailingIcon = if (topic in topics) Icons.Outlined.Check else null,
                        modifier = Modifier.testTag("news-topic-${topic.id}"), onClick = { onToggleTopic(topic) })
                }
            }
            Spacer(Modifier.height(18.dp))
            OledControl(stringResource(R.string.news_done), selected = true, onClick = onDismiss)
        }
    }
}

/** Filter of the sources picker: the followed ones, every preset, or one country's. */
private sealed interface SourceFilter {
    data object Selected : SourceFilter
    data object All : SourceFilter
    data class Country(val code: String) : SourceFilter
}

/** Flag and name of a preset's country; international outlets get a globe. */
@Composable
internal fun countryLabel(code: String): String {
    if (code == NewsProviders.INTERNATIONAL) return "\uD83C\uDF10 " + stringResource(R.string.news_country_international)
    val flag = code.uppercase().takeIf { it.length == 2 && it.all { c -> c in 'A'..'Z' } }
        ?.map { c -> String(Character.toChars(0x1F1E6 + (c - 'A'))) }?.joinToString("")
    val name = java.util.Locale("", code).displayCountry.ifBlank { code }
    return listOfNotNull(flag, name).joinToString(" ")
}

@Composable
private fun NewsSourcesDialog(
    selection: NewsSourceSelection,
    isProbing: Boolean,
    feedError: Boolean,
    onToggle: (String) -> Unit,
    onRemove: (String) -> Unit,
    onAddFeed: () -> Unit,
    onDismiss: () -> Unit,
) {
    val firstChip = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(80); runCatching { firstChip.requestFocus() } }
    val deviceCountry = remember { java.util.Locale.getDefault().country.uppercase() }
    // The device's own country first, then international outlets, the countries already followed, and the rest by name.
    val countries = remember(deviceCountry) {
        val followed = selection.providers.mapTo(LinkedHashSet()) { it.country }
        val all = NewsProviders.countries
        val rest = all.filter { it != deviceCountry && it != NewsProviders.INTERNATIONAL }
            .sortedBy { java.util.Locale("", it).displayCountry }.sortedByDescending { it in followed }
        listOfNotNull(deviceCountry.takeIf { it in all }, NewsProviders.INTERNATIONAL) + rest
    }
    var filter by remember {
        mutableStateOf<SourceFilter>(if (deviceCountry in NewsProviders.countries) SourceFilter.Country(deviceCountry) else SourceFilter.All)
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        NewsDialogFrame(stringResource(R.string.news_sources_section), stringResource(R.string.news_sources_desc),
            "news-sources-dialog", fillHeight = true) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OledControl(stringResource(R.string.news_sources_selected, selection.selectedIds.size), compact = true,
                    selected = filter == SourceFilter.Selected,
                    modifier = Modifier.focusRequester(firstChip).testTag("news-sources-filter-selected"),
                    onClick = { filter = SourceFilter.Selected })
                OledControl(stringResource(R.string.news_sources_all_countries), compact = true, selected = filter == SourceFilter.All,
                    modifier = Modifier.testTag("news-sources-filter-all"), onClick = { filter = SourceFilter.All })
                countries.forEach { code ->
                    OledControl(countryLabel(code), compact = true, selected = filter == SourceFilter.Country(code),
                        modifier = Modifier.testTag("news-sources-filter-$code"), onClick = { filter = SourceFilter.Country(code) })
                }
            }
            // A source that is switched off stays in the list, so that the cursor keeps its place.
            val followedBefore = remember(filter) { selection.providers }
            val rows: List<Any> = when (val f = filter) {
                SourceFilter.Selected -> followedBefore.filter { !it.isCustom || it.id in selection.selectedIds } +
                    selection.providers.filter { now -> followedBefore.none { it.id == now.id } }
                is SourceFilter.Country -> NewsProviders.presets.filter { it.country == f.code }
                SourceFilter.All -> buildList {
                    countries.forEach { code ->
                        add(code)
                        addAll(NewsProviders.presets.filter { it.country == code })
                    }
                    if (selection.customProviders.isNotEmpty()) {
                        add(CUSTOM_HEADER)
                        addAll(selection.customProviders)
                    }
                }
            }
            LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (rows.isEmpty()) item("empty") {
                    Text(stringResource(R.string.news_no_sources), color = Color.White.copy(alpha = 0.6f), fontSize = 14.sp,
                        modifier = Modifier.padding(12.dp))
                }
                itemsIndexed(rows, key = { _, row -> if (row is NewsProvider) row.id else "header-$row" }) { _, row ->
                    when (row) {
                        is NewsProvider -> {
                            val position = selection.selectedIds.indexOf(row.id).takeIf { it >= 0 }?.plus(1)
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                NewsSourceRow(row, position, Modifier.weight(1f)) { onToggle(row.id) }
                                if (row.isCustom) OledControl(stringResource(R.string.news_remove), onClick = { onRemove(row.id) })
                            }
                        }
                        is String -> Text(if (row == CUSTOM_HEADER) stringResource(R.string.news_custom_feed) else countryLabel(row),
                            color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(start = 6.dp, top = 10.dp, bottom = 2.dp))
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            when {
                isProbing -> Text(stringResource(R.string.news_add_feed_checking), color = Color.LightGray, fontSize = 13.sp)
                feedError -> Text(stringResource(R.string.news_add_feed_failed), color = Color(0xFFFF8A80), fontSize = 13.sp)
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OledControl("+ " + stringResource(R.string.news_add_feed), onClick = onAddFeed)
                OledControl(stringResource(R.string.news_done), selected = true, onClick = onDismiss)
            }
        }
    }
}

private const val CUSTOM_HEADER = "custom"

@Composable
private fun NewsSourceRow(provider: NewsProvider, position: Int?, modifier: Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val accent = resolveAccentColor(Color.White)
    Row(modifier.onFocusChanged { focused = it.isFocused }
        .clip(RoundedCornerShape(8.dp))
        .background(if (focused) Color.White.copy(alpha = 0.14f) else Color.Transparent)
        .border(2.dp, if (focused) accent else Color.Transparent, RoundedCornerShape(8.dp))
        .clickable(onClick = onClick)
        .padding(horizontal = 12.dp, vertical = 10.dp)
        .testTag("news-source-${provider.id}"),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(if (position != null) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked, contentDescription = null,
            tint = if (position != null) accent else Color.White.copy(alpha = 0.5f), modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f)) {
            Text(provider.name, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(if (provider.isCustom) stringResource(R.string.news_custom_feed) + " · " + provider.url
                else listOf(countryLabel(provider.country), java.util.Locale.forLanguageTag(provider.language).displayLanguage)
                    .plus(provider.topics.keys.sortedBy { it.ordinal }.take(4).map { topicLabel(it) })
                    .joinToString(" · "),
                color = Color.White.copy(alpha = 0.5f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (position != null) Text("#$position", color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp)
    }
}
