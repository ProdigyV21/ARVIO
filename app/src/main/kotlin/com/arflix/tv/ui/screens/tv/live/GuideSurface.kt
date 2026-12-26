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
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import com.arflix.tv.data.model.IptvNowNext
import com.arflix.tv.data.model.IptvProgram
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Everything the TV guide draws from. A new instance means something in it changed. */
internal class GuideContent(
    val channels: List<EnrichedChannel>,
    /** The list this belongs to: another group brings back its own place in the list. */
    val listKey: String,
    val now: Long,
    val guideOf: (EnrichedChannel) -> IptvNowNext?,
    val favorites: Set<String>,
    val remindedIds: Set<String>,
    /** Its guide is still being read, so nothing can be said about it yet. */
    val isLoading: (EnrichedChannel) -> Boolean,
    val playingId: String?,
)

/** What the cursor is on: the channel, and its programme when the guide has one. */
internal class GuideSelection(val channel: EnrichedChannel, val program: IptvProgram?, val live: Boolean, val loading: Boolean = false)

internal class GuideActions(
    /** [byViewer] is false when the page put the cursor there itself. */
    val onSelection: (GuideSelection, byViewer: Boolean) -> Unit,
    /** OK: watch it when it is on air, replay or remember it otherwise. */
    val onSelect: (GuideSelection) -> Unit,
    /** OK held down, or the Menu key. */
    val onMenu: (EnrichedChannel, fromKeyHold: Boolean) -> Unit,
    val onOpenCategories: () -> Unit,
    val onExitUp: () -> Unit,
    val onVisibleRows: (first: Int, last: Int) -> Unit,
)

private class GuidePlace(val channelId: String?, val row: Int, val top: Int)

/**
 * The TV guide: one surface with one cursor, instead of a focus target per programme.
 *
 * Every row is drawn once into two layers (its channel and its programmes). Moving through the
 * guide only moves those layers and the ring, so a step costs no composition and no layout; the
 * row that comes into view next is prepared ahead of time.
 *
 * Positions are in rows and minutes, so they do not depend on the size of the screen. The state is
 * kept outside the guide: full screen removes the guide, and it comes back exactly as it was.
 */
@Stable
internal class GuideSurfaceState(now: Long) {
    var content by mutableStateOf<GuideContent?>(null)
        private set
    var row by mutableIntStateOf(0)
        private set
    var top by mutableIntStateOf(0)
        private set
    /** Left edge of the timeline, always on a half hour. */
    var viewStart by mutableLongStateOf(guideHalfHour(now))
        private set
    /** The time column Up and Down stay in; null follows now. */
    private var anchor: Long? = null

    /** Minutes are counted from here: absolute times do not fit in a Float. */
    val origin: Long = guideHalfHour(now)
    val scroll = Animatable(Offset.Zero, Offset.VectorConverter)
    val ring = Animatable(Rect(0f, 0f, 30f, 1f), Rect.VectorConverter)

    internal var fullRows = 8
    internal var span: Long = 177L * GuideMinuteMs
    /** Minutes at the right edge that are faded out; the ring stays clear of them. */
    internal var edge: Float = 4f
    internal var scope: CoroutineScope? = null
    internal var actions: GuideActions? = null
    internal var handledSignal = 0

    private var indexById: Map<String, Int> = emptyMap()
    private var channelId: String? = null
    private var pendingChannelId: String? = null
    private var selectedId: String? = null
    /** Until the viewer moves, the cursor follows the channel the page starts with. */
    private var movedByViewer = false
    private val places = object : LinkedHashMap<String, GuidePlace>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, GuidePlace>?) = size > 24
    }
    private class CachedCells(val guide: IptvNowNext?, val now: Long, val cells: List<GuideCell>)
    private val cellCache = object : LinkedHashMap<String, CachedCells>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedCells>?) = size > 96
    }

    fun minutes(millis: Long): Float = ((millis - origin) / GuideMinuteMs.toDouble()).toFloat()

    fun cells(channel: EnrichedChannel): List<GuideCell> {
        val content = content ?: return emptyList()
        val guide = content.guideOf(channel)
        cellCache[channel.id]?.let { if (it.guide === guide && it.now == content.now) return it.cells }
        val fresh = guideCells(channel, guide, content.now)
        // A refresh usually brings the same programmes: keep the row that is drawn already.
        val cells = cellCache[channel.id]?.cells?.takeIf { it.sameAs(fresh) } ?: fresh
        cellCache[channel.id] = CachedCells(guide, content.now, cells)
        return cells
    }

    fun selection(): GuideSelection? {
        val content = content ?: return null
        val channel = content.channels.getOrNull(row) ?: return null
        val cell = cells(channel).let { it.getOrNull(it.cellAt(anchor)) }
        return GuideSelection(channel, cell?.program, cell?.live ?: true, loading = cell?.program == null && content.isLoading(channel))
    }

    /** New channels, guide data or minute. Keeps the cursor on its channel wherever that moved to. */
    fun update(next: GuideContent, selectedId: String?) {
        val previous = content
        if (previous === next) return
        val sameList = previous != null && previous.listKey == next.listKey
        if (previous != null && !sameList && previous.channels.isNotEmpty()) {
            places[previous.listKey] = GuidePlace(channelId, row, top)
        }
        if (previous?.channels !== next.channels) {
            indexById = HashMap<String, Int>(next.channels.size * 4 / 3 + 1).apply {
                next.channels.forEachIndexed { index, channel -> put(channel.id, index) }
            }
        }
        content = next
        if (next.channels.isEmpty()) {
            anchor = null
            return
        }
        val hadRows = sameList && previous!!.channels.isNotEmpty()
        when {
            hadRows && previous!!.channels === next.channels -> Unit
            hadRows -> {
                // Rows were added, removed or sorted: same picture, other row numbers.
                val target = channelId?.let(indexById::get) ?: row.coerceAtMost(next.channels.lastIndex)
                val shift = target - row
                row = target
                channelId = next.channels[target].id
                if (shift != 0) {
                    top = guideTopRow(top + shift, row, next.channels.size, fullRows)
                    snap()
                }
            }
            else -> {
                val place = places[next.listKey]
                val target = selectedId?.let(indexById::get)
                    ?: place?.channelId?.let(indexById::get)
                    ?: 0
                row = target
                channelId = next.channels[target].id
                anchor = null
                viewStart = guideHalfHour(next.now)
                val from = if (place != null && place.channelId == channelId) place.top else target - 1
                top = guideTopRow(from, row, next.channels.size, fullRows)
                snap()
            }
        }
        if (!sameList) movedByViewer = false
        val follows = !movedByViewer && selectedId != this.selectedId
        this.selectedId = selectedId
        pendingChannelId?.let { id -> if (id in indexById) jumpTo(id) }
        if (follows && selectedId != null && selectedId in indexById && selectedId != channelId) jumpTo(selectedId)
        if (anchor == null && viewStart != guideHalfHour(next.now)) settle()
        else if (previous?.now != next.now || previous?.guideOf !== next.guideOf) moveRing()
        report(byViewer = false)
    }

    /** Puts the cursor on what [id] shows now; waits for the channel when it is not loaded yet. */
    fun jumpTo(id: String) {
        val target = indexById[id]
        if (target == null) {
            pendingChannelId = id
            return
        }
        pendingChannelId = null
        val far = target < top - fullRows || target > top + 2 * fullRows
        moveTo(target, time = null, byViewer = false)
        // Flying past hundreds of rows says nothing; a short way does show where it went.
        if (far) {
            top = guideTopRow(target - 1, target, content?.channels?.size ?: 0, fullRows)
            snap()
        }
    }

    fun resize(rows: Int, spanMs: Long, edgeMinutes: Float) {
        if (rows == fullRows && spanMs == span && edgeMinutes == edge) return
        fullRows = rows
        span = spanMs
        edge = edgeMinutes
        val count = content?.channels?.size ?: return
        if (count == 0) return
        top = guideTopRow(top, row, count, fullRows)
        settle()
    }

    /** Up and Down. Returns false at the top of the list, and for Up in a group without channels. */
    fun moveRows(delta: Int): Boolean {
        val count = content?.channels?.size ?: 0
        if (count == 0) return delta > 0
        val target = (row + delta).coerceIn(0, count - 1)
        if (target == row) return delta > 0 || row > 0
        moveTo(target, anchor)
        return true
    }

    fun moveLater() {
        val cells = currentCells() ?: return
        val index = cells.nextFocusable(cells.cellAt(anchor), 1)
        if (index >= 0) moveTo(row, cells[index].anchor())
    }

    /** Returns false when there is nothing earlier to go to. */
    fun moveEarlier(): Boolean {
        val cells = currentCells() ?: return false
        val current = cells.cellAt(anchor)
        val previous = cells.nextFocusable(current, -1)
        return when {
            previous >= 0 -> { moveTo(row, cells[previous].anchor()); true }
            // Up or Down can end on a long programme that began before the column: first back to now.
            anchor != null -> { moveTo(row, null); true }
            else -> false
        }
    }

    /** Back from an earlier or later programme. Returns false when the cursor is on now already. */
    fun backToNow(): Boolean {
        if (anchor == null) return false
        moveTo(row, null)
        return true
    }

    fun moveTo(targetRow: Int, time: Long?, byViewer: Boolean = true) {
        val content = content ?: return
        val channel = content.channels.getOrNull(targetRow) ?: return
        row = targetRow
        channelId = channel.id
        anchor = time
        pendingChannelId = null
        top = guideTopRow(top, targetRow, content.channels.size, fullRows)
        if (byViewer) movedByViewer = true
        settle()
        report(byViewer)
        actions?.onVisibleRows?.invoke(top, (top + fullRows - 1).coerceAtMost(content.channels.lastIndex))
    }

    private fun report(byViewer: Boolean) {
        selection()?.let { actions?.onSelection?.invoke(it, byViewer) }
    }

    private fun GuideCell.anchor(): Long? = if (live) null else start

    private fun currentCells(): List<GuideCell>? = content?.channels?.getOrNull(row)?.let(::cells)

    private fun ringTarget(): Rect {
        val cells = currentCells()
        val cell = cells?.getOrNull(cells.cellAt(anchor))
        val viewLeft = minutes(viewStart)
        val viewRight = viewLeft + span / GuideMinuteMs - edge
        if (cell == null) return Rect(viewLeft, row.toFloat(), viewRight, row + 1f)
        val left = maxOf(minutes(cell.start), viewLeft)
        return Rect(left, row.toFloat(), minOf(minutes(cell.end), viewRight).coerceAtLeast(left + 2f), row + 1f)
    }

    private fun settle() {
        val content = content ?: return
        val cells = currentCells()
        val cell = cells?.getOrNull(cells.cellAt(anchor))
        if (cell != null) viewStart = guideViewStart(viewStart, cell, anchor == null, content.now, span)
        val scrollTo = Offset(minutes(viewStart), top.toFloat())
        val ringTo = ringTarget()
        val scope = scope
        if (scope == null) return
        // The same spring for both: while Down is held the ring stands still and the list moves.
        scope.launch { scroll.animateTo(scrollTo, spring(1f, MoveStiffness, Offset(0.02f, 0.002f))) }
        scope.launch { ring.animateTo(ringTo, spring(1f, MoveStiffness, Rect(0.02f, 0.002f, 0.02f, 0.002f))) }
    }

    private fun moveRing() {
        val target = ringTarget()
        if (target != ring.targetValue) settle()
    }

    private fun snap() {
        val scope = scope ?: return
        val scrollTo = Offset(minutes(viewStart), top.toFloat())
        val ringTo = ringTarget()
        // Undispatched, so no frame shows the new rows at the old place.
        scope.launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) { scroll.snapTo(scrollTo) }
        scope.launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) { ring.snapTo(ringTo) }
    }

    /** The guide is on screen (again): show where the cursor is, without a movement. */
    internal fun attach(scope: CoroutineScope) {
        this.scope = scope
        snap()
    }

    internal fun detach() { scope = null }

    private companion object {
        /** About 140 ms for a step. */
        const val MoveStiffness = 1300f
    }
}

@Composable
internal fun GuideSurface(
    state: GuideSurfaceState,
    content: GuideContent,
    /** The channel to start on in a group that was not open before. */
    selectedChannelId: String?,
    title: String,
    strings: GuideStrings,
    logos: GuideLogoSource,
    actions: GuideActions,
    metrics: GuideMetrics,
    /** Changes when the guide should take the cursor, on [focusChannelId] if there is one. */
    focusSignal: Int,
    focusChannelId: String?,
    active: Boolean,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val measurer = rememberTextMeasurer(cacheSize = 768)
    val graphics = LocalGraphicsContext.current
    val painter = remember(density, rtl, graphics, metrics) {
        GuidePainter(density, rtl, measurer, graphics, metrics)
    }
    DisposableEffect(painter) { onDispose { painter.release() } }

    val scope = rememberCoroutineScope()
    DisposableEffect(state) {
        state.attach(scope)
        onDispose { state.detach() }
    }
    SideEffect {
        state.actions = actions
        painter.strings = strings
        painter.logos = logos
        painter.title = title
        state.update(content, selectedChannelId)
    }

    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(focusSignal, active) {
        if (!active) return@LaunchedEffect
        // The player's surface or a closing menu can take the focus away, also long after this.
        // A few frames of patience: when the cursor leaves on purpose, [active] turns off first.
        var tries = 0
        while (true) {
            if (!focused) runCatching { focusRequester.requestFocus() }
            if (++tries < 40) repeat(3) { withFrameNanos { } } else delay(250)
            if (!focused) continue
            tries = 0
            snapshotFlow { focused }.first { !it }
            repeat(3) { withFrameNanos { } }
        }
    }
    LaunchedEffect(focusSignal) {
        // Coming back from full screen composes this again; that is not a new request.
        if (focusSignal == state.handledSignal) return@LaunchedEffect
        state.handledSignal = focusSignal
        if (focusChannelId != null) state.jumpTo(focusChannelId)
    }

    val ringAlpha = animateFloatAsState(if (active) 1f else 0f, tween(140), label = "guide-ring")
    var size by remember { mutableStateOf(IntSize.Zero) }
    LaunchedEffect(size, metrics, density) {
        if (size.height > 0) painter.layout(size)?.let { state.resize(it.fullRows, it.span, it.edge) }
    }
    // Rows that are about to appear, one per frame, so no step has to wait for its text.
    LaunchedEffect(state, painter) {
        snapshotFlow { Triple(state.row, state.viewStart, state.content) }.collectLatest { (_, _, shown) ->
            val count = shown?.channels?.size ?: return@collectLatest
            for (index in painter.rowsToPrepare(state.top, state.fullRows, count, near = true)) painter.prepare(state, index)
            // The cursor rests: also get what a few more steps would bring.
            delay(160)
            for (index in painter.rowsToPrepare(state.top, state.fullRows, count, near = false)) painter.prepare(state, index)
        }
    }

    val keys = remember(state) { GuideKeys(state) }
    keys.rtl = rtl
    Spacer(
        modifier
            .testTag("iptv-guide")
            .focusRequester(focusRequester)
            .onFocusChanged { focused = it.isFocused }
            .onKeyEvent(keys::onKey)
            .focusable()
            .semantics {
                val selection = state.selection()
                contentDescription = listOfNotNull(
                    selection?.channel?.name,
                    selection?.program?.title,
                    selection?.program?.let { painter.clock.range(it.startUtcMillis, it.endUtcMillis) },
                ).joinToString(", ")
            }
            .pointerInput(state, painter) {
                detectTapGestures(
                    onTap = { if (painter.pointAt(state, it)) state.selection()?.let { cell -> state.actions?.onSelect?.invoke(cell) } },
                    onLongPress = { if (painter.pointAt(state, it)) state.selection()?.let { cell -> state.actions?.onMenu?.invoke(cell.channel, false) } },
                )
            }
            .pointerInput(state) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.type != PointerEventType.Scroll) continue
                        val amount = event.changes.firstOrNull()?.scrollDelta?.y ?: 0f
                        if (amount != 0f) state.moveRows(if (amount > 0f) 3 else -3)
                    }
                }
            }
            .onSizeChanged { size = it }
            // Its own layer: a step in the guide must not draw the rest of the page again.
            .graphicsLayer { clip = true }
            .drawBehind { with(painter) { draw(state, ringAlpha.value) } },
    )
}

/** The remote. OK acts when it is released, so that holding it can mean something else. */
internal class GuideKeys(private val state: GuideSurfaceState) {
    var rtl = false
    private val ok = OkPress()

    fun onKey(event: KeyEvent): Boolean {
        val down = event.type == KeyEventType.KeyDown
        val key = when {
            !rtl -> event.key
            event.key == Key.DirectionLeft -> Key.DirectionRight
            event.key == Key.DirectionRight -> Key.DirectionLeft
            else -> event.key
        }
        if (key == Key.DirectionCenter || key == Key.Enter || key == Key.NumPadEnter) return ok.onKey(
            down, guideKeyRepeat(event),
            onShort = { state.selection()?.let { state.actions?.onSelect?.invoke(it) } },
            onHeld = { state.selection()?.let { state.actions?.onMenu?.invoke(it.channel, true) } },
        )
        if (!down) return false
        val held = guideKeyRepeat(event) > 0
        when (key) {
            Key.DirectionDown -> state.moveRows(1)
            // Holding Up stops at the first row; a new press leaves the guide.
            Key.DirectionUp -> if (!state.moveRows(-1) && !held) state.actions?.onExitUp?.invoke()
            Key.DirectionRight -> state.moveLater()
            Key.DirectionLeft -> if (!state.moveEarlier() && !held) state.actions?.onOpenCategories?.invoke()
            Key.PageDown, Key.ChannelDown -> state.moveRows(state.fullRows - 1)
            Key.PageUp, Key.ChannelUp -> state.moveRows(1 - state.fullRows)
            Key.Menu -> if (!held) state.selection()?.let { state.actions?.onMenu?.invoke(it.channel, false) }
            // Only from another time; otherwise the page decides what Back does.
            Key.Back, Key.Escape -> return state.backToNow()
            else -> return false
        }
        return true
    }
}

/** OK pressed or held. Tells them apart, and ignores a release whose press belonged to another screen. */
internal class OkPress {
    private var down = false
    private var held = false

    fun onKey(isDown: Boolean, repeat: Int, onShort: () -> Unit, onHeld: () -> Unit): Boolean {
        when {
            isDown && repeat == 0 -> {
                down = true
                held = false
            }
            isDown && down && !held -> {
                held = true
                onHeld()
            }
            !isDown && down -> {
                down = false
                if (!held) onShort()
            }
        }
        return true
    }
}

/** Sizes of the guide. Everything else follows from the width and height it gets. */
internal data class GuideMetrics(
    val rowHeight: Dp,
    val channelLeft: Dp,
    val channelWidth: Dp,
    val timelineLeft: Dp,
    val headerHeight: Dp,
    val minuteWidth: Dp,
    val endMargin: Dp,
)

internal class GuideStrings(
    val noGuide: String,
    val loadingGuide: String,
    val date: (Long) -> String,
)
