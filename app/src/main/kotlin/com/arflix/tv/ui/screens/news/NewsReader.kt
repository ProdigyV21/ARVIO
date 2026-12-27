package com.arflix.tv.ui.screens.news

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.arflix.tv.R
import com.arflix.tv.data.news.ArticleBlock
import com.arflix.tv.data.news.NewsArticle
import com.arflix.tv.data.news.NewsStory
import com.arflix.tv.data.news.NewsTitle
import com.arflix.tv.ui.components.LocalBottomBarInset
import com.arflix.tv.ui.components.QrCodeImage
import com.arflix.tv.ui.focus.mirrorHorizontalForRtl
import com.arflix.tv.ui.screens.watchlist.OledControl
import com.arflix.tv.ui.skin.CardCornerRadius
import com.arflix.tv.ui.skin.resolveAccentColor
import com.arflix.tv.ui.theme.BackgroundElevated
import com.arflix.tv.ui.theme.InterHeadingFontFamily
import com.arflix.tv.ui.theme.isLightMode
import kotlinx.coroutines.launch

/**
 * The story in reader view: the whole article as read from the publisher's page (or the feed, when it
 * carries the full text), and the feed's summary while that loads or when the page gives only a teaser.
 * On TV Left and Right go to the stories beside it, and OK opens the film or series it is about. The
 * original page is always one tap (phone) or one QR scan (TV) away at the end.
 */
@Composable
internal fun NewsReader(
    state: NewsUiState,
    reader: NewsReaderState,
    touch: Boolean,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onOpenTitle: (NewsTitle) -> Unit,
    onNeedPicture: (NewsArticle) -> Unit,
    onClose: () -> Unit,
) {
    val article = reader.article
    BackHandler(onBack = onClose)
    val list = rememberLazyListState()
    LaunchedEffect(article.link) { list.scrollToItem(0) }
    val title = state.titles[article.link]
    // One picture for as long as the story is open: the page's own only when the feed gave none.
    val picture = state.pictureOf(article) ?: reader.full?.imageUrl
    Box(Modifier.fillMaxSize().background(Color.Black).testTag("news-reader")) {
        if (touch) {
            NewsReaderText(state, reader, list, title, picture, touch = true, Modifier.statusBarsPadding(), onNext, onOpenTitle, onNeedPicture)
            // The text fades out under the way back.
            val scrolled by remember(list) { derivedStateOf { list.canScrollBackward } }
            if (scrolled) Box(Modifier.fillMaxWidth().background(Brush.verticalGradient(0.72f to Color.Black, 1f to Color.Transparent)).statusBarsPadding().height(72.dp))
            Box(Modifier.align(Alignment.TopStart).statusBarsPadding().padding(8.dp).size(44.dp)
                .clip(RoundedCornerShape(22.dp)).background(Color.Black.copy(alpha = 0.6f)).clickable(onClick = onClose),
                contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, tint = Color.White)
            }
        } else {
            TvReaderBackdrop(article, picture)
            NewsReaderText(state, reader, list, title, picture, touch = false,
                Modifier.readerKeys(list, onNext, onPrevious) { title?.let(onOpenTitle) }, onNext, onOpenTitle, onNeedPicture)
            reader.next?.let { next ->
                // It is there to choose where to go: at the start of the story and at its end.
                val shown by remember(list) { derivedStateOf { !list.canScrollBackward || !list.canScrollForward } }
                TvNextStory(state, next, shown, onNeedPicture, Modifier.align(Alignment.BottomEnd))
            }
        }
    }
}

/** The remote on the open story. It keeps the cursor to itself: there is nothing to select but the story. */
@Composable
private fun Modifier.readerKeys(list: LazyListState, onNext: () -> Unit, onPrevious: () -> Unit, onOk: () -> Unit): Modifier {
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    val step = with(LocalDensity.current) { 260.dp.toPx() }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    // The OK that opened the story is still down when it appears; only a new press is meant for it.
    var pressed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        repeat(5) {
            if (runCatching { focus.requestFocus() }.isSuccess) return@LaunchedEffect
            withFrameNanos { }
        }
    }
    return this.focusRequester(focus)
        .onPreviewKeyEvent { event ->
            val key = event.key.mirrorHorizontalForRtl(rtl)
            if (key == Key.DirectionCenter || key == Key.Enter || key == Key.NumPadEnter) {
                if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) pressed = true
                if (event.type == KeyEventType.KeyUp && pressed) { pressed = false; onOk() }
                return@onPreviewKeyEvent true
            }
            val delta = when (key) {
                Key.DirectionDown, Key.ChannelDown -> step
                Key.DirectionUp, Key.ChannelUp -> -step
                Key.PageDown -> step * 3
                Key.PageUp -> -step * 3
                Key.DirectionLeft, Key.DirectionRight -> {
                    // A held key would race through the whole row.
                    if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) {
                        if (key == Key.DirectionRight) onNext() else onPrevious()
                    }
                    return@onPreviewKeyEvent true
                }
                else -> return@onPreviewKeyEvent false
            }
            if (event.type == KeyEventType.KeyDown) scope.launch { list.animateScrollBy(delta) }
            true
        }
        .focusable()
}

/** The story's picture, dark and large behind the text. */
@Composable
private fun TvReaderBackdrop(article: NewsArticle, picture: String?) {
    Crossfade(targetState = article to picture, animationSpec = tween(if (isLightMode()) 0 else 350), label = "news-reader-picture", modifier = Modifier.fillMaxSize()) { (shown, url) ->
        val source = remember(shown.link, url) { NewsPictureSource(shown, url) }
        source.url?.let {
            AsyncImage(model = it, contentDescription = null, contentScale = ContentScale.Crop, onError = { source.failed() },
                modifier = Modifier.fillMaxSize().drawWithContent {
                    drawContent()
                    drawRect(Color.Black.copy(alpha = 0.78f))
                    drawRect(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black))
                })
        }
    }
}

@Composable
private fun NewsReaderText(
    state: NewsUiState,
    reader: NewsReaderState,
    list: LazyListState,
    title: NewsTitle?,
    picture: String?,
    touch: Boolean,
    modifier: Modifier,
    onNext: () -> Unit,
    onOpenTitle: (NewsTitle) -> Unit,
    onNeedPicture: (NewsArticle) -> Unit,
) {
    val article = reader.article
    val provider = state.provider(article.providerId)
    val full = reader.full
    val blocks: List<ArticleBlock> = full?.blocks
        ?: listOf(article.summary).filter { it.isNotBlank() }.map { ArticleBlock.Paragraph(it) }
    val minutes = full?.let { (it.wordCount / WORDS_PER_MINUTE).coerceAtLeast(1) }
    BoxWithConstraints(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val inlineImageMax = maxHeight * 0.55f
        val columnWidth = minOf(maxWidth, 860.dp) - 48.dp
        // The picture takes at most about a third of the screen, so the opening paragraphs show without scrolling.
        val imageHeight = minOf(columnWidth * 9f / 16f, maxHeight * 0.36f)
        LazyColumn(state = list, modifier = Modifier.fillMaxHeight().widthIn(max = if (touch) 860.dp else 608.dp).fillMaxWidth(),
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 56.dp, bottom = if (touch) LocalBottomBarInset.current + 28.dp else 130.dp)) {
            if (touch && picture != null) item("image") {
                NewsPicture(article, picture, provider?.name, Modifier.fillMaxWidth().height(imageHeight).clip(RoundedCornerShape(12.dp)), onNeedPicture = onNeedPicture)
                Spacer(Modifier.height(14.dp))
            }
            item("meta") {
                val meta = listOfNotNull(
                    provider?.name, newsTime(article, short = false), full?.author ?: article.author,
                    minutes?.let { stringResource(R.string.news_minutes_read, it) },
                ).joinToString(" · ")
                Text(meta, color = Color.White.copy(alpha = 0.65f), fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(6.dp))
                Text(article.title, color = Color.White, fontSize = 28.sp, fontFamily = InterHeadingFontFamily, fontWeight = FontWeight.Bold, lineHeight = 34.sp,
                    style = ContentDirection, modifier = Modifier.fillMaxWidth())
                if (title != null) NewsTitlePill(title,
                    Modifier.padding(top = 12.dp).testTag("news-reader-pill").then(if (touch) Modifier.clip(RoundedCornerShape(50)).clickable { onOpenTitle(title) } else Modifier),
                    hint = if (touch) null else "OK")
                Spacer(Modifier.height(18.dp))
            }
            itemsIndexed(blocks) { _, block -> ArticleBlockView(block, inlineImageMax) }
            item("status") {
                when {
                    reader.isLoading -> Text(stringResource(R.string.news_loading_full), color = Color.White.copy(alpha = 0.55f),
                        fontSize = 14.sp, modifier = Modifier.padding(vertical = 8.dp).testTag("news-reader-loading"))
                    full == null -> Text(stringResource(R.string.news_full_unavailable), color = Color.White.copy(alpha = 0.55f),
                        fontSize = 14.sp, modifier = Modifier.padding(vertical = 8.dp).testTag("news-reader-summary-only"))
                }
            }
            item("source") { NewsOpenArticle(article.link, provider?.name, touch) }
            if (touch) reader.next?.let { next -> item("next") { TouchNextStory(state, next, onNeedPicture, onNext) } }
        }
    }
}

@Composable
private fun TvNextStory(state: NewsUiState, next: NewsStory, shown: Boolean, onNeedPicture: (NewsArticle) -> Unit, modifier: Modifier) {
    val alpha by animateFloatAsState(if (shown) 1f else 0f, tween(180), label = "news-next")
    Box(modifier.fillMaxWidth().height(150.dp).graphicsLayer { this.alpha = alpha }
        .background(Brush.verticalGradient(0f to Color.Transparent, 0.38f to Color.Black.copy(alpha = 0.97f), 1f to Color.Black)).testTag("news-next")) {
        Row(Modifier.align(Alignment.BottomEnd).padding(end = 36.dp, bottom = 22.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.widthIn(max = 320.dp), horizontalAlignment = Alignment.End) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.news_next_story), color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp)
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Color.White.copy(alpha = 0.6f), modifier = Modifier.size(16.dp))
                }
                Text(next.article.title, color = Color.White, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, style = ContentDirection, textAlign = TextAlign.End)
            }
            NewsPicture(next.article, state.pictureOf(next.article), state.provider(next.article.providerId)?.name,
                Modifier.size(100.dp, 56.dp).clip(RoundedCornerShape(CardCornerRadius)), nameSize = 10.sp, onNeedPicture = onNeedPicture)
        }
    }
}

@Composable
private fun TouchNextStory(state: NewsUiState, next: NewsStory, onNeedPicture: (NewsArticle) -> Unit, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 26.dp).clip(RoundedCornerShape(12.dp)).background(BackgroundElevated).clickable(onClick = onClick).padding(12.dp).testTag("news-next"),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.news_next_story), color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp)
            Text(next.article.title, color = Color.White, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 2, overflow = TextOverflow.Ellipsis, style = ContentDirection, modifier = Modifier.padding(top = 2.dp))
        }
        NewsPicture(next.article, state.pictureOf(next.article), state.provider(next.article.providerId)?.name,
            Modifier.size(104.dp, 64.dp).clip(RoundedCornerShape(8.dp)), nameSize = 11.sp, onNeedPicture = onNeedPicture)
    }
}

private const val WORDS_PER_MINUTE = 220

@Composable
private fun ArticleBlockView(block: ArticleBlock, inlineImageMax: androidx.compose.ui.unit.Dp) {
    val body = Modifier.fillMaxWidth()
    when (block) {
        is ArticleBlock.Paragraph -> Text(block.text, color = Color.White.copy(alpha = 0.9f), fontSize = 18.sp, lineHeight = 29.sp,
            style = ContentDirection, modifier = body.padding(bottom = 16.dp))
        is ArticleBlock.Heading -> Text(block.text, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold,
            lineHeight = 28.sp, style = ContentDirection, modifier = body.padding(top = 8.dp, bottom = 10.dp))
        is ArticleBlock.Quote -> Row(body.height(IntrinsicSize.Min).padding(vertical = 6.dp, horizontal = 4.dp).padding(bottom = 10.dp)) {
            Box(Modifier.width(3.dp).fillMaxHeight().background(resolveAccentColor(Color.White)))
            Spacer(Modifier.width(14.dp))
            Text(block.text, color = Color.White.copy(alpha = 0.85f), fontSize = 19.sp, lineHeight = 29.sp,
                fontStyle = FontStyle.Italic, style = ContentDirection, modifier = Modifier.weight(1f))
        }
        is ArticleBlock.ListItem -> Row(body.padding(start = 6.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("•", color = Color.White.copy(alpha = 0.7f), fontSize = 19.sp, lineHeight = 28.sp)
            Text(block.text, color = Color.White.copy(alpha = 0.9f), fontSize = 18.sp, lineHeight = 28.sp,
                style = ContentDirection, modifier = Modifier.weight(1f))
        }
        is ArticleBlock.Image -> Column(body.padding(top = 4.dp, bottom = 18.dp)) {
            AsyncImage(model = block.url, contentDescription = block.caption, contentScale = ContentScale.FillWidth,
                modifier = Modifier.fillMaxWidth().heightIn(max = inlineImageMax).clip(RoundedCornerShape(10.dp))
                    .background(BackgroundElevated))
            block.caption?.let {
                Spacer(Modifier.height(6.dp))
                Text(it, color = Color.White.copy(alpha = 0.5f), fontSize = 13.sp, lineHeight = 18.sp, style = ContentDirection)
            }
        }
    }
}

/** The way to the original story on the publisher's own site: a browser on phones, a QR code on TVs. */
@Composable
private fun NewsOpenArticle(link: String, providerName: String?, touch: Boolean) {
    val context = androidx.compose.ui.platform.LocalContext.current
    Column(Modifier.fillMaxWidth().padding(top = 18.dp).testTag("news-open-article")) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.12f)))
        Spacer(Modifier.height(16.dp))
        if (touch) {
            OledControl(stringResource(R.string.news_open_article), selected = true, onClick = {
                runCatching {
                    context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(link))
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            })
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                Box(Modifier.size(132.dp).clip(RoundedCornerShape(10.dp)).background(Color.White).padding(8.dp)) {
                    QrCodeImage(data = link, sizePx = 400, modifier = Modifier.fillMaxSize())
                }
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.news_scan_to_read), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Text(providerName?.let { "$it · $link" } ?: link, color = Color.White.copy(alpha = 0.45f), fontSize = 12.sp,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
