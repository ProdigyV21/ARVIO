package com.arflix.tv.ui.components.setup

import androidx.compose.ui.graphics.vector.ImageVector

/** One page of a form: a step of adding a TV list, a home server or an add-on, or a page on its own. */
internal class SetupPage(
    /** Another id is another page: the focus starts again on [firstFocus]. */
    val id: String,
    /** What the steps are for, in the corner. */
    val label: String,
    /** The step this page belongs to, from 0; [SINGLE_PAGE] when there are no steps. */
    val step: Int,
    val title: String,
    val about: String = "",
    val mood: SetupMood = SetupMood.NONE,
    val cards: List<SetupCard> = emptyList(),
    val facts: List<SetupFact> = emptyList(),
    val fields: List<SetupField> = emptyList(),
    val rows: List<SetupRow> = emptyList(),
    val buttons: List<SetupButton> = emptyList(),
    /** Shown as a code for the camera of a phone. */
    val code: String = "",
    /** What the page is waiting for, while there is nothing to do here. */
    val waiting: String = "",
    /** A quiet line next to the buttons. */
    val note: String = "",
    val firstFocus: String? = null,
    val steps: Int = SETUP_STEPS,
)

internal const val SETUP_STEPS = 3
internal const val SINGLE_PAGE = -1

internal enum class SetupMood { NONE, BUSY, GOOD, PROBLEM }

internal class SetupCard(
    val id: String,
    val icon: ImageVector,
    val title: String,
    val about: String,
    /** An extra way in, drawn quieter than the choices. */
    val extra: Boolean = false,
    val onClick: () -> Unit,
)

internal class SetupFact(val value: String, val label: String)

internal enum class SetupTextKind { TEXT, ADDRESS, NUMBER }

internal class SetupField(
    val id: String,
    val label: String,
    val value: String,
    val hint: String = "",
    val kind: SetupTextKind = SetupTextKind.TEXT,
    /** Shown as dots. */
    val hidden: Boolean = false,
    val multiline: Boolean = false,
    /** Already found to be right. */
    val good: Boolean = false,
    /** A line of explanation under the label. */
    val help: String = "",
    val onChange: (String) -> Unit,
)

internal sealed interface SetupRow {
    val id: String
    val title: String

    class Choice(override val id: String, override val title: String, val value: String, val onClick: () -> Unit) : SetupRow
    class Switch(override val id: String, override val title: String, val on: Boolean, val onToggle: () -> Unit) : SetupRow
}

internal class SetupButton(val id: String, val text: String, val main: Boolean = false, val onClick: () -> Unit)

/** What the remote can stand on, line by line: cards and buttons side by side, everything else under each other. */
internal fun setupLines(page: SetupPage): List<List<String>> = buildList {
    if (page.cards.isNotEmpty()) add(page.cards.map { it.id })
    page.fields.forEach { add(listOf(it.id)) }
    page.rows.forEach { add(listOf(it.id)) }
    if (page.buttons.isNotEmpty()) add(page.buttons.map { it.id })
}

internal enum class SetupMove { UP, DOWN, LEFT, RIGHT }

/** Where [move] goes from [from]; it stays where it is at an edge. */
internal fun nextSetupFocus(lines: List<List<String>>, from: String?, move: SetupMove): String? {
    val line = lines.indexOfFirst { from in it }
    if (line < 0) return lines.firstOrNull()?.firstOrNull()
    val column = lines[line].indexOf(from)
    return when (move) {
        SetupMove.UP, SetupMove.DOWN -> {
            val next = lines.getOrNull(if (move == SetupMove.UP) line - 1 else line + 1) ?: return from
            if (next.size == lines[line].size) next[column] else next.first()
        }
        SetupMove.LEFT -> lines[line].getOrNull(column - 1) ?: from
        SetupMove.RIGHT -> lines[line].getOrNull(column + 1) ?: from
    }
}
