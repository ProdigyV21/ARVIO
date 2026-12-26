package com.arflix.tv.ui.screens.tv.live

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arflix.tv.R
import com.arflix.tv.data.model.IptvProgram

/** Read-only TV guide cells need no child layouts or graphics layers. */
@Composable
internal fun ChannelProgrammeCanvas(
    program: IptvProgram,
    width: Dp,
    rowHeight: Dp,
    isNow: Boolean,
    isPast: Boolean,
    isCatchupSupported: Boolean,
    contentStartOffsetPx: () -> Int,
    onClick: () -> Unit,
    modifier: Modifier,
    /** How much of an on-air programme has played (0..1); drawn as a thin bar. */
    nowProgress: Float = 0f,
    isReminded: Boolean = false,
) {
    val measurer = rememberTextMeasurer(cacheSize = 4)
    val cellText = guideCellText(rowHeight.value)
    val progressColor = liveAccent()
    val time = formatClock(program.startUtcMillis)
    val minutes = ((program.endUtcMillis - program.startUtcMillis) / 60_000L).coerceAtLeast(0)
    val duration = stringResource(R.string.live_label_duration_min, minutes)
    val badge = when {
        width < 150.dp -> null
        isPast && isCatchupSupported -> stringResource(R.string.live_badge_archive)
        else -> null
    }
    Box(modifier.height(rowHeight).width(width)
        .clearAndSetSemantics {
            this[SemanticsProperties.Text] = listOfNotNull(
                AnnotatedString(program.title), AnnotatedString(time),
                program.description?.takeIf { it.isNotBlank() }?.let(::AnnotatedString),
            )
            onClick { onClick(); true }
        }
        .drawWithCache {
            val x = 7.dp.toPx() + contentStartOffsetPx()
            val available = (size.width - x - 7.dp.toPx()).toInt().coerceAtLeast(1)
            val dimmed = isPast && !isCatchupSupported
            val titleColor = if (dimmed) LiveColors.Fg.copy(alpha = 0.55f) else LiveColors.Fg
            val badgeLayout = badge?.let {
                measurer.measure(it, LiveType.Badge.copy(fontSize = 8.5.sp, lineHeight = 10.sp))
            }
            val badgeWidth = badgeLayout?.let { it.size.width + 8.dp.toPx() } ?: 0f
            val titleX = if (badgeLayout != null) badgeWidth + 6.dp.toPx() else 0f
            val title = measurer.measure(program.title,
                LiveType.CellTitle.copy(color = titleColor, fontSize = cellText.title.sp, lineHeight = cellText.titleLine.sp),
                overflow = TextOverflow.Ellipsis, maxLines = guideCellTitleLines(width.value, rowHeight.value),
                constraints = Constraints(maxWidth = (available - titleX).toInt().coerceAtLeast(1)))
            val footer = if (width >= 120.dp) measurer.measure(
                "$time - ${formatClock(program.endUtcMillis)}",
                LiveType.TimeMono.copy(color = LiveColors.FgDim, fontSize = cellText.time.sp, lineHeight = cellText.timeLine.sp),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                constraints = Constraints(maxWidth = available)) else null
            onDrawBehind {
                val origin = Offset(1.dp.toPx(), 1.dp.toPx())
                val cellSize = Size((size.width - 2.dp.toPx()).coerceAtLeast(0f), (size.height - 2.dp.toPx()).coerceAtLeast(0f))
                val radius = CornerRadius(LiveDims.CellRadius.toPx())
                drawRoundRect(if (isNow) LiveColors.FocusBg else LiveColors.Panel, origin, cellSize, radius)
                if (isNow && nowProgress > 0f) drawLiveProgress(nowProgress, progressColor, LiveProgressBottom)
                if (isReminded) drawReminderDot(progressColor)
                val inset = cellText.insetDp.dp.toPx()
                if (badgeLayout != null) {
                    // Centred on the title's line.
                    val badgeHeight = badgeLayout.size.height + 1.dp.toPx()
                    val badgeTop = inset + (cellText.titleLine.sp.toPx() - badgeHeight) / 2f
                    drawRoundRect(LiveColors.PanelRaised,
                        Offset(x, badgeTop), Size(badgeWidth, badgeHeight), CornerRadius(3.dp.toPx()))
                    drawText(badgeLayout, color = LiveColors.FgDim,
                        topLeft = Offset(x + 4.dp.toPx(), badgeTop + 0.5.dp.toPx()))
                }
                // Two lines need the room above them to stay clear of the progress bar.
                drawText(title, topLeft = Offset(x + titleX, if (title.lineCount > 1) 1.dp.toPx() else inset))
                if (footer != null) drawText(footer, topLeft = Offset(x, size.height - inset - footer.size.height - cellText.timeLiftDp.dp.toPx()))
            }
        })
}

/**
 * A thin bar along the bottom of an on-air cell showing how much has played,
 * like TiviMate's guide. Drawn in the cell's own draw pass, so it adds no layout.
 */
internal fun androidx.compose.ui.graphics.drawscope.DrawScope.drawLiveProgress(
    progress: Float, color: androidx.compose.ui.graphics.Color, bottom: Dp,
) {
    val inset = 4.dp.toPx()
    val height = LiveProgressHeight.toPx()
    val track = (size.width - inset * 2).coerceAtLeast(0f)
    if (track <= 0f) return
    val top = size.height - bottom.toPx() - height
    drawRoundRect(color.copy(alpha = 0.18f), Offset(inset, top), Size(track, height), CornerRadius(height / 2f))
    val played = track * progress.coerceIn(0f, 1f)
    val left = guideLeft(inset, played, size.width, layoutDirection == LayoutDirection.Rtl)
    drawRoundRect(color.copy(alpha = 0.85f), Offset(left, top), Size(played, height), CornerRadius(height / 2f))
}

/** The bar sits right above the bottom edge of the cell, so it stays clear of the time line. */
internal val LiveProgressBottom = 1.5.dp
internal val LiveProgressHeight = 2.dp

/** A small dot in the top corner of a show that has a reminder, at the end of its title line. */
internal fun androidx.compose.ui.graphics.drawscope.DrawScope.drawReminderDot(color: androidx.compose.ui.graphics.Color) {
    val radius = 3.dp.toPx()
    val fromStart = size.width - 6.dp.toPx() - radius * 2
    val left = guideLeft(fromStart, radius * 2, size.width, layoutDirection == LayoutDirection.Rtl)
    drawCircle(color, radius, Offset(left + radius, 6.dp.toPx() + radius))
}

/** Share of [program] that has played at [nowMillis], or 0 when it isn't on air. */
internal fun liveProgrammeProgress(program: IptvProgram, nowMillis: Long): Float {
    val span = program.endUtcMillis - program.startUtcMillis
    if (span <= 0L || nowMillis < program.startUtcMillis || nowMillis >= program.endUtcMillis) return 0f
    return ((nowMillis - program.startUtcMillis).toFloat() / span).coerceIn(0f, 1f)
}
