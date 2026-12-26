package com.arflix.tv.ui.screens.tv.live

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/** A button in the row above the games: a filter, or a [tool] at the far end. */
internal data class SportsBoardPill(
    val key: String,
    val label: String,
    val selected: Boolean = false,
    val liveDot: Boolean = false,
    val tool: Boolean = false,
)

internal data class SportsBoardTeam(val name: String, val badge: String?, val flag: String?, val sport: String?, val score: Int?)

/** What a card says. Two cards that say the same are the same drawing. */
internal data class SportsBoardCard(
    /** The row and the game: "live-now|123". */
    val key: String,
    /** "20:45", "LIVE · 19:45" or "Finished". */
    val time: String,
    val live: Boolean,
    val channel: String?,
    val competition: String?,
    /** Two teams, or none when the event has only a title. */
    val teams: List<SportsBoardTeam>,
    val title: String,
    val reminded: Boolean,
) {
    /** The game without its row: the same one in another row has the same. */
    val game: String get() = key.substringAfter('|')
}

internal class SportsBoardRow(
    val id: String,
    val title: String,
    val count: Int,
    /** What is on now gets larger cards. */
    val big: Boolean,
    val cards: List<SportsBoardCard>,
)

internal class SportsBoardContent(
    /** The filter and day. Another one starts at the top again. */
    val view: String,
    val pills: List<SportsBoardPill>,
    val rows: List<SportsBoardRow>,
    val loading: Boolean,
)

internal class SportsBoardActions(
    val onPill: (key: String) -> Unit,
    /** OK on a game: watch it, or remember it when it is later. */
    val onGame: (key: String) -> Unit,
    /** OK held, or the Menu key: everything else about the game. */
    val onDetails: (key: String) -> Unit,
    val onOpenCategories: () -> Unit,
    val onExitUp: () -> Unit,
    /** Up brought the cursor to the filters, the top of the page. */
    val onTop: () -> Unit = {},
)

/** Where everything stands, in dp. The same two lines as the TV page. */
internal object SportsBoardDims {
    const val Left = 28f
    const val PillHeight = 28f
    const val PillGap = 6f
    const val FirstRow = 42f
    const val RowTitle = 22f
    const val RowGap = 15f
    const val BigHeight = 120f
    const val SmallHeight = 82f
    const val BigGap = 12.5f
    const val SmallGap = 12f
    const val BigColumns = 3
    const val SmallColumns = 4
    /** The title of the next row stays in view below the row with the cursor. */
    const val NextRow = 40f

    fun columns(big: Boolean) = if (big) BigColumns else SmallColumns
    fun height(big: Boolean) = if (big) BigHeight else SmallHeight
    fun gap(big: Boolean) = if (big) BigGap else SmallGap
    fun cardWidth(big: Boolean, width: Float) = (width - 2 * Left - (columns(big) - 1) * gap(big)) / columns(big)
}

/** The pills as they are laid out before any scrolling; tools stand still at the end of the row. */
internal class SportsPillLayout(val lefts: FloatArray, val widths: FloatArray, val filtersEnd: Float) {
    fun right(index: Int) = lefts[index] + widths[index]
}

/**
 * The Sports page on TV: one surface with one cursor, drawn the same way as [GuideSurface].
 * A card is drawn once and then only moves, so a step composes nothing.
 */
@Stable
internal class SportsBoardState {
    var content by mutableStateOf<SportsBoardContent?>(null)
        private set
    /** The row of the cursor; [Pills] is the row of buttons above the games. */
    var row by mutableIntStateOf(Pills)
        private set
    var column by mutableIntStateOf(0)
        private set

    val scroll = Animatable(0f)
    val scrollTarget: Float get() = scrollTo
    val pillScroll = Animatable(0f)
    /** Across the screen and down the page: scrolling the page takes the ring along. */
    val ring = Animatable(Rect(0f, 0f, 1f, 1f), Rect.VectorConverter)

    internal var scope: CoroutineScope? = null
    internal var actions: SportsBoardActions? = null
    internal var measurePills: (List<SportsBoardPill>, width: Float) -> SportsPillLayout = { pills, _ ->
        SportsPillLayout(FloatArray(pills.size), FloatArray(pills.size), 0f)
    }
    private var shown: SportsBoardContent? = null
    var pillLayout: SportsPillLayout? = null
        private set
    private var width = 960f
    private var height = 466f
    private var tops = FloatArray(0)
    private var scrollTo = 0f
    private var pillsTo = 0f
    private var cursorLeft = 0f
    private var movedByViewer = false

    private class RowPlace(var first: Int = 0) { val offset = Animatable(0f) }
    private val places = HashMap<String, RowPlace>()
    /** The game the viewer went to. It keeps the cursor when it is gone for a moment and comes back. */
    private var cursorRowId: String? = null
    private var cursorKey: String? = null

    fun top(row: Int): Float = tops.getOrElse(row) { SportsBoardDims.FirstRow }
    fun offset(row: SportsBoardRow): Float = places[row.id]?.offset?.value ?: 0f
    fun cardWidth(big: Boolean) = SportsBoardDims.cardWidth(big, width)
    fun cardStep(big: Boolean) = cardWidth(big) + SportsBoardDims.gap(big)
    fun firstColumn(row: SportsBoardRow): Int = places[row.id]?.first ?: 0

    fun pill(): SportsBoardPill? = if (row == Pills) content?.pills?.getOrNull(column) else null
    fun card(): SportsBoardCard? = content?.rows?.getOrNull(row)?.cards?.getOrNull(column)

    /** Sports was chosen in the menu: start at the first game, not where the last visit ended. */
    fun startOver() {
        movedByViewer = false
        places.clear()
        val rows = content?.rows.orEmpty()
        row = if (rows.isEmpty()) Pills else 0
        column = if (rows.isEmpty()) content?.let(::selectedPill) ?: 0 else 0
        rememberCursor()
        settle(animate = false)
    }

    private fun rememberCursor() {
        cursorRowId = content?.rows?.getOrNull(row)?.id
        cursorKey = card()?.key
    }

    fun update(latest: SportsBoardContent) {
        val previous = content
        // Back from a game the page is built again: what it showed stays until it is ready.
        val next = if (latest.loading && latest.rows.isEmpty() && previous != null && previous.view == latest.view && previous.rows.isNotEmpty())
            SportsBoardContent(latest.view, latest.pills, previous.rows, latest.loading) else latest
        if (previous === next || shown === latest) return
        shown = latest
        content = next
        if (previous?.pills != next.pills || pillLayout == null) pillLayout = measurePills(next.pills, width)
        val oldTop = top(row)
        val oldTops = tops
        measureRows(next)
        val otherView = previous != null && previous.view != next.view
        if (otherView) {
            places.clear()
            if (row != Pills) movedByViewer = false
        }
        var jump = previous == null || otherView
        when {
            next.rows.isEmpty() -> if (row != Pills) {
                row = Pills
                column = selectedPill(next)
                jump = true
                movedByViewer = false
            } else column = pillAfter(previous, next)
            // On a filter: it was just chosen there, and the games change below it.
            row == Pills && movedByViewer -> column = pillAfter(previous, next)
            !movedByViewer || otherView -> {
                jump = jump || row != 0 || column != 0 || !oldTops.contentEquals(tops)
                row = 0
                column = 0
                rememberCursor()
            }
            // Followed, or it has begun: the game has a place in another row now, and the cursor goes with it.
            moveWithGame(next) -> jump = true
            else -> {
                val target = next.rows.indexOfFirst { it.id == cursorRowId }.takeIf { it >= 0 } ?: row.coerceAtMost(next.rows.lastIndex)
                val cards = next.rows[target].cards
                val found = cards.indexOfFirst { it.key == cursorKey }
                val at = if (found >= 0) found else column.coerceAtMost(cards.lastIndex)
                places[next.rows[target].id]?.let { place ->
                    if (at != column) {
                        // Cards were added or removed before this one: the picture stays, the numbers change.
                        place.first = (place.first + at - column).coerceAtLeast(0)
                        jump = true
                    }
                }
                if (target != row || top(target) != oldTop) {
                    // From the top of the page a new first row just comes in above.
                    if (scrollTo > 0f) scrollTo += top(target) - oldTop
                    jump = true
                }
                row = target
                column = at
            }
        }
        settle(animate = !jump)
    }

    private fun moveWithGame(next: SportsBoardContent): Boolean {
        val key = cursorKey ?: return false
        if (next.rows.any { it.id == cursorRowId && it.cards.any { card -> card.key == key } }) return false
        next.rows.forEachIndexed { index, other ->
            val at = other.cards.indexOfFirst { it.game == key.substringAfter('|') }
            if (at >= 0) {
                row = index
                column = at
                rememberCursor()
                return true
            }
        }
        return false
    }

    fun resize(widthDp: Float, heightDp: Float) {
        if (widthDp == width && heightDp == height) return
        val otherWidth = widthDp != width
        width = widthDp
        height = heightDp
        val content = content ?: return
        if (otherWidth) pillLayout = measurePills(content.pills, width)
        settle(animate = !otherWidth)
    }

    /** Other fonts or another screen density. */
    internal fun remeasure() {
        val content = content ?: return
        pillLayout = measurePills(content.pills, width)
        settle(animate = false)
    }

    private fun measureRows(content: SportsBoardContent) {
        var y = SportsBoardDims.FirstRow
        tops = FloatArray(content.rows.size) { index ->
            y.also { y += SportsBoardDims.RowTitle + SportsBoardDims.height(content.rows[index].big) + SportsBoardDims.RowGap }
        }
    }

    private fun selectedPill(content: SportsBoardContent) =
        content.pills.indexOfFirst { it.selected && it.key != PillDay }.coerceAtLeast(0)

    private fun pillAfter(previous: SportsBoardContent?, next: SportsBoardContent): Int {
        val key = previous?.pills?.getOrNull(column)?.key ?: return selectedPill(next)
        return next.pills.indexOfFirst { it.key == key }.takeIf { it >= 0 } ?: selectedPill(next)
    }

    // ---- moving --------------------------------------------------------------------------------

    /** Up and Down go to what is right above or below. Returns false above the pills. */
    fun moveRows(delta: Int): Boolean {
        val content = content ?: return false
        val target = (row + delta).coerceIn(Pills, content.rows.lastIndex)
        if (target == row) return delta > 0
        val from = cursorLeft
        if (target == Pills) {
            val pills = pillLayout ?: return true
            moveTo(Pills, content.pills.indices.minByOrNull { abs(pillLeft(pills, it) - from) } ?: 0)
        } else {
            val to = content.rows[target]
            val first = firstColumn(to)
            val shown = first until minOf(first + SportsBoardDims.columns(to.big), to.cards.size)
            moveTo(target, shown.minByOrNull { abs(SportsBoardDims.Left + (it - first) * cardStep(to.big) - from) } ?: 0)
        }
        return true
    }

    /** Right and Left. Returns false at the start of the row. */
    fun moveColumns(delta: Int): Boolean {
        val content = content ?: return false
        val count = if (row == Pills) content.pills.size else content.rows.getOrNull(row)?.cards?.size ?: 0
        val target = (column + delta).coerceIn(0, (count - 1).coerceAtLeast(0))
        if (target == column) return delta > 0
        moveTo(row, target)
        return true
    }

    fun moveTo(targetRow: Int, targetColumn: Int) {
        row = targetRow
        column = targetColumn
        rememberCursor()
        movedByViewer = true
        settle(animate = true)
    }

    private fun scrollStop(row: Int) = if (row == 0) 0f else top(row) - RowMargin

    private fun pillLeft(layout: SportsPillLayout, index: Int) =
        layout.lefts[index] - if (content?.pills?.getOrNull(index)?.tool == true) 0f else pillsTo

    private fun settle(animate: Boolean) {
        val content = content ?: return
        val scope = scope
        val target: Rect
        var rowOffset: Pair<Animatable<Float, *>, Float>? = null
        if (row == Pills) {
            scrollTo = 0f
            val layout = pillLayout ?: return
            val pill = content.pills.getOrNull(column) ?: return
            if (!pill.tool) {
                val end = content.pills.indices.lastOrNull { !content.pills[it].tool }?.let(layout::right) ?: 0f
                val room = layout.filtersEnd
                // Part of the next one stays in view, so it is clear that there is more.
                pillsTo = pillsTo
                    .coerceIn((layout.right(column) + PillPeek - room).coerceAtMost(layout.lefts[column] - SportsBoardDims.Left),
                        (layout.lefts[column] - PillPeek - SportsBoardDims.Left).coerceAtLeast(layout.right(column) + PillPeek - room))
                    .coerceIn(0f, (end - room).coerceAtLeast(0f))
            }
            val left = layout.lefts[column] - if (pill.tool) 0f else pillsTo
            target = Rect(left, 0f, left + layout.widths[column], SportsBoardDims.PillHeight)
        } else {
            val current = content.rows.getOrNull(row) ?: return
            val place = places.getOrPut(current.id) { RowPlace() }
            val columns = SportsBoardDims.columns(current.big)
            place.first = place.first.coerceIn((column - columns + 1).coerceAtLeast(0), column)
                .coerceAtMost((current.cards.size - columns).coerceAtLeast(0))
            val step = cardStep(current.big)
            rowOffset = place.offset to place.first * step
            val left = SportsBoardDims.Left + (column - place.first) * step
            val cardTop = top(row) + SportsBoardDims.RowTitle
            val bottom = cardTop + SportsBoardDims.height(current.big)
            target = Rect(left, cardTop, left + cardWidth(current.big), bottom)
            val needed = bottom + (if (row < content.rows.lastIndex) SportsBoardDims.NextRow else SportsBoardDims.RowGap) - height
            // Always starts on a whole row, never halfway through the cards of one.
            val least = maxOf(scrollTo, needed) - 0.5f
            scrollTo = (0..row).map(::scrollStop).firstOrNull { it >= least } ?: scrollStop(row)
        }
        cursorLeft = target.left
        if (scope == null) return
        if (animate) {
            // One spring for everything: where the page moves, the ring stands still.
            scope.launch { scroll.animateTo(scrollTo, spring(1f, MoveStiffness, 0.1f)) }
            scope.launch { pillScroll.animateTo(pillsTo, spring(1f, MoveStiffness, 0.1f)) }
            scope.launch { ring.animateTo(target, spring(1f, MoveStiffness, Rect(0.1f, 0.1f, 0.1f, 0.1f))) }
            rowOffset?.let { (offset, to) -> scope.launch { offset.animateTo(to, spring(1f, MoveStiffness, 0.1f)) } }
        } else {
            scope.launch(start = CoroutineStart.UNDISPATCHED) { scroll.snapTo(scrollTo) }
            scope.launch(start = CoroutineStart.UNDISPATCHED) { pillScroll.snapTo(pillsTo) }
            scope.launch(start = CoroutineStart.UNDISPATCHED) { ring.snapTo(target) }
            rowOffset?.let { (offset, to) -> scope.launch(start = CoroutineStart.UNDISPATCHED) { offset.snapTo(to) } }
        }
    }

    internal fun attach(scope: CoroutineScope) {
        this.scope = scope
        settle(animate = false)
    }

    internal fun detach() { scope = null }

    companion object {
        const val Pills = -1
        const val PillDay = "day"
        private const val PillPeek = 44f
        private const val RowMargin = 6f
        private const val MoveStiffness = 1300f
    }
}

@Composable
internal fun SportsBoard(
    state: SportsBoardState,
    content: SportsBoardContent,
    art: SportsBoardArt,
    actions: SportsBoardActions,
    /** Changes when the page should take the cursor. */
    focusSignal: Int,
    active: Boolean,
    focusRequester: FocusRequester,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val measurer = rememberTextMeasurer(cacheSize = 256)
    val graphics = LocalGraphicsContext.current
    val painter = remember(density, rtl, graphics) { SportsBoardPainter(density, rtl, measurer, graphics) }
    DisposableEffect(painter) {
        state.measurePills = painter::layoutPills
        state.remeasure()
        onDispose { painter.release() }
    }
    val scope = rememberCoroutineScope()
    DisposableEffect(state) {
        state.attach(scope)
        onDispose { state.detach() }
    }
    SideEffect {
        state.measurePills = painter::layoutPills
        state.actions = actions
        painter.art = art
        state.update(content)
    }
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(focusSignal, active) {
        if (!active || focusSignal == 0) return@LaunchedEffect
        // A closing menu or the player's surface can hold on to it for a while.
        var kept = 0
        repeat(120) {
            if (focused) { if (++kept > 6) return@LaunchedEffect } else {
                kept = 0
                runCatching { focusRequester.requestFocus() }
            }
            withFrameNanos { }
        }
    }
    // Cards that are about to appear, one per frame.
    LaunchedEffect(state, painter) {
        snapshotFlow { Triple(state.row, state.column, state.content) }.collectLatest {
            for ((row, card) in painter.cardsToPrepare(state)) withFrameNanos { painter.prepare(row, card, state) }
        }
    }
    val ringAlpha = animateFloatAsState(if (focused) 1f else 0f, tween(140), label = "sports-ring")
    val keys = remember(state) { SportsBoardKeys(state) }
    keys.rtl = rtl
    Spacer(
        modifier
            .testTag("sports-board")
            .focusRequester(focusRequester)
            .onFocusChanged {
                if (it.isFocused && !focused) onFocused()
                focused = it.isFocused
            }
            .onKeyEvent(keys::onKey)
            .focusable()
            .semantics {
                contentDescription = state.pill()?.label ?: state.card()?.let { card ->
                    listOfNotNull(card.teams.joinToString(" – ") { it.name }.ifEmpty { card.title }, card.time, card.channel).joinToString(", ")
                }.orEmpty()
            }
            .pointerInput(state, painter) {
                detectTapGestures(
                    onTap = { if (painter.pointAt(state, it)) keys.select() },
                    onLongPress = { if (painter.pointAt(state, it)) keys.details() },
                )
            }
            .onSizeChanged { size: IntSize -> with(density) { state.resize(size.width.toDp().value, size.height.toDp().value) } }
            .graphicsLayer { clip = true }
            .drawBehind { with(painter) { draw(state, ringAlpha.value) } },
    )
}

internal class SportsBoardKeys(private val state: SportsBoardState) {
    var rtl = false
    private val ok = OkPress()

    fun select() {
        state.pill()?.let { state.actions?.onPill?.invoke(it.key) } ?: state.card()?.let { state.actions?.onGame?.invoke(it.key) }
    }

    fun details() {
        state.card()?.let { state.actions?.onDetails?.invoke(it.key) } ?: select()
    }

    fun onKey(event: KeyEvent): Boolean {
        val down = event.type == KeyEventType.KeyDown
        val repeat = guideKeyRepeat(event)
        val key = when {
            !rtl -> event.key
            event.key == Key.DirectionLeft -> Key.DirectionRight
            event.key == Key.DirectionRight -> Key.DirectionLeft
            else -> event.key
        }
        if (key == Key.DirectionCenter || key == Key.Enter || key == Key.NumPadEnter) return ok.onKey(down, repeat, ::select, ::details)
        if (!down) return false
        when (key) {
            Key.DirectionDown -> state.moveRows(1)
            Key.DirectionUp -> {
                val onPills = state.row == SportsBoardState.Pills
                if (!state.moveRows(-1)) {
                    if (repeat == 0) state.actions?.onExitUp?.invoke()
                } else if (!onPills && state.row == SportsBoardState.Pills) state.actions?.onTop?.invoke()
            }
            Key.DirectionRight -> state.moveColumns(1)
            Key.DirectionLeft -> if (!state.moveColumns(-1) && repeat == 0) state.actions?.onOpenCategories?.invoke()
            Key.Menu -> if (repeat == 0) details()
            else -> return false
        }
        return true
    }
}
