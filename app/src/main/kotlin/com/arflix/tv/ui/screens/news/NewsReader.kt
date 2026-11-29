package com.arflix.tv.ui.screens.news

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.arflix.tv.R
import com.arflix.tv.data.news.ArticleBlock
import com.arflix.tv.data.news.NewsProvider
import com.arflix.tv.ui.components.QrCodeImage
import com.arflix.tv.ui.screens.watchlist.OledControl
import com.arflix.tv.ui.skin.resolveAccentColor
import com.arflix.tv.ui.theme.BackgroundElevated
import kotlinx.coroutines.launch

/**
 * The story in reader view: the whole article as read from the publisher's page (or the feed, when it
 * carries the full text), and the feed's summary while that loads or when the page gives only a teaser.
 * The original page is always one tap (phone) or one QR scan (TV) away at the end.
 */
@Composable
internal fun NewsReader(
    reader: NewsReaderState,
    provider: NewsProvider?,
    touch: Boolean,
    onClose: () -> Unit,
) {
    val article = reader.article
    BackHandler(onBack = onClose)
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    val step = with(LocalDensity.current) { 260.dp.toPx() }
    LaunchedEffect(article.link) {
        list.scrollToItem(0)
        if (!touch) runCatching { focus.requestFocus() }
    }
    val full = reader.full
    val image = full?.imageUrl ?: article.imageUrl
    val blocks: List<ArticleBlock> = full?.blocks
        ?: listOf(article.summary).filter { it.isNotBlank() }.map { ArticleBlock.Paragraph(it) }
    val minutes = full?.let { (it.wordCount / WORDS_PER_MINUTE).coerceAtLeast(1) }
    val author = full?.author ?: article.author

    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black).testTag("news-reader")
        .focusRequester(focus)
        .onPreviewKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            val delta = when (event.key) {
                Key.DirectionDown, Key.ChannelDown -> step
                Key.DirectionUp, Key.ChannelUp -> -step
                Key.PageDown -> step * 3
                Key.PageUp -> -step * 3
                else -> return@onPreviewKeyEvent event.key == Key.DirectionLeft || event.key == Key.DirectionRight
            }
            scope.launch { list.animateScrollBy(delta) }
            true
        }
        .focusable(),
        contentAlignment = Alignment.TopCenter) {
        // The picture takes at most about a third of the screen, so the opening paragraphs show without scrolling.
        val columnWidth = minOf(maxWidth, 860.dp) - 48.dp
        val imageHeight = minOf(columnWidth * 9f / 16f, maxHeight * 0.36f)
        val inlineImageMax = maxHeight * 0.55f
        LazyColumn(state = list, modifier = Modifier.fillMaxHeight().widthIn(max = 860.dp).fillMaxWidth()
            .then(if (touch) Modifier.statusBarsPadding() else Modifier),
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = if (touch) 56.dp else 28.dp, bottom = 60.dp)) {
            if (image != null) item("image") {
                AsyncImage(model = image, contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().height(imageHeight).clip(RoundedCornerShape(12.dp)).background(BackgroundElevated))
                Spacer(Modifier.height(14.dp))
            }
            item("meta") {
                val meta = listOfNotNull(
                    articleMeta(article, provider).takeIf { it.isNotBlank() },
                    author,
                    minutes?.let { stringResource(R.string.news_minutes_read, it) },
                ).joinToString(" · ")
                Text(meta, color = Color.White.copy(alpha = 0.6f), fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(6.dp))
                Text(article.title, color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold, lineHeight = 35.sp,
                    style = ContentDirection, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(16.dp))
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
        }
        if (touch) {
            Box(Modifier.align(Alignment.TopStart).statusBarsPadding().padding(8.dp).size(44.dp)
                .clip(RoundedCornerShape(22.dp)).background(Color.Black.copy(alpha = 0.6f)).clickable(onClick = onClose),
                contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, tint = Color.White)
            }
        }
    }
}

private const val WORDS_PER_MINUTE = 220

@Composable
private fun ArticleBlockView(block: ArticleBlock, inlineImageMax: androidx.compose.ui.unit.Dp) {
    val body = Modifier.fillMaxWidth()
    when (block) {
        is ArticleBlock.Paragraph -> Text(block.text, color = Color.White.copy(alpha = 0.9f), fontSize = 19.sp, lineHeight = 30.sp,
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
