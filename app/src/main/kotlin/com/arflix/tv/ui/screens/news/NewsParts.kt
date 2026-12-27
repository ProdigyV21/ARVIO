package com.arflix.tv.ui.screens.news

import android.content.Context
import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Newspaper
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.arflix.tv.R
import com.arflix.tv.data.news.NewsArticle
import com.arflix.tv.data.news.NewsStory
import com.arflix.tv.data.news.NewsTitle
import com.arflix.tv.data.news.NewsTitleSource
import com.arflix.tv.ui.screens.music.TvChoice

/* What the News page on TV and the one on phones have in common. */

/** Hebrew and Arabic headlines lay out right-to-left whatever the app language is. */
internal val ContentDirection = TextStyle(textDirection = TextDirection.Content)

internal fun newsTime(article: NewsArticle, short: Boolean): String? = article.publishedAt?.let { at ->
    DateUtils.getRelativeTimeSpanString(at, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS,
        if (short) DateUtils.FORMAT_ABBREV_RELATIVE else 0).toString()
}

/** "NOS · 3 hr. ago" */
internal fun articleMeta(state: NewsUiState, article: NewsArticle): String =
    listOfNotNull(state.provider(article.providerId)?.name, newsTime(article, short = true)).joinToString(" · ")

/** "Also at NU.nl", or null when no other source has the story. */
@Composable
internal fun alsoAt(state: NewsUiState, story: NewsStory): String? {
    val names = story.others.map { it.providerId }.distinct().filter { it != story.article.providerId }.mapNotNull { state.provider(it)?.name }
    return if (names.isEmpty()) null else stringResource(R.string.news_also_at, names.joinToString(", "))
}

@Composable
internal fun titleLinkText(title: NewsTitle): String = when (title.source) {
    NewsTitleSource.WATCHLIST -> stringResource(R.string.news_title_on_watchlist, title.name)
    NewsTitleSource.WATCHING -> stringResource(R.string.news_title_watching, title.name)
    NewsTitleSource.POPULAR -> title.name
}

/** The film or series the story is about, as a small label. */
@Composable
internal fun NewsTitlePill(title: NewsTitle, modifier: Modifier = Modifier, hint: String? = null, size: TextUnit = 13.sp) {
    Row(
        modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.16f)).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Icon(Icons.Filled.Movie, null, tint = Color.White, modifier = Modifier.size(15.dp))
        Text(
            listOfNotNull(hint, titleLinkText(title)).joinToString(" · "), color = Color.White, fontSize = size,
            fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Which address of a story's picture to use: the large one, else the feed's own, else none. */
internal class NewsPictureSource(private val article: NewsArticle, private val large: String?) {
    var url by mutableStateOf(large)
        private set

    fun failed() { url = article.smallImageUrl.takeIf { url == large && large == article.imageUrl } }
}

/**
 * The story's picture, filling the space it is given. The larger version of a feed's picture is a
 * guess at its address, so the feed's own is the fallback; without any the source's name stands in.
 */
@Composable
internal fun NewsPicture(
    article: NewsArticle,
    url: String?,
    sourceName: String?,
    modifier: Modifier = Modifier,
    nameSize: TextUnit = 18.sp,
    onNeedPicture: (NewsArticle) -> Unit,
) {
    LaunchedEffect(article.link) { if (url == null) onNeedPicture(article) }
    val source = remember(article.link, url) { NewsPictureSource(article, url) }
    val shown = source.url
    var loaded by remember(shown) { mutableStateOf(false) }
    Box(modifier.background(tileBrush(article.providerId)), contentAlignment = Alignment.Center) {
        if (!loaded) {
            if (sourceName != null) Text(sourceName, color = Color.White.copy(alpha = 0.55f), fontSize = nameSize, fontWeight = FontWeight.Bold,
                maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(16.dp))
            else Icon(Icons.Outlined.Newspaper, null, tint = Color.White.copy(alpha = 0.4f), modifier = Modifier.size(32.dp))
        }
        if (shown != null) AsyncImage(
            model = shown, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
            onSuccess = { loaded = true }, onError = { source.failed() },
        )
    }
}

private val TileColors = listOf(0xFF26343F, 0xFF3A2C3F, 0xFF2B3B31, 0xFF413326, 0xFF2A2F47, 0xFF422B2B).map { Color(it) }

/** A quiet colour of its own for each source, for stories without a picture. */
private fun tileBrush(providerId: String): Brush {
    val color = TileColors[Math.floorMod(providerId.hashCode(), TileColors.size)]
    return Brush.linearGradient(listOf(color, color.copy(red = color.red * 0.55f, green = color.green * 0.55f, blue = color.blue * 0.55f)))
}

@Composable
internal fun sourceCountTag(story: NewsStory): String? {
    val count = (story.others.map { it.providerId } + story.article.providerId).distinct().size
    return if (count < 2) null else pluralStringResource(R.plurals.news_sources_count, count, count)
}

/** What can be done with a story besides reading it: holding OK on TV, holding a finger on phones. */
internal fun storyChoices(
    context: Context,
    state: NewsUiState,
    story: NewsStory,
    actions: NewsPageActions,
): List<TvChoice> = buildList {
    state.titles[story.link]?.let { title ->
        add(TvChoice(context.getString(R.string.news_open_title, title.name), Icons.Filled.Movie) { actions.openTitle(title) })
    }
    story.others.filter { it.providerId != story.article.providerId }.distinctBy { it.providerId }.forEach { other ->
        state.provider(other.providerId)?.let { add(TvChoice(context.getString(R.string.news_read_at, it.name), Icons.AutoMirrored.Filled.OpenInNew) { actions.openArticle(other) }) }
    }
    if (state.sourceId == null) state.provider(story.article.providerId)?.let {
        add(TvChoice(context.getString(R.string.news_more_from, it.name), Icons.Outlined.Newspaper) { actions.showSource(it.id) })
    } else add(TvChoice(context.getString(R.string.news_all_sources), Icons.Outlined.Public) { actions.showSource(null) })
    addAll(pageChoices(context, actions))
}

/** What can be done with the page as a whole. */
internal fun pageChoices(context: Context, actions: NewsPageActions): List<TvChoice> = listOf(
    TvChoice(context.getString(R.string.news_choose_sources), Icons.Outlined.Tune) { actions.chooseSources() },
    TvChoice(context.getString(R.string.news_choose_topics), Icons.Outlined.CheckCircle) { actions.chooseTopics() },
    TvChoice(context.getString(R.string.news_refresh), Icons.Outlined.Refresh) { actions.refresh() },
)

/** Everything the pages can ask for, so that they need neither the view model nor the navigation. */
internal class NewsPageActions(
    val openStory: (NewsStory, String) -> Unit,
    val openArticle: (NewsArticle) -> Unit,
    val openTitle: (NewsTitle) -> Unit,
    val showSource: (String?) -> Unit,
    val chooseSources: () -> Unit,
    val chooseTopics: () -> Unit,
    val refresh: () -> Unit,
    val needPicture: (NewsArticle) -> Unit,
    val onStoryFocused: (NewsStory, String?) -> Unit,
    val loadFrom: (String) -> Unit,
    /** Opens the menu of a story or of the page. */
    val menu: (String?, List<TvChoice>) -> Unit,
)

@Composable
internal fun sectionTitle(section: NewsSection): String =
    section.topic?.let { topicLabel(it) } ?: stringResource(R.string.news_top_stories)
