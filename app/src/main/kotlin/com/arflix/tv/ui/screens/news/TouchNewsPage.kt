package com.arflix.tv.ui.screens.news

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.outlined.Newspaper
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.arflix.tv.R
import com.arflix.tv.data.news.NewsStory
import com.arflix.tv.ui.components.LocalBottomBarInset
import com.arflix.tv.ui.screens.music.TvChoice
import com.arflix.tv.ui.theme.InterHeadingFontFamily

/* The News page on phones and tablets: one row of topics, a large first story and a compact list. */

private val ChipsHeight = 52.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TouchNewsPage(state: NewsUiState, actions: NewsPageActions) {
    var sectionId by rememberSaveable { mutableStateOf(NewsSection.TOP) }
    val sections = state.visibleSections
    val section = sections.firstOrNull { it.id == sectionId } ?: sections.firstOrNull() ?: return
    LaunchedEffect(section.id, state.sourceId) { actions.loadFrom(section.id) }
    val lists = remember(state.sourceId) { HashMap<String, LazyListState>() }
    val list = lists.getOrPut(section.id) { LazyListState() }
    var pulled by remember { mutableStateOf(false) }
    if (pulled && !section.isLoading) LaunchedEffect(Unit) { pulled = false }
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    val pull = rememberPullToRefreshState()
    val refreshing = pulled && section.isLoading
    PullToRefreshBox(
        isRefreshing = refreshing, onRefresh = { pulled = true; actions.refresh() }, modifier = Modifier.fillMaxSize(), state = pull,
        indicator = { PullToRefreshDefaults.Indicator(pull, refreshing, Modifier.align(Alignment.TopCenter).padding(top = top + ChipsHeight)) },
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth >= 720.dp
            val leadHeight = if (wide) minOf(maxHeight * 0.62f, 440.dp) else minOf(maxHeight * 0.46f, 420.dp)
            TouchStories(state, section, list, wide, leadHeight, actions)
            // Over the first story the topics float; over the list they get a ground to stand on.
            val onList by remember(list) { derivedStateOf { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 200 } }
            Box(Modifier.fillMaxWidth().background(if (onList) Brush.verticalGradient(0.86f to Color.Black, 1f to Color.Transparent) else Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent)))
                .padding(top = top, bottom = 8.dp)) {
                TouchTopics(state, sections, section.id, actions) { sectionId = it }
            }
        }
    }
}

@Composable
private fun TouchTopics(state: NewsUiState, sections: List<NewsSection>, selected: String, actions: NewsPageActions, onSelect: (String) -> Unit) {
    val context = LocalContext.current
    val sourcesTitle = stringResource(R.string.news_sources_section)
    LazyRow(Modifier.fillMaxWidth().height(ChipsHeight).testTag("news-topic-row"), contentPadding = PaddingValues(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        item(key = "menu") {
            NewsChip(null, Icons.Outlined.Tune, selected = false, description = sourcesTitle) {
                actions.menu(sourcesTitle, buildList {
                    add(TvChoice(context.getString(R.string.news_all_sources), Icons.Filled.Check.takeIf { state.sourceId == null } ?: Icons.Outlined.Newspaper) { actions.showSource(null) })
                    state.selection.providers.forEach { provider ->
                        add(TvChoice(provider.name, Icons.Filled.Check.takeIf { state.sourceId == provider.id } ?: Icons.Outlined.Newspaper) { actions.showSource(provider.id) })
                    }
                    addAll(pageChoices(context, actions))
                })
            }
        }
        state.sourceId?.let { state.provider(it) }?.let { provider ->
            item(key = "source") { NewsChip(provider.name, Icons.Filled.Close, selected = false, description = null) { actions.showSource(null) } }
        }
        items(sections, key = { it.id }) { section ->
            NewsChip(sectionTitle(section), null, selected = section.id == selected, description = null, tag = "news-topic-chip-${section.id}") { onSelect(section.id) }
        }
    }
}

@Composable
private fun NewsChip(label: String?, icon: ImageVector?, selected: Boolean, description: String?, tag: String = "", onClick: () -> Unit) {
    val content = if (selected) Color.Black else Color.White
    Row(
        Modifier.height(36.dp).widthIn(min = 40.dp).clip(CircleShape).background(if (selected) Color.White else Color(0xE61C1C1E))
            .clickable(onClick = onClick).padding(horizontal = if (label == null) 10.dp else 15.dp).testTag(tag),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
    ) {
        if (label != null) Text(label, color = content, fontSize = 14.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1)
        if (icon != null) Icon(icon, description, tint = content, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun TouchStories(
    state: NewsUiState,
    section: NewsSection,
    list: LazyListState,
    wide: Boolean,
    leadHeight: Dp,
    actions: NewsPageActions,
) {
    val lead = section.stories.firstOrNull()
    val rest = remember(section.stories, wide) { section.stories.drop(1).chunked(if (wide) 2 else 1) }
    val side = if (wide) 24.dp else 14.dp
    LaunchedEffect(lead?.link) { if (lead != null) actions.onStoryFocused(lead, section.id) }
    LazyColumn(Modifier.fillMaxSize().testTag("news-list"), state = list, contentPadding = PaddingValues(bottom = LocalBottomBarInset.current + 20.dp)) {
        if (lead == null) {
            if (section.loadedAt == 0L) item("waiting") { TouchWaiting(leadHeight, side) }
        } else {
            item("lead-" + lead.link, contentType = "lead") { TouchLead(state, section, lead, leadHeight, side, actions) }
            if (state.failedProviders.isNotEmpty()) item("failed") {
                Text(stringResource(R.string.news_load_failed, state.failedProviders.joinToString(", ")), color = Color(0xFFFF8A80), fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = side, vertical = 6.dp))
            }
            items(rest, key = { it.first().link }, contentType = { "stories" }) { pair ->
                Row(Modifier.fillMaxWidth().padding(horizontal = side, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                    pair.forEach { story -> TouchStory(state, section, story, actions, Modifier.weight(1f)) }
                    if (wide && pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun TouchWaiting(leadHeight: Dp, side: Dp) {
    val grey = Color.White.copy(alpha = 0.07f)
    Column {
        Box(Modifier.fillMaxWidth().height(leadHeight).background(Brush.verticalGradient(listOf(grey, Color.Transparent))))
        repeat(4) {
            Row(Modifier.fillMaxWidth().padding(horizontal = side, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Column(Modifier.weight(1f)) {
                    Box(Modifier.size(90.dp, 12.dp).clip(RoundedCornerShape(4.dp)).background(grey))
                    Box(Modifier.padding(top = 10.dp).fillMaxWidth().height(16.dp).clip(RoundedCornerShape(4.dp)).background(grey))
                }
                Box(Modifier.size(116.dp, 84.dp).clip(RoundedCornerShape(8.dp)).background(grey))
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Modifier.storyClicks(state: NewsUiState, section: NewsSection, story: NewsStory, actions: NewsPageActions): Modifier {
    val context = LocalContext.current
    return combinedClickable(
        onLongClick = { actions.menu(story.article.title, storyChoices(context, state, story, actions)) },
        onClick = { actions.openStory(story, section.id) },
    ).testTag("news-row")
}

@Composable
private fun TouchLead(state: NewsUiState, section: NewsSection, story: NewsStory, height: Dp, side: Dp, actions: NewsPageActions) {
    val article = story.article
    val read = state.isRead(story)
    Box(Modifier.fillMaxWidth().height(height).storyClicks(state, section, story, actions)) {
        NewsPicture(article, state.pictureOf(article), state.provider(article.providerId)?.name, Modifier.fillMaxSize().drawWithContent {
            drawContent()
            drawRect(Brush.verticalGradient(0.35f to Color.Transparent, 0.72f to Color.Black.copy(alpha = 0.72f), 1f to Color.Black))
        }, nameSize = 26.sp, onNeedPicture = actions.needPicture)
        Column(Modifier.align(Alignment.BottomStart).padding(start = side, end = side, bottom = 12.dp).alpha(if (read) 0.6f else 1f)) {
            Text(listOfNotNull(articleMeta(state, article).ifBlank { null }, alsoAt(state, story)).joinToString(" · "), color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(article.title, color = Color.White, fontSize = 24.sp, lineHeight = 30.sp, fontFamily = InterHeadingFontFamily, fontWeight = FontWeight.Bold,
                maxLines = 3, overflow = TextOverflow.Ellipsis, style = ContentDirection, modifier = Modifier.padding(top = 4.dp).widthIn(max = 640.dp).fillMaxWidth())
            state.titles[article.link]?.let { title ->
                NewsTitlePill(title, Modifier.padding(top = 10.dp).clip(RoundedCornerShape(50)).clickable { actions.openTitle(title) })
            }
        }
    }
}

@Composable
private fun TouchStory(state: NewsUiState, section: NewsSection, story: NewsStory, actions: NewsPageActions, modifier: Modifier) {
    val article = story.article
    val dim = if (state.isRead(story)) 0.5f else 1f
    Row(modifier.clip(RoundedCornerShape(8.dp)).storyClicks(state, section, story, actions).alpha(dim),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(Modifier.weight(1f)) {
            Text(listOfNotNull(articleMeta(state, article).ifBlank { null }, sourceCountTag(story)).joinToString(" · "), color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(article.title, color = Color.White, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 3, overflow = TextOverflow.Ellipsis, style = ContentDirection, modifier = Modifier.fillMaxWidth().padding(top = 3.dp))
            state.titles[article.link]?.let { title ->
                Row(Modifier.padding(top = 5.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Icon(Icons.Filled.Movie, null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(14.dp))
                    Text(titleLinkText(title), color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        NewsPicture(article, state.pictureOf(article), state.provider(article.providerId)?.name, Modifier.size(116.dp, 84.dp).clip(RoundedCornerShape(8.dp)),
            nameSize = 13.sp, onNeedPicture = actions.needPicture)
    }
}
