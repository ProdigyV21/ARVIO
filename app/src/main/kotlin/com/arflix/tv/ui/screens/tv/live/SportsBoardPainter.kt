package com.arflix.tv.ui.screens.tv.live

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.lerp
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
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/** Team pictures and colours. Read while drawing, so what arrives later shows by itself. */
internal interface SportsBoardArt {
    fun crest(team: SportsBoardTeam): ImageBitmap?
    fun color(team: SportsBoardTeam): Color
}

/** Draws [SportsBoardState]: every card once into its own layer, after that the layers only move. */
internal class SportsBoardPainter(
    private val density: Density,
    private val rtl: Boolean,
    private val measurer: TextMeasurer,
    private val graphics: GraphicsContext,
) {
    var art: SportsBoardArt? = null

    private fun px(dp: Float) = dp * density.density
    private val layoutDirection = if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    private fun style(size: Float, line: Float, weight: FontWeight) =
        TextStyle(fontFamily = LiveFontFamily, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight)
    private val pillStyle = style(12f, 15f, FontWeight.SemiBold)
    private val rowStyle = style(14f, 18f, FontWeight.Bold)
    private val countStyle = style(11f, 14f, FontWeight.Medium)
    private val timeStyle = style(10.5f, 13f, FontWeight.SemiBold)
    private val quietStyle = style(10.5f, 13f, FontWeight.Medium)
    private val initialsStyle = style(8f, 10f, FontWeight.Bold)

    private class CardLook(val name: TextStyle, val score: TextStyle, val title: TextStyle, val padX: Float, val padY: Float,
        val teamHeight: Float, val crest: Float, val crestGap: Float)
    private val big = CardLook(style(15f, 19f, FontWeight.SemiBold), style(19f, 23f, FontWeight.Bold), style(17f, 22f, FontWeight.SemiBold),
        padX = 12f, padY = 10f, teamHeight = 32f, crest = 24f, crestGap = 9f)
    private val small = CardLook(style(12.5f, 16f, FontWeight.SemiBold), style(13.5f, 17f, FontWeight.Bold), style(13f, 17f, FontWeight.SemiBold),
        padX = 10f, padY = 8f, teamHeight = 23f, crest = 17f, crestGap = 7f)

    private class Drawn(val layer: GraphicsLayer) {
        var card: SportsBoardCard? = null
        var big = false
        var width = 0
        val crests = arrayOfNulls<ImageBitmap>(2)
        val colors = arrayOfNulls<Color>(2)
        var usedAt = 0L
    }
    private val cards = HashMap<String, Drawn>()
    private var uses = 0L

    fun release() {
        cards.values.forEach { graphics.releaseGraphicsLayer(it.layer) }
        cards.clear()
    }

    // ---- pills ---------------------------------------------------------------------------------

    private fun pillWidth(pill: SportsBoardPill): Float {
        val text = line(pill.label, pillStyle, px(180f)).size.width / density.density
        return text + 2 * PillPad + if (pill.liveDot) DotRoom else 0f
    }

    fun layoutPills(pills: List<SportsBoardPill>, width: Float): SportsPillLayout {
        val widths = FloatArray(pills.size) { pillWidth(pills[it]) }
        val lefts = FloatArray(pills.size)
        var left = SportsBoardDims.Left
        var right = width - SportsBoardDims.Left
        for (index in pills.indices) if (!pills[index].tool) {
            lefts[index] = left
            left += widths[index] + SportsBoardDims.PillGap
        }
        for (index in pills.indices.reversed()) if (pills[index].tool) {
            right -= widths[index]
            lefts[index] = right
        }
        return SportsPillLayout(lefts, widths, filtersEnd = if (pills.any { it.tool }) right - 10f else width)
    }

    private fun DrawScope.drawPills(state: SportsBoardState, pills: List<SportsBoardPill>, y: Float, mirror: (Float, Float) -> Float) {
        val layout = state.pillLayout ?: return
        if (layout.lefts.size != pills.size) return
        val height = px(SportsBoardDims.PillHeight)
        val shift = state.pillScroll.value
        fun pill(index: Int) {
            val pill = pills[index]
            val left = px(layout.lefts[index] - if (pill.tool) 0f else shift)
            val width = px(layout.widths[index])
            if (left + width < 0f || left > size.width) return
            if (!pill.tool || pill.selected) drawRoundRect(if (pill.selected) SportsBoardColors.PillOn else SportsBoardColors.Pill,
                Offset(mirror(left, width), y), Size(width, height), CornerRadius(height / 2))
            var textLeft = left + px(PillPad)
            if (pill.liveDot) {
                drawCircle(SportsBoardColors.Live, px(3f), Offset(mirror(textLeft + px(3f), 0f), y + height / 2))
                textLeft += px(DotRoom)
            }
            val text = line(pill.label, pillStyle, px(180f))
            drawText(text, if (pill.selected) Color.White else if (pill.tool) GuideColors.Time else SportsBoardColors.PillText,
                Offset(mirror(textLeft, text.size.width.toFloat()), y + (height - text.size.height) / 2))
        }
        val clipLeft = mirror(0f, px(layout.filtersEnd))
        clipRect(clipLeft, y - px(2f), clipLeft + px(layout.filtersEnd), y + height + px(2f)) {
            for (index in pills.indices) if (!pills[index].tool) pill(index)
        }
        val filters = pills.indices.lastOrNull { !pills[it].tool }
        if (filters != null && layout.right(filters) - shift > layout.filtersEnd) {
            val fade = px(26f)
            val from = mirror(px(layout.filtersEnd) - fade, fade)
            drawRect(Brush.horizontalGradient(if (rtl) listOf(LiveColors.Bg, GuideColors.Clear) else listOf(GuideColors.Clear, LiveColors.Bg), from, from + fade),
                Offset(from, y), Size(fade, height))
        }
        for (index in pills.indices) if (pills[index].tool) pill(index)
    }

    // ---- cards ---------------------------------------------------------------------------------

    /** The cards around the cursor that are not on screen yet: the next row, and the next in this one. */
    fun cardsToPrepare(state: SportsBoardState): List<Pair<SportsBoardRow, SportsBoardCard>> {
        val rows = state.content?.rows ?: return emptyList()
        return buildList {
            for (index in state.row.coerceAtLeast(0) - 1..state.row + 3) {
                val row = rows.getOrNull(index) ?: continue
                val first = state.firstColumn(row)
                for (column in first..first + SportsBoardDims.columns(row.big)) row.cards.getOrNull(column)?.let { add(row to it) }
            }
        }
    }

    fun prepare(row: SportsBoardRow, card: SportsBoardCard, state: SportsBoardState) { drawn(row, card, state) }

    private fun drawn(row: SportsBoardRow, card: SportsBoardCard, state: SportsBoardState): GraphicsLayer {
        val drawn = cards.getOrPut(row.id + "|" + card.key) {
            if (cards.size >= MaxCards) {
                val oldest = cards.minBy { it.value.usedAt }
                cards.remove(oldest.key)
                oldest.value.card = null
                oldest.value
            } else Drawn(graphics.createGraphicsLayer())
        }
        drawn.usedAt = ++uses
        val width = px(state.cardWidth(row.big)).roundToInt()
        var same = drawn.card == card && drawn.big == row.big && drawn.width == width
        card.teams.forEachIndexed { index, team ->
            val crest = art?.crest(team)
            val color = if (row.big) art?.color(team) else null
            if (drawn.crests[index] !== crest || drawn.colors[index] != color) same = false
            drawn.crests[index] = crest
            drawn.colors[index] = color
        }
        if (!same) {
            drawn.card = card
            drawn.big = row.big
            drawn.width = width
            record(drawn, card, if (row.big) big else small, IntSize(width, px(SportsBoardDims.height(row.big)).roundToInt()))
        }
        return drawn.layer
    }

    private fun record(drawn: Drawn, card: SportsBoardCard, look: CardLook, box: IntSize) = drawn.layer.record(density, layoutDirection, box) {
        fun mirror(x: Float, w: Float) = if (rtl) size.width - x - w else x
        val radius = CornerRadius(px(CardRadius))
        drawRoundRect(SportsBoardColors.Card, cornerRadius = radius)
        if (drawn.big && card.teams.size == 2) drawTeamColors(drawn.colors[0], drawn.colors[1], radius)
        val left = px(look.padX)
        val right = size.width - left
        var y = px(look.padY)

        // On a large card the competition comes first and the channel goes below; a small one starts with
        // the time and has no room for the channel, unless there is no competition to name.
        val time = line(card.time, timeStyle, (right - left) * 0.7f)
        val dot = if (card.live) px(DotRoom) else 0f
        val other = if (drawn.big) card.competition else card.competition ?: card.channel
        val otherText = other?.let { line(it, quietStyle, right - left - time.size.width - dot - px(12f) - if (card.reminded) px(BellSize + 4f) else 0f) }
        val timeLeft = if (drawn.big) right - time.size.width - dot else left
        if (card.live) drawCircle(SportsBoardColors.Live, px(3f), Offset(mirror(timeLeft + px(3f), 0f), y + time.size.height / 2f))
        drawText(time, GuideColors.Text, Offset(mirror(timeLeft + dot, time.size.width.toFloat()), y))
        if (card.reminded) {
            // After the time, or before it where the time ends at the edge.
            val bell = px(BellSize)
            val bellLeft = if (drawn.big) timeLeft - px(4f) - bell else timeLeft + dot + time.size.width + px(4f)
            drawBell(Color.White, Offset(mirror(bellLeft, bell), y + (time.size.height - bell) / 2f), bell)
        }
        if (otherText != null) {
            val otherLeft = if (drawn.big) left else right - otherText.size.width
            drawText(otherText, GuideColors.Time, Offset(mirror(otherLeft, otherText.size.width.toFloat()), y))
        }
        y += px(13f + 6f)

        if (card.teams.size == 2) card.teams.forEachIndexed { index, team ->
            val middle = y + px(look.teamHeight) / 2
            drawCrest(team, drawn.crests[index], mirror(left, px(look.crest)), middle, px(look.crest))
            val score = team.score?.let { line(it.toString(), look.score, px(60f)) }
            val nameLeft = left + px(look.crest + look.crestGap)
            val name = line(team.name, look.name, right - nameLeft - (score?.let { it.size.width + px(8f) } ?: 0f))
            drawText(name, GuideColors.Text, Offset(mirror(nameLeft, name.size.width.toFloat()), middle - name.size.height / 2f))
            if (score != null) drawText(score, Color.White, Offset(mirror(right - score.size.width, score.size.width.toFloat()), middle - score.size.height / 2f))
            y += px(look.teamHeight)
        } else {
            val title = line(card.title, look.title, right - left, lines = 2)
            drawText(title, GuideColors.Text, Offset(mirror(left, title.size.width.toFloat()), y + (px(2 * look.teamHeight) - title.size.height) / 2f))
            y += px(2 * look.teamHeight)
        }
        if (drawn.big) card.channel?.let {
            val channel = line(it, quietStyle, right - left)
            drawText(channel, GuideColors.Time, Offset(mirror(left, channel.size.width.toFloat()), y + px(4f)))
        }
    }

    /** The home colour above, the away colour below, gone before the scores. */
    private fun DrawScope.drawTeamColors(home: Color?, away: Color?, radius: CornerRadius) {
        val card = SportsBoardColors.Card
        drawRoundRect(Brush.verticalGradient(
            0.30f to lerp(card, home ?: card, 0.4f), 0.74f to lerp(card, away ?: card, 0.4f)), cornerRadius = radius)
        val fade = arrayOf(0f to card.copy(alpha = 0f), 0.62f to card)
        drawRoundRect(if (rtl) Brush.horizontalGradient(*fade, startX = size.width, endX = 0f) else Brush.horizontalGradient(*fade), cornerRadius = radius)
    }

    private fun DrawScope.drawCrest(team: SportsBoardTeam, crest: ImageBitmap?, left: Float, middle: Float, box: Float) {
        if (crest != null) {
            val scale = minOf(box / crest.width, box / crest.height)
            val drawn = IntSize((crest.width * scale).roundToInt().coerceAtLeast(1), (crest.height * scale).roundToInt().coerceAtLeast(1))
            drawImage(crest, dstOffset = IntOffset((left + (box - drawn.width) / 2f).roundToInt(), (middle - drawn.height / 2f).roundToInt()), dstSize = drawn)
        } else if (team.flag != null) {
            val flag = line(team.flag, style(box / density * 0.8f, box / density, FontWeight.Normal), box * 1.6f)
            drawText(flag, topLeft = Offset(left + (box - flag.size.width) / 2f, middle - flag.size.height / 2f))
        } else {
            drawCircle(SportsBoardColors.NoCrest, box / 2, Offset(left + box / 2, middle))
            val initials = line(initialsFor(team.name), initialsStyle, box)
            drawText(initials, GuideColors.Time, Offset(left + (box - initials.size.width) / 2f, middle - initials.size.height / 2f))
        }
    }

    private fun line(text: String, style: TextStyle, maxWidth: Float, lines: Int = 1): TextLayoutResult = measurer.measure(
        text, style, TextOverflow.Ellipsis, softWrap = lines > 1, maxLines = lines,
        constraints = Constraints(maxWidth = maxWidth.toInt().coerceAtLeast(1)), layoutDirection = layoutDirection, density = density)

    // ---- the page ------------------------------------------------------------------------------

    fun DrawScope.draw(state: SportsBoardState, cursor: Float) {
        val content = state.content ?: return
        val scroll = px(state.scroll.value).roundToInt().toFloat()
        val mirror: (Float, Float) -> Float = { x, w -> if (rtl) size.width - x - w else x }
        if (scroll < px(SportsBoardDims.PillHeight)) drawPills(state, content.pills, -scroll, mirror)
        if (content.rows.isEmpty() && content.loading) drawPlaceholders(state, mirror)
        content.rows.forEachIndexed { index, row ->
            val top = px(state.top(index)).roundToInt() - scroll
            val height = px(SportsBoardDims.RowTitle + SportsBoardDims.height(row.big))
            if (top > size.height || top + height < 0f) return@forEachIndexed
            val title = line(row.title, rowStyle, size.width * 0.6f)
            val titleLeft = px(SportsBoardDims.Left)
            drawText(title, GuideColors.Text, Offset(mirror(titleLeft, title.size.width.toFloat()), top))
            val count = line(row.count.toString(), countStyle, px(60f))
            drawText(count, GuideColors.Quiet, Offset(mirror(titleLeft + title.size.width + px(6f), count.size.width.toFloat()),
                top + title.firstBaseline - count.firstBaseline))
            val offset = px(state.offset(row))
            val step = px(state.cardStep(row.big))
            val width = px(state.cardWidth(row.big))
            val first = ((offset - titleLeft - width) / step).toInt().coerceAtLeast(0)
            for (column in first..row.cards.lastIndex) {
                val left = titleLeft + column * step - offset
                if (left > size.width) break
                if (left + width < 0f) continue
                val layer = drawn(row, row.cards[column], state)
                translate(mirror(left.roundToInt().toFloat(), layer.size.width.toFloat()), top + px(SportsBoardDims.RowTitle)) { drawLayer(layer) }
            }
        }
        if (cursor > 0f) drawCursor(state, scroll, cursor, mirror)
        val bottom = px(14f)
        drawRect(Brush.verticalGradient(listOf(GuideColors.Clear, LiveColors.Bg), size.height - bottom, size.height),
            Offset(0f, size.height - bottom), Size(size.width, bottom))
    }

    private fun DrawScope.drawCursor(state: SportsBoardState, scroll: Float, alpha: Float, mirror: (Float, Float) -> Float) {
        val ring = state.ring.value
        val width = px(ring.width)
        // From round on a pill to a card corner, as the ring grows.
        val grown = ((ring.height - SportsBoardDims.PillHeight) / (SportsBoardDims.SmallHeight - SportsBoardDims.PillHeight)).coerceIn(0f, 1f)
        val radius = CornerRadius(px(SportsBoardDims.PillHeight / 2 + (CardRadius - SportsBoardDims.PillHeight / 2) * grown))
        val origin = Offset(mirror(px(ring.left), width), px(ring.top) - scroll)
        drawRoundRect(GuideColors.CursorFill, origin, Size(width, px(ring.height)), radius, alpha = alpha)
        // Inside the edge, so the ring of a pill at the very top is whole.
        val inset = px(1f)
        drawRoundRect(GuideColors.Ring, origin + Offset(inset, inset), Size(width - 2 * inset, px(ring.height) - 2 * inset),
            CornerRadius(radius.x - inset), Stroke(px(2f)), alpha = alpha)
    }

    /** The page that is coming, while the schedule is read. It stands still: nothing to redraw while waiting. */
    private fun DrawScope.drawPlaceholders(state: SportsBoardState, mirror: (Float, Float) -> Float) {
        var y = SportsBoardDims.FirstRow
        for (large in listOf(true, false, false)) {
            val bar = px(90f)
            drawRoundRect(SportsBoardColors.Card, Offset(mirror(px(SportsBoardDims.Left), bar), px(y + 3f)), Size(bar, px(11f)), CornerRadius(px(3f)))
            y += SportsBoardDims.RowTitle
            val width = px(state.cardWidth(large))
            for (column in 0 until SportsBoardDims.columns(large)) {
                val left = px(SportsBoardDims.Left + column * state.cardStep(large))
                drawRoundRect(SportsBoardColors.Card, Offset(mirror(left, width), px(y)), Size(width, px(SportsBoardDims.height(large))), CornerRadius(px(CardRadius)))
            }
            y += SportsBoardDims.height(large) + SportsBoardDims.RowGap
        }
    }

    /** A mouse or air remote: puts the cursor on what is under [position]. */
    fun pointAt(state: SportsBoardState, position: Offset): Boolean {
        val content = state.content ?: return false
        val width = state.cardWidth(true) * SportsBoardDims.BigColumns + 2 * SportsBoardDims.BigGap + 2 * SportsBoardDims.Left
        val x = (position.x / density.density).let { if (rtl) width - it else it }
        val y = position.y / density.density + state.scroll.value
        if (y < SportsBoardDims.PillHeight) {
            val layout = state.pillLayout ?: return false
            val order = content.pills.indices.sortedByDescending { content.pills[it].tool }
            val pill = order.firstOrNull { index ->
                val left = layout.lefts[index] - if (content.pills[index].tool) 0f else state.pillScroll.value
                x in left..left + layout.widths[index]
            } ?: return false
            state.moveTo(SportsBoardState.Pills, pill)
            return true
        }
        val row = content.rows.indices.firstOrNull { index ->
            val top = state.top(index) + SportsBoardDims.RowTitle
            y in top..top + SportsBoardDims.height(content.rows[index].big)
        } ?: return false
        val shown = content.rows[row]
        val column = ((x - SportsBoardDims.Left + state.offset(shown)) / state.cardStep(shown.big)).toInt()
        if (column !in shown.cards.indices) return false
        state.moveTo(row, column)
        return true
    }

    private companion object {
        const val PillPad = 12f
        const val DotRoom = 10.5f
        const val CardRadius = 7f
        const val MaxCards = 48
        const val BellSize = 12f
    }
}

internal object SportsBoardColors {
    val Card = Color(0xFF14161B)
    val Pill = Color(0xFF15171C)
    val PillOn = Color(0xFF343840)
    val PillText = Color(0xFFC9CCD4)
    val NoCrest = Color(0xFF262A31)
    val Live = Color(0xFFFF3B30)
}
