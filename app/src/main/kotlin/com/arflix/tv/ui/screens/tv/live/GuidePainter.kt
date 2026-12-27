package com.arflix.tv.ui.screens.tv.live

import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/** Channel logos for the guide. [logo] is read while drawing, so a logo that arrives shows by itself. */
internal interface GuideLogoSource {
    fun logo(channel: EnrichedChannel): ImageBitmap?
}

/**
 * Draws [GuideSurfaceState]. A row is recorded once and after that only its layers move, until
 * something in it changes: its guide data, the minute, or the part of the timeline on screen.
 */
internal class GuidePainter(
    private val density: Density,
    private val rtl: Boolean,
    private val measurer: TextMeasurer,
    private val graphics: GraphicsContext,
    private val metrics: GuideMetrics,
) {
    val clock = GuideClock()
    var strings = GuideStrings("", "", { "" })
    var logos: GuideLogoSource? = null
    var title = ""

    class Fit(val fullRows: Int, val span: Long, val edge: Float)

    private val rowPx = with(density) { metrics.rowHeight.toPx().roundToInt() }
    private val minutePx = with(density) { metrics.minuteWidth.toPx() }
    private val headerPx = with(density) { metrics.headerHeight.toPx().roundToInt() }
    private val channelLeftPx = with(density) { metrics.channelLeft.toPx().roundToInt() }
    private val channelWidthPx = with(density) { metrics.channelWidth.toPx().roundToInt() }
    private val timelineLeftPx = with(density) { metrics.timelineLeft.toPx().roundToInt() }
    private val endMarginPx = with(density) { metrics.endMargin.toPx() }
    private fun px(dp: Float) = dp * density.density

    private val layoutDirection = if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr

    // Text follows the row height: the guide can be set to more or fewer rows.
    private val textScale = (metrics.rowHeight.value / 36f).coerceIn(0.84f, 1.25f)
    private fun style(size: Float, line: Float, weight: FontWeight) = TextStyle(
        fontFamily = LiveFontFamily, fontSize = (size * textScale).sp, lineHeight = (line * textScale).sp, fontWeight = weight)
    private val titleStyle = style(12.5f, 15f, FontWeight.SemiBold)
    private val timeStyle = style(10f, 12f, FontWeight.Medium)
    private val quietStyle = style(11.5f, 15f, FontWeight.Medium)
    private val nameStyle = style(13.5f, 17f, FontWeight.Medium)
    private val tagStyle = style(9f, 12f, FontWeight.Medium)
    private val initialsStyle = style(10.5f, 13f, FontWeight.Bold)
    private val headingStyle = TextStyle(fontFamily = LiveFontFamily, fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold)
    private val axisStyle = TextStyle(fontFamily = LiveFontFamily, fontSize = 11.5.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium)
    private val nowStyle = axisStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold)

    private class Row(val strip: GraphicsLayer, val channel: GraphicsLayer) {
        // What the layers show now.
        var cells: List<GuideCell>? = null
        var viewStart = Long.MIN_VALUE
        var reminded: Set<String>? = null
        var loading = false
        var now = 0L
        var stripFrom = 0L
        var source: EnrichedChannel? = null
        var name = ""
        var logo: ImageBitmap? = null
        var favorite = false
        var playing = false
        var usedAt = 0L
    }

    private val rows = HashMap<String, Row>()
    private var uses = 0L
    private var width = 0

    fun layout(size: IntSize): Fit? {
        width = size.width
        val height = size.height - headerPx - px(12f)
        val timeline = size.width - timelineLeftPx
        if (height <= 0f || timeline <= 0) return null
        return Fit(
            fullRows = (height / rowPx).toInt().coerceAtLeast(1),
            span = (timeline / minutePx * GuideMinuteMs).toLong(),
            edge = endMarginPx * 0.6f / minutePx,
        )
    }

    /** [near]: the rows on screen and the next ones in both directions. Otherwise those further away. */
    fun rowsToPrepare(top: Int, fullRows: Int, count: Int, near: Boolean): List<Int> {
        val order = ArrayList<Int>(fullRows + 12)
        if (near) for (index in top..(top + fullRows)) order += index
        for (step in if (near) 1..2 else 3..8) {
            order += top + fullRows + step
            order += top - step
        }
        return order.filter { it in 0 until count }
    }

    /** Draws a row ahead of time, its programmes and its channel each in a frame of their own. */
    suspend fun prepare(state: GuideSurfaceState, index: Int) {
        for (programmes in listOf(true, false)) {
            val content = state.content ?: return
            val channel = content.channels.getOrNull(index) ?: return
            if (isReady(state, content, channel, programmes)) continue
            withFrameNanos { row(state, content, index, channel, strip = programmes, channelCell = !programmes) }
        }
    }

    private fun isReady(state: GuideSurfaceState, content: GuideContent, channel: EnrichedChannel, programmes: Boolean): Boolean {
        val row = rows[channel.id] ?: return false
        return if (programmes) row.cells === state.cells(channel) && row.viewStart == state.viewStart &&
            row.reminded === content.remindedIds && row.now == content.now && row.loading == content.isLoading(channel)
        else row.source === channel
    }

    fun release() {
        rows.values.forEach(::release)
        rows.clear()
    }

    private fun release(row: Row) {
        graphics.releaseGraphicsLayer(row.strip)
        graphics.releaseGraphicsLayer(row.channel)
    }

    private fun row(
        state: GuideSurfaceState, content: GuideContent, index: Int, channel: EnrichedChannel,
        strip: Boolean = true, channelCell: Boolean = true,
    ): Row {
        val row = rows.getOrPut(channel.id) {
            if (rows.size >= MaxRows) {
                val oldest = rows.minBy { it.value.usedAt }
                rows.remove(oldest.key)
                oldest.value.cells = null
                oldest.value.source = null
                oldest.value
            } else Row(graphics.createGraphicsLayer(), graphics.createGraphicsLayer())
        }
        row.usedAt = ++uses
        val cells = state.cells(channel)
        val loading = content.isLoading(channel)
        if (strip && (row.cells !== cells || row.viewStart != state.viewStart || row.reminded !== content.remindedIds || row.loading != loading || row.now != content.now)) {
            row.cells = cells
            row.viewStart = state.viewStart
            row.reminded = content.remindedIds
            row.loading = loading
            row.now = content.now
            recordStrip(row, state, content, channel)
        }
        if (!channelCell) return row
        val logo = logos?.logo(channel)
        val favorite = channel.id in content.favorites
        val given = channel.name
        val playing = channel.id == content.playingId
        if (row.source !== channel || row.name != given || row.logo !== logo || row.favorite != favorite || row.playing != playing) {
            row.source = channel
            row.name = given
            row.logo = logo
            row.favorite = favorite
            row.playing = playing
            recordChannel(row, content, index, channel)
        }
        return row
    }

    // ---- one row ------------------------------------------------------------------------------

    private fun recordStrip(row: Row, state: GuideSurfaceState, content: GuideContent, channel: EnrichedChannel) {
        val from = state.viewStart - StripMargin
        val to = state.viewStart + state.span + StripMargin
        row.stripFrom = from
        val stripWidth = ((to - from) / GuideMinuteMs.toFloat() * minutePx).roundToInt()
        row.strip.record(density, layoutDirection, IntSize(stripWidth, rowPx)) {
            fun x(millis: Long) = (millis - from) / GuideMinuteMs.toFloat() * minutePx
            val viewLeft = x(state.viewStart)
            for (cell in row.cells.orEmpty()) {
                if (cell.end <= from || cell.start >= to) continue
                val left = x(cell.start)
                val right = x(cell.end)
                drawCell(cell, left, right, viewLeft, x(content.now), content, channel, row.loading, stripWidth)
            }
        }
    }

    private fun DrawScope.drawCell(
        cell: GuideCell, left: Float, right: Float, viewLeft: Float, nowX: Float,
        content: GuideContent, channel: EnrichedChannel, loading: Boolean, stripWidth: Int,
    ) {
        val gap = px(1f)
        val boxLeft = left + gap
        val boxWidth = (right - left - 2 * gap).coerceAtLeast(px(1f))
        val top = gap
        val height = rowPx - 2 * gap
        val radius = CornerRadius(px(5f))
        fun mirror(x: Float, w: Float) = if (rtl) stripWidth - x - w else x
        val program = cell.program
        if (program != null) {
            val origin = Offset(mirror(boxLeft, boxWidth), top)
            val box = Size(boxWidth, height)
            drawRoundRect(if (cell.live) GuideColors.OnAir else GuideColors.Cell, origin, box, radius)
            if (cell.live) {
                val played = (nowX - boxLeft).coerceIn(0f, boxWidth)
                val playedLeft = mirror(boxLeft, played)
                clipRect(playedLeft, top, playedLeft + played, top + height) {
                    drawRoundRect(GuideColors.Played, origin, box, radius)
                }
            }
        }
        val pad = px(8f)
        val textLeft = maxOf(boxLeft, viewLeft) + pad
        val available = boxLeft + boxWidth - pad - textLeft
        if (available < px(26f)) return
        if (program == null) {
            if (available < px(60f)) return
            val text = line(if (loading) strings.loadingGuide else strings.noGuide, quietStyle, available)
            // Nothing is drawn around this text, so keep the line that marks now out of it.
            val clear = text.size.width + 2 * pad
            drawRect(LiveColors.Bg, Offset(mirror(textLeft - pad, clear), top), Size(clear, height))
            drawText(text, GuideColors.Quiet, Offset(mirror(textLeft, text.size.width.toFloat()), (rowPx - text.size.height) / 2f))
            return
        }
        val readable = cell.focusable
        val reminded = content.remindedIds.isNotEmpty() && programmeReminderId(channel.id, program) in content.remindedIds
        val titleRoom = if (reminded) available - px(BellSize + 3f) else available
        val title = line(program.title, titleStyle, titleRoom)
        val times = line(
            if (available >= px(70f) * textScale) clock.range(program.startUtcMillis, program.endUtcMillis)
            else clock.label(program.startUtcMillis),
            timeStyle, px(200f),
        )
        val textTop = (rowPx - title.size.height - times.size.height) / 2f
        drawText(title, if (readable) GuideColors.Text else GuideColors.Past, Offset(mirror(textLeft, title.size.width.toFloat()), textTop))
        // "20:…" says nothing.
        if (times.size.width <= available) drawText(times, if (readable) GuideColors.Time else GuideColors.Past, Offset(mirror(textLeft, times.size.width.toFloat()), textTop + title.size.height))
        if (reminded) {
            val bell = px(BellSize)
            drawBell(GuideColors.Text, Offset(mirror(boxLeft + boxWidth - pad + px(2f) - bell, bell), top + px(4f)), bell)
        }
    }

    private fun recordChannel(row: Row, content: GuideContent, index: Int, channel: EnrichedChannel) {
        val name = displayName(content.channels, index)
        row.channel.record(density, layoutDirection, IntSize(channelWidthPx, rowPx)) {
            fun mirror(x: Float, w: Float) = if (rtl) channelWidthPx - x - w else x
            val gap = px(1f)
            val height = rowPx - 2 * gap
            drawRoundRect(GuideColors.Cell, Offset(0f, gap), Size(channelWidthPx.toFloat(), height), CornerRadius(px(5f)))
            if (row.playing) {
                val bar = Size(px(2.5f), height * 0.5f)
                drawRoundRect(GuideColors.Text, Offset(mirror(0f, bar.width), gap + height * 0.25f), bar, CornerRadius(px(1.25f)))
            }
            val logoWidth = px(43f)
            val logoHeight = minOf(px(24f), height - px(4f))
            val logoLeft = px(6f)
            val logoTop = (rowPx - logoHeight) / 2f
            val logo = row.logo
            if (logo != null) {
                val scale = minOf(logoWidth / logo.width, logoHeight / logo.height)
                val drawn = IntSize((logo.width * scale).roundToInt().coerceAtLeast(1), (logo.height * scale).roundToInt().coerceAtLeast(1))
                drawImage(
                    logo,
                    dstOffset = IntOffset(
                        (mirror(logoLeft, logoWidth) + (logoWidth - drawn.width) / 2f).roundToInt(),
                        (logoTop + (logoHeight - drawn.height) / 2f).roundToInt(),
                    ),
                    dstSize = drawn,
                )
            } else {
                drawRoundRect(GuideColors.LogoBox, Offset(mirror(logoLeft, logoWidth), logoTop), Size(logoWidth, logoHeight), CornerRadius(px(3.5f)))
                val initials = line(initialsFor(name.text), initialsStyle, logoWidth)
                drawText(initials, GuideColors.Time, Offset(
                    mirror(logoLeft, logoWidth) + (logoWidth - initials.size.width) / 2f, (rowPx - initials.size.height) / 2f))
            }
            var end = channelWidthPx - px(8f)
            if (row.favorite) {
                val star = line("★", nameStyle, px(20f))
                end -= star.size.width
                drawText(star, GuideColors.Time, Offset(mirror(end, star.size.width.toFloat()), (rowPx - star.size.height) / 2f))
                end -= px(6f)
            }
            val textLeft = logoLeft + logoWidth + px(9f)
            val tag = name.tag?.let { line(it, tagStyle, px(44f)) }
            val room = end - textLeft - (tag?.let { it.size.width + px(5f) } ?: 0f)
            if (room > px(12f)) {
                val text = line(name.text, nameStyle, room)
                drawText(text, GuideColors.Text, Offset(mirror(textLeft, text.size.width.toFloat()), (rowPx - text.size.height) / 2f))
                if (tag != null) {
                    val tagLeft = textLeft + text.size.width + px(5f)
                    drawText(tag, GuideColors.Quiet, Offset(mirror(tagLeft, tag.size.width.toFloat()), (rowPx - tag.size.height) / 2f + px(1f)))
                }
            }
        }
    }

    /** "NPO 1" instead of "NL| NPO 1 HD", except where that leaves two neighbours with one name. */
    private fun displayName(channels: List<EnrichedChannel>, index: Int): GuideName {
        val name = guideName(channels[index])
        val tag = name.tag ?: return name
        val twin = (index - 4..index + 4).any { other ->
            other != index && channels.getOrNull(other)?.let { guideName(it).text.equals(name.text, ignoreCase = true) } == true
        }
        return if (twin || "4K" in tag || "UHD" in tag) name else GuideName(name.text, null)
    }

    private fun line(text: String, style: TextStyle, maxWidth: Float): TextLayoutResult = measurer.measure(
        text, style, TextOverflow.Ellipsis, softWrap = false, maxLines = 1,
        constraints = Constraints(maxWidth = maxWidth.toInt().coerceAtLeast(1)),
        layoutDirection = layoutDirection, density = density,
    )

    // ---- the whole guide -----------------------------------------------------------------------

    fun DrawScope.draw(state: GuideSurfaceState, cursor: Float) {
        val content = state.content ?: return
        val scroll = state.scroll.value
        val viewPx = scroll.x * minutePx
        fun timeX(millis: Long) = timelineLeftPx + (state.minutes(millis) * minutePx - viewPx).roundToInt().toFloat()
        fun mirror(x: Float, w: Float) = if (rtl) size.width - x - w else x
        val body = headerPx.toFloat()
        val nowX = timeX(content.now)
        val timelineStart = mirror(timelineLeftPx.toFloat(), size.width - timelineLeftPx)
        val timelineEnd = timelineStart + size.width - timelineLeftPx

        val first = floor(scroll.y).toInt().coerceAtLeast(0)
        val last = ceil(scroll.y + (size.height - body) / rowPx).toInt().coerceAtMost(content.channels.size) - 1
        clipRect(timelineStart, body, timelineEnd, size.height) {
            // Behind the programmes, so it only shows between them and never runs through a title.
            if (nowX >= timelineLeftPx) {
                drawRect(GuideColors.Now, Offset(mirror(nowX - px(0.75f), px(1.5f)), body), Size(px(1.5f), (rowTop(content.channels.size, scroll.y) - body).coerceIn(0f, size.height - body)))
            }
            for (index in first..last) {
                val row = row(state, content, index, content.channels[index])
                val left = timeX(row.stripFrom)
                translate(mirror(left, row.strip.size.width.toFloat()), rowTop(index, scroll.y)) { drawLayer(row.strip) }
            }
        }
        val channelLeft = mirror(channelLeftPx.toFloat(), channelWidthPx.toFloat())
        val ring = state.ring.value
        clipRect(0f, body, size.width, size.height) {
            for (index in first..last) {
                val row = row(state, content, index, content.channels[index])
                translate(channelLeft, rowTop(index, scroll.y)) { drawLayer(row.channel) }
            }
            if (cursor > 0f && content.channels.isNotEmpty()) drawCursor(ring.left, ring.right, ring.top, scroll.y, viewPx, channelLeft, cursor, ::mirror)
        }
        drawFades(timelineEnd)
        drawHeader(state, content, viewPx, nowX, ::mirror)
    }

    private fun rowTop(index: Int, scrollY: Float) = headerPx + ((index - scrollY) * rowPx).roundToInt().toFloat()

    private fun DrawScope.drawCursor(
        leftMinute: Float, rightMinute: Float, rowPosition: Float, scrollY: Float, viewPx: Float, channelLeft: Float,
        alpha: Float, mirror: (Float, Float) -> Float,
    ) {
        val gap = px(1f)
        val top = headerPx + (rowPosition - scrollY) * rowPx + gap
        val height = rowPx - 2 * gap
        val left = timelineLeftPx + leftMinute * minutePx - viewPx + gap
        val width = (rightMinute - leftMinute) * minutePx - 2 * gap
        val radius = CornerRadius(px(6f))
        drawRoundRect(GuideColors.CursorRow, Offset(channelLeft, top), Size(channelWidthPx.toFloat(), height), CornerRadius(px(5f)), alpha = alpha)
        val origin = Offset(mirror(left, width), top)
        drawRoundRect(GuideColors.CursorFill, origin, Size(width, height), radius, alpha = alpha)
        drawRoundRect(GuideColors.Ring, origin, Size(width, height), radius, Stroke(px(2f)), alpha = alpha)
    }

    private fun DrawScope.drawFades(timelineEnd: Float) {
        val side = px(55f)
        val from = if (rtl) 0f else timelineEnd - side
        drawRect(
            if (rtl) Brush.horizontalGradient(listOf(LiveColors.Bg, GuideColors.Clear), from, from + side)
            else Brush.horizontalGradient(listOf(GuideColors.Clear, LiveColors.Bg), from, from + side),
            Offset(from, headerPx.toFloat()), Size(side, size.height - headerPx),
        )
        val bottom = px(28f)
        drawRect(Brush.verticalGradient(listOf(GuideColors.Clear, LiveColors.Bg), size.height - bottom, size.height),
            Offset(0f, size.height - bottom), Size(size.width, bottom))
    }

    private fun DrawScope.drawHeader(
        state: GuideSurfaceState, content: GuideContent, viewPx: Float, nowX: Float, mirror: (Float, Float) -> Float,
    ) {
        val middle = headerPx * 0.42f
        val heading = line(title, headingStyle, channelWidthPx.toFloat())
        drawText(heading, GuideColors.Text, Offset(mirror(channelLeftPx.toFloat(), heading.size.width.toFloat()), middle - heading.size.height / 2f))
        val date = line(strings.date(state.viewStart), axisStyle, px(200f))
        val dateLeft = size.width - endMarginPx - date.size.width
        drawText(date, GuideColors.Axis, Offset(mirror(dateLeft, date.size.width.toFloat()), middle - date.size.height / 2f))

        val areaLeft = timelineLeftPx.toFloat()
        val areaRight = dateLeft - px(12f)
        val clipLeft = mirror(areaLeft - px(18f), areaRight - areaLeft + px(18f))
        clipRect(clipLeft, 0f, clipLeft + areaRight - areaLeft + px(18f), headerPx.toFloat()) {
            val now = line(clock.label(content.now), nowStyle, px(80f))
            val pillWidth = now.size.width + px(14f)
            val pillLeft = nowX - pillWidth / 2f
            val showsNow = nowX >= areaLeft - px(1f) && nowX < areaRight
            // Between two half hours the label that slides out makes room for the next one.
            var mark = guideHalfHour(state.origin + (viewPx / minutePx * GuideMinuteMs).toLong())
            while (true) {
                val x = timelineLeftPx + (state.minutes(mark) * minutePx - viewPx).roundToInt()
                if (x >= areaRight) break
                val label = line(clock.label(mark), axisStyle, px(80f))
                val left = x.toFloat()
                val hidden = left < areaLeft - px(2f) || left + label.size.width > areaRight ||
                    showsNow && left < pillLeft + pillWidth + px(4f) && left + label.size.width > pillLeft - px(4f)
                if (!hidden) drawText(label, GuideColors.Axis, Offset(mirror(left, label.size.width.toFloat()), middle - label.size.height / 2f))
                mark += GuideHalfHourMs
            }
            if (showsNow) {
                val pillHeight = now.size.height + px(6f)
                drawRoundRect(GuideColors.Ring, Offset(mirror(pillLeft, pillWidth), middle - pillHeight / 2f), Size(pillWidth, pillHeight), CornerRadius(pillHeight / 2f))
                drawText(now, LiveColors.Bg, Offset(mirror(pillLeft + px(7f), now.size.width.toFloat()), middle - now.size.height / 2f))
            }
        }
    }

    /** A mouse or air remote: puts the cursor on the cell under [position]. */
    fun pointAt(state: GuideSurfaceState, position: Offset): Boolean {
        val content = state.content ?: return false
        if (position.y < headerPx) return false
        val scroll = state.scroll.value
        val index = floor(scroll.y + (position.y - headerPx) / rowPx).toInt()
        val channel = content.channels.getOrNull(index) ?: return false
        val x = if (rtl) width - position.x else position.x
        if (x < timelineLeftPx) {
            state.moveTo(index, null)
            return true
        }
        val time = state.origin + ((scroll.x + (x - timelineLeftPx) / minutePx) * GuideMinuteMs).toLong()
        val cell = state.cells(channel).firstOrNull { it.focusable && time in it.start until it.end } ?: return false
        state.moveTo(index, if (cell.live) null else cell.start)
        return true
    }

    private companion object {
        /** Recorded beyond both edges, for the time the timeline is moving. */
        const val StripMargin = 60L * GuideMinuteMs
        const val MaxRows = 40
        const val BellSize = 11f
    }
}

/** The bell of a reminder. */
internal fun DrawScope.drawBell(color: Color, topLeft: Offset, size: Float) {
    translate(topLeft.x, topLeft.y) { scale(size / 24f, Offset.Zero) { drawPath(BellPath, color) } }
}

private val BellPath: Path by lazy {
    PathParser().parsePathString(
        "M12,22c1.1,0 2,-0.9 2,-2h-4c0,1.1 0.9,2 2,2zM18,16v-5c0,-3.07 -1.63,-5.64 -4.5,-6.32V4c0,-0.83 -0.67,-1.5 -1.5,-1.5" +
            "s-1.5,0.67 -1.5,1.5v0.68C7.64,5.36 6,7.92 6,11v5l-2,2v1h16v-1l-2,-2z",
    ).toPath()
}

internal object GuideColors {
    val Cell = Color(0xFF131519)
    val OnAir = Color(0xFF23262C)
    val Played = Color(0x13FFFFFF)
    val LogoBox = Color(0xFF22252B)
    val Text = Color(0xFFF3F4F6)
    val Time = Color(0xFFA2A6B0)
    val Axis = Color(0xFF9A9EA8)
    val Quiet = Color(0xFF7F838D)
    val Past = Color(0xFF6B6F78)
    val Now = Color(0x80FFFFFF)
    val Ring = Color.White
    val CursorFill = Color(0x17FFFFFF)
    val CursorRow = Color(0x12FFFFFF)
    val Clear = LiveColors.Bg.copy(alpha = 0f)
}
