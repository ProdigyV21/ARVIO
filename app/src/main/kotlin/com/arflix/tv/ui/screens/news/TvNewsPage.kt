package com.arflix.tv.ui.screens.news

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.arflix.tv.R
import com.arflix.tv.data.news.NewsArticle
import com.arflix.tv.data.news.NewsStory
import com.arflix.tv.ui.screens.music.RowUnderHero
import com.arflix.tv.ui.screens.music.TvFocusBox
import com.arflix.tv.ui.skin.CardCornerRadius
import com.arflix.tv.ui.theme.InterHeadingFontFamily
import com.arflix.tv.ui.theme.isLightMode
import kotlinx.coroutines.delay

/*
 * The News page on Android TV, built like the video Home: the story the remote is on shows large at
 * the top, and a row for every topic moves under it.
 */

private val Gutter = 36.dp
private val HeroHeight = 196.dp
private val CardWidth = 212.dp
private val CardHeight = 119.dp
/** From the top of a row to its cards. */
private val RowTitleHeight = 48.dp
private val SourcesRowHeight = 110.dp
private const val SOURCES = "sources"
private const val ALL = "all"
private const val PAGE_CHOICES = 3

/** Where the remote is on the page, and how to get it somewhere. Survives a visit to another page. */
@Stable
internal class TvNewsFocus(section: String?, link: String?) {
    var section by mutableStateOf(section)
        private set
    var link by mutableStateOf(link)
        private set

    /** Until the viewer moves, the first story stays under the remote, whichever story that becomes. */
    private var moved = section != null

    /** The page opens at its beginning, menu bar included. */
    val isAtStart: Boolean get() = !moved
    private var rowIndex = 0

    /**
     * Where the cursor is being put. When the thing under the remote goes away, the system gives the
     * focus to whatever comes first on the page; that is not a place the viewer went to.
     */
    private var bound: Pair<String, String>? = null

    val column = LazyListState()
    val cards = HashMap<String, FocusRequester>()
    private val rows = HashMap<String, LazyListState>()

    fun row(section: String) = rows.getOrPut(section) { LazyListState() }

    fun onCard(section: String, link: String, rowIndex: Int = this.rowIndex) {
        if (bound.let { it != null && it != section to link }) return
        this.section = section
        this.link = link
        this.rowIndex = rowIndex
    }

    /** The next [request] goes to this card, whatever gets the focus until then. */
    fun returnTo(section: String, link: String) {
        bound = null
        onCard(section, link)
        bound = section to link
        moved = true
    }

    fun toStart() {
        bound = null
        moved = false
        section = null
        link = null
        rowIndex = 0
    }

    /** An arrow key: from now on the viewer decides where the cursor is. */
    fun onArrow() {
        bound = null
        moved = true
    }

    /** Puts the cursor where it was, or on the nearest thing that is still there. False when that failed. */
    suspend fun request(content: List<TvNewsRow>): Boolean = try { place(content) } finally { bound = null }

    private suspend fun place(content: List<TvNewsRow>): Boolean {
        if (content.isEmpty()) return false
        var index = if (moved) content.indexOfFirst { it.id == section } else 0
        if (index < 0) index = rowIndex.coerceIn(content.indices)
        val row = content[index]
        val card = (if (moved && row.id == section) row.links.indexOf(link) else 0).coerceAtLeast(0)
        val wanted = row.links.getOrNull(card) ?: return false
        bound = row.id to wanted
        val key = cardKey(row.id, wanted)
        toTop(index)
        if (!moved || cards[key] == null) {
            withFrameNanos { }
            row(row.id).scrollToItem(card)
        }
        repeat(60) {
            val target = cards[key]
            if (target != null && runCatching { target.requestFocus() }.isSuccess) {
                // Whatever had the focus in between may have set the page moving to its own row.
                repeat(2) { withFrameNanos { } }
                if (bound == row.id to wanted) toTop(index)
                return true
            }
            withFrameNanos { }
        }
        return false
    }

    /** The row with the cursor is right under the headline. */
    private suspend fun toTop(index: Int) {
        if (column.firstVisibleItemIndex != index || column.firstVisibleItemScrollOffset != 0) column.scrollToItem(index)
    }

    companion object {
        fun cardKey(section: String, link: String) = "$section|$link"
    }
}

/** A row as far as the cursor is concerned. */
internal data class TvNewsRow(val id: String, val links: List<String>)

@Composable
internal fun rememberTvNewsFocus(): TvNewsFocus = rememberSaveable(saver = androidx.compose.runtime.saveable.listSaver(
    save = { listOf(it.section.orEmpty(), it.link.orEmpty()) },
    restore = { (section, link) -> TvNewsFocus(section.ifEmpty { null }, link.ifEmpty { null }) },
)) { TvNewsFocus(null, null) }

internal fun tvNewsRows(state: NewsUiState): List<TvNewsRow> {
    val sections = state.visibleSections
    if (sections.isEmpty()) return emptyList()
    return sections.map { section -> TvNewsRow(section.id, section.stories.map { it.link }.ifEmpty { listOf("") }) } +
        TvNewsRow(SOURCES, listOf(ALL) + state.selection.providers.map { it.id } + List(PAGE_CHOICES) { "page-$it" })
}

/** The story the top of the page is about. */
private fun heroStory(state: NewsUiState, focus: TvNewsFocus): Pair<NewsStory, String>? {
    state.section(focus.section)?.let { section ->
        val story = section.stories.firstOrNull { it.link == focus.link } ?: section.stories.firstOrNull() ?: return null
        return story to section.id
    }
    return state.visibleSections.firstOrNull { it.stories.isNotEmpty() }?.let { it.stories.first() to it.id }
}

/** The picture of the story, at the top right and fading into the black. */
@Composable
internal fun TvNewsBackdrop(state: NewsUiState, focus: TvNewsFocus) {
    val story = heroStory(state, focus)?.first
    val article = story?.article
    val url = article?.let(state::pictureOf)
    val target = article?.let { it to url }
    // While the remote runs along a row the picture waits, so only the card it stops on loads.
    var shown by remember { mutableStateOf(target) }
    LaunchedEffect(target?.first?.link, url) {
        if (shown != null) delay(180)
        shown = target
    }
    val still = isLightMode()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(Modifier.fillMaxSize()) {
        Crossfade(targetState = shown, animationSpec = tween(if (still) 0 else 450), label = "news-hero",
            modifier = Modifier.align(Alignment.TopEnd).width(660.dp).height(372.dp)) { picture ->
            if (picture != null) BackdropPicture(picture.first, picture.second, rtl)
        }
    }
}

@Composable
private fun BackdropPicture(article: NewsArticle, url: String?, rtl: Boolean) {
    val source = remember(article.link, url) { NewsPictureSource(article, url) }
    // A small picture is blurry at this size: then it only sets the mood.
    var small by remember(article.link) { mutableStateOf(false) }
    source.url?.let { model ->
        AsyncImage(
            model = model, contentDescription = null, contentScale = ContentScale.Crop,
            onSuccess = { small = it.result.drawable.intrinsicWidth in 1 until SMALL_PICTURE_PX },
            onError = { source.failed() },
            modifier = Modifier.fillMaxSize()
                .graphicsLayer(alpha = if (small) 0.45f else 0.9f, compositingStrategy = CompositingStrategy.Offscreen)
                .drawWithContent {
                    drawContent()
                    val across = arrayOf(0f to Color.Transparent, 0.22f to Color.Black.copy(alpha = 0.12f), 0.55f to Color.Black.copy(alpha = 0.85f), 0.75f to Color.Black)
                    drawRect(
                        if (rtl) Brush.horizontalGradient(*across, startX = size.width, endX = 0f) else Brush.horizontalGradient(*across),
                        blendMode = BlendMode.DstIn,
                    )
                    // The menu reads on a bright sky, and the rows start on black.
                    drawRect(
                        Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.45f), 0.25f to Color.Black, 0.55f to Color.Black, 1f to Color.Transparent),
                        blendMode = BlendMode.DstIn,
                    )
                },
        )
    }
}

private const val SMALL_PICTURE_PX = 560
private const val LONG_TITLE = 64

@Composable
private fun TvNewsHero(state: NewsUiState, focus: TvNewsFocus, actions: NewsPageActions) {
    val hero = heroStory(state, focus)
    Column(Modifier.fillMaxWidth().height(HeroHeight).padding(horizontal = Gutter).padding(bottom = 6.dp), verticalArrangement = Arrangement.Bottom) {
        val (story, sectionId) = hero ?: return@Column
        val article = story.article
        LaunchedEffect(story.link) {
            delay(400)
            actions.onStoryFocused(story, sectionId)
        }
        val source = state.provider(article.providerId)?.name.orEmpty()
        val rest = listOfNotNull(newsTime(article, short = false), alsoAt(state, story)).joinToString("  ·  ")
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(color = Color.White, fontWeight = FontWeight.Bold)) { append(source) }
                if (source.isNotEmpty() && rest.isNotEmpty()) append("  ·  ")
                append(rest)
            },
            color = Color.White.copy(alpha = 0.75f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 470.dp),
        )
        // A long headline is set smaller, so that all of it fits.
        var long by remember(article.title) { mutableStateOf(article.title.length > LONG_TITLE) }
        Text(
            article.title, color = Color.White, fontSize = if (long) 21.sp else 27.sp, lineHeight = if (long) 26.sp else 33.sp, fontFamily = InterHeadingFontFamily, fontWeight = FontWeight.Bold,
            maxLines = if (long) 3 else 2, overflow = TextOverflow.Ellipsis, onTextLayout = { if (it.hasVisualOverflow) long = true },
            style = ContentDirection, modifier = Modifier.width(470.dp).padding(top = 5.dp).testTag("news-hero-title"),
        )
        if (article.summary.isNotBlank()) Text(
            article.summary, color = Color.White.copy(alpha = 0.72f), fontSize = 14.sp, lineHeight = 20.sp,
            maxLines = 2, overflow = TextOverflow.Ellipsis, style = ContentDirection, modifier = Modifier.width(450.dp).padding(top = 5.dp),
        )
        state.titles[article.link]?.let { NewsTitlePill(it, Modifier.padding(top = 9.dp).testTag("news-hero-pill"), hint = stringResource(R.string.news_hold_ok), size = 12.sp) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TvNewsPage(
    state: NewsUiState,
    actions: NewsPageActions,
    focus: TvNewsFocus,
    onTopRowFocusChanged: (Boolean) -> Unit,
    onMenuBar: () -> Unit,
) {
    val sections = state.visibleSections
    val rowSpec = LocalBringIntoViewSpec.current
    val titlePx = with(LocalDensity.current) { RowTitleHeight.toPx() }
    val pageSpec = remember(titlePx) { RowUnderHero(titlePx) }
    Column(Modifier.fillMaxSize()) {
        TvNewsHero(state, focus, actions)
        CompositionLocalProvider(LocalBringIntoViewSpec provides pageSpec) {
            // Left and Right stay in their row; room under the last one lets it move up to the hero too.
            BoxWithConstraints(Modifier.fillMaxSize().focusProperties {
                onExit = { if (requestedFocusDirection == FocusDirection.Left || requestedFocusDirection == FocusDirection.Right) cancelFocusChange() }
            }.focusGroup()) {
                LazyColumn(Modifier.fillMaxSize().testTag("news-list"), state = focus.column,
                    contentPadding = PaddingValues(bottom = (maxHeight - SourcesRowHeight).coerceAtLeast(48.dp))) {
                    itemsIndexed(sections, key = { _, s -> s.id }, contentType = { _, _ -> "row" }) { index, section ->
                        CompositionLocalProvider(LocalBringIntoViewSpec provides rowSpec) {
                            TvNewsRowFrame(section.id, sectionHeading(state, section), focus, isTop = index == 0, onTopRowFocusChanged, onMenuBar) {
                                TvStoryRow(state, section, index, focus, actions)
                            }
                        }
                    }
                    item(key = SOURCES, contentType = "sources") {
                        CompositionLocalProvider(LocalBringIntoViewSpec provides rowSpec) {
                            TvNewsRowFrame(SOURCES, stringResource(R.string.news_sources_section), focus, isTop = false, onTopRowFocusChanged, onMenuBar) {
                                TvSourcesRow(state, sections.size, focus, actions)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun sectionHeading(state: NewsUiState, section: NewsSection): String {
    val only = state.sourceId?.let { state.provider(it)?.name }
    return listOfNotNull(only, sectionTitle(section)).joinToString(" · ")
}

/** A row with its title; the rows the remote is not in step back a little. */
@Composable
private fun TvNewsRowFrame(
    id: String,
    title: String,
    focus: TvNewsFocus,
    isTop: Boolean,
    onTopRowFocusChanged: (Boolean) -> Unit,
    onMenuBar: () -> Unit,
    content: @Composable () -> Unit,
) {
    val active by remember(id) { derivedStateOf { focus.section == null || focus.section == id } }
    val alpha = animateFloatAsState(if (active) 1f else 0.6f, tween(180), label = "news-row")
    Column(
        Modifier.fillMaxWidth()
            .graphicsLayer { this.alpha = alpha.value; compositingStrategy = CompositingStrategy.ModulateAlpha }
            .then(if (!isTop) Modifier else Modifier
                .onFocusChanged { onTopRowFocusChanged(it.hasFocus) }
                .onPreviewKeyEvent { event ->
                    if (event.key != Key.DirectionUp) return@onPreviewKeyEvent false
                    if (event.type == KeyEventType.KeyDown) onMenuBar()
                    true
                }),
    ) {
        Text(title, color = Color.White, fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = Gutter, end = Gutter, top = 14.dp, bottom = 10.dp))
        content()
    }
}

@Composable
private fun NewsCards(state: LazyListState, content: LazyListScope.() -> Unit) =
    LazyRow(state = state, contentPadding = PaddingValues(start = Gutter, end = Gutter, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), content = content)

@Composable
private fun TvStoryRow(state: NewsUiState, section: NewsSection, rowIndex: Int, focus: TvNewsFocus, actions: NewsPageActions) {
    val context = LocalContext.current
    LaunchedEffect(section.id, section.loadedAt == 0L) { actions.loadFrom(section.id) }
    NewsCards(focus.row(section.id)) {
        if (section.stories.isEmpty()) itemsIndexed(List(5) { it }, key = { _, i -> "wait-$i" }) { i, _ ->
            // The first of them holds the cursor's place until the stories are there.
            if (i == 0) TvFocusBox(
                shape = RoundedCornerShape(CardCornerRadius), modifier = Modifier.size(CardWidth, CardHeight), focusedScale = 1f,
                focusKey = TvNewsFocus.cardKey(section.id, ""), cardFocus = focus.cards, onFocus = { if (it) focus.onCard(section.id, "", rowIndex) }, onClick = {},
            ) { Box(Modifier.fillMaxSize().background(Waiting)) }
            else Box(Modifier.size(CardWidth, CardHeight).clip(RoundedCornerShape(CardCornerRadius)).background(Waiting))
        }
        itemsIndexed(section.stories, key = { _, s -> s.link }) { _, story ->
            TvStoryCard(
                story = story,
                meta = articleMeta(state, story.article),
                sourceName = state.provider(story.article.providerId)?.name,
                pictureUrl = state.pictureOf(story.article),
                tag = sourceCountTag(story),
                read = state.isRead(story),
                focusKey = TvNewsFocus.cardKey(section.id, story.link),
                focus = focus,
                onFocused = { focus.onCard(section.id, story.link, rowIndex) },
                onNeedPicture = actions.needPicture,
                onLongClick = { actions.menu(story.article.title, storyChoices(context, state, story, actions)) },
            ) { actions.openStory(story, section.id) }
        }
    }
    // The cards' text keeps its height while they wait, so that the rows below do not jump.
    if (section.stories.isEmpty()) Spacer(Modifier.height(CardTextHeight))
}

private val Waiting = Color.White.copy(alpha = 0.07f)
private val CardTextHeight = 62.dp

@Composable
private fun TvStoryCard(
    story: NewsStory,
    meta: String,
    sourceName: String?,
    pictureUrl: String?,
    tag: String?,
    read: Boolean,
    focusKey: String,
    focus: TvNewsFocus,
    onFocused: () -> Unit,
    onNeedPicture: (NewsArticle) -> Unit,
    onLongClick: () -> Unit,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val dimmed = read && !focused
    Column(Modifier.width(CardWidth)) {
        TvFocusBox(
            shape = RoundedCornerShape(CardCornerRadius), modifier = Modifier.size(CardWidth, CardHeight), focusedScale = 1.04f,
            focusKey = focusKey, cardFocus = focus.cards, tag = "news-row",
            onFocus = { focused = it; if (it) onFocused() },
            onLongClick = onLongClick, onClick = onClick,
        ) {
            NewsPicture(story.article, pictureUrl, sourceName, Modifier.fillMaxSize().alpha(if (dimmed) 0.45f else 1f), onNeedPicture = onNeedPicture)
            if (tag != null) Text(tag, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.align(Alignment.BottomStart).padding(7.dp).clip(RoundedCornerShape(4.dp)).background(Color.Black.copy(alpha = 0.7f)).padding(horizontal = 6.dp, vertical = 2.dp))
        }
        Column(Modifier.height(CardTextHeight).padding(top = 7.dp)) {
            Text(meta, color = Color.White.copy(alpha = if (dimmed) 0.35f else 0.6f), fontSize = 11.sp, lineHeight = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(story.article.title, color = Color.White.copy(alpha = if (dimmed) 0.45f else 1f), fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 2, overflow = TextOverflow.Ellipsis, style = ContentDirection, modifier = Modifier.fillMaxWidth().padding(top = 2.dp))
        }
    }
}

/** The last row: which source to show, and where to change them. */
@Composable
private fun TvSourcesRow(state: NewsUiState, rowIndex: Int, focus: TvNewsFocus, actions: NewsPageActions) {
    val context = LocalContext.current
    val pages = remember(context, actions) { pageChoices(context, actions) }
    val all = stringResource(R.string.news_all_sources)
    val onTile: (String) -> Unit = { focus.onCard(SOURCES, it, rowIndex) }
    NewsCards(focus.row(SOURCES)) {
        item(key = ALL) { TvSourceTile(all, null, state.sourceId == null, ALL, focus, onTile) { actions.showSource(null) } }
        itemsIndexed(state.selection.providers, key = { _, p -> p.id }) { _, provider ->
            val problem = if (provider.name in state.failedProviders) stringResource(R.string.news_source_down) else null
            TvSourceTile(provider.name, problem, state.sourceId == provider.id, provider.id, focus, onTile) { actions.showSource(provider.id) }
        }
        itemsIndexed(pages, key = { i, _ -> "page-$i" }) { i, choice ->
            TvSourceTile(choice.label, null, false, "page-$i", focus, onTile, choice.icon, choice.onClick)
        }
    }
}

@Composable
private fun TvSourceTile(
    label: String,
    problem: String?,
    selected: Boolean,
    id: String,
    focus: TvNewsFocus,
    onFocused: (String) -> Unit,
    icon: ImageVector? = null,
    onClick: () -> Unit,
) {
    TvFocusBox(
        shape = RoundedCornerShape(CardCornerRadius), modifier = Modifier.height(58.dp).widthIn(min = 128.dp), focusedScale = 1.04f,
        focusKey = TvNewsFocus.cardKey(SOURCES, id), cardFocus = focus.cards, tag = "news-source-$id",
        onFocus = { if (it) onFocused(id) }, onClick = onClick,
    ) {
        Row(Modifier.height(58.dp).widthIn(min = 128.dp).background(Color.White.copy(alpha = if (selected) 0.2f else 0.09f)).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            val shownIcon = icon ?: Icons.Filled.Check.takeIf { selected }
            if (shownIcon != null) Icon(shownIcon, null, tint = Color.White, modifier = Modifier.size(18.dp))
            Column {
                Text(label, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                if (problem != null) Text(problem, color = Color(0xFFFF8A80), fontSize = 11.sp, maxLines = 1)
            }
        }
    }
}
