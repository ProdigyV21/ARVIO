package com.arflix.tv.ui.components.setup

import android.content.Context
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PriorityHigh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arflix.tv.ui.components.QrCodeImage
import com.arflix.tv.ui.screens.settings.isRepeatedSettingsSelect
import com.arflix.tv.ui.skin.resolveAccentColor
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.BackgroundDark
import com.arflix.tv.ui.theme.InterHeadingFontFamily
import com.arflix.tv.ui.theme.Pink
import com.arflix.tv.ui.theme.SuccessGreen
import com.arflix.tv.ui.theme.TextPrimary
import com.arflix.tv.ui.theme.TextSecondary
import com.arflix.tv.ui.theme.WarningOrange

/**
 * A full-screen page of a step-by-step form. With a remote [page] is walked by its lines
 * ([setupLines]); on a phone it scrolls and is tapped. [side] stands next to the fields on TV,
 * for the code that opens the same fields on a phone.
 */
@Composable
internal fun SetupScreen(
    page: SetupPage,
    touch: Boolean,
    inputs: SetupInputs,
    onBack: () -> Unit,
    backLabel: String,
    /** False while something else stands over the page and has the remote. */
    hasFocus: Boolean = true,
    side: (@Composable (Modifier) -> Unit)? = null,
) {
    val lines = setupLines(page)
    var focused by remember(page.id) { mutableStateOf(page.firstFocus ?: lines.firstOrNull()?.firstOrNull()) }
    val root = remember { FocusRequester() }
    // The keyboard takes the focus away; when it closes the remote needs it back here.
    LaunchedEffect(page.id, inputs.editing == null, hasFocus) { if (inputs.editing == null && hasFocus) root.requestFocus() }
    // A page without fields never needs the keyboard the page before it left open.
    val view = LocalView.current
    LaunchedEffect(page.id) {
        if (page.fields.isEmpty()) (view.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)?.hideSoftInputFromWindow(view.windowToken, 0)
    }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    val leaveField = { field: SetupField, move: SetupMove? ->
        val next = nextSetupFocus(lines, field.id, move ?: SetupMove.DOWN)
        focused = next
        // "Next" on the keyboard goes on typing in the next field; the last one closes it.
        if (move == null && next != field.id && page.fields.any { it.id == next }) inputs.edit(next!!) else inputs.close()
    }
    val activate = { id: String? ->
        page.cards.firstOrNull { it.id == id }?.onClick?.invoke()
        page.fields.firstOrNull { it.id == id }?.let { inputs.edit(it.id) }
        when (val row = page.rows.firstOrNull { it.id == id }) {
            is SetupRow.Choice -> row.onClick()
            is SetupRow.Switch -> row.onToggle()
            null -> Unit
        }
        page.buttons.firstOrNull { it.id == id }?.onClick?.invoke()
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BackgroundDark)
            .focusRequester(root)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (inputs.editing != null) return@onPreviewKeyEvent false
                if (isRepeatedSettingsSelect(event)) return@onPreviewKeyEvent true
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val move = when (event.key) {
                    Key.Back, Key.Escape -> { onBack(); return@onPreviewKeyEvent true }
                    Key.Enter, Key.DirectionCenter, Key.NumPadEnter -> { activate(focused); return@onPreviewKeyEvent true }
                    Key.DirectionUp -> SetupMove.UP
                    Key.DirectionDown -> SetupMove.DOWN
                    Key.DirectionLeft -> if (rtl) SetupMove.RIGHT else SetupMove.LEFT
                    Key.DirectionRight -> if (rtl) SetupMove.LEFT else SetupMove.RIGHT
                    else -> return@onPreviewKeyEvent false
                }
                focused = nextSetupFocus(lines, focused, move)
                true
            },
    ) {
        if (touch) TouchPage(page, inputs, onBack, backLabel, leaveField) else TvPage(page, focused, inputs, leaveField, side)
    }
}

@Composable
private fun TvPage(
    page: SetupPage,
    focused: String?,
    inputs: SetupInputs,
    onLeaveField: (SetupField, SetupMove?) -> Unit,
    side: (@Composable (Modifier) -> Unit)?,
) {
    val keyboard = keyboardIsOpen()
    var wasOpen by remember { mutableStateOf(false) }
    // Back closes the keyboard; the remote is then on the field again instead of inside it.
    LaunchedEffect(keyboard) {
        if (wasOpen && !keyboard) inputs.close()
        wasOpen = keyboard
    }
    val typing = keyboard && inputs.editing != null
    Column(Modifier.fillMaxSize().imePadding().padding(horizontal = 84.dp).padding(top = 44.dp, bottom = if (typing) 8.dp else 40.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            StepDots(page)
            Spacer(Modifier.weight(1f))
            Text(page.label, style = small(), color = TextSecondary)
        }
        Spacer(Modifier.height(20.dp))
        SetupHeading(page, touch = false)
        Spacer(Modifier.height(18.dp))
        Row(Modifier.fillMaxWidth().weight(1f)) {
            // A new page starts at its top again.
            val scroll = remember(page.id) { ScrollState(0) }
            Column(Modifier.weight(1f).verticalScroll(scroll)) {
                if (page.cards.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        page.cards.forEach { TvCard(it, it.id == focused, Modifier.weight(1f).fillMaxHeight()) }
                    }
                }
                if (page.code.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(if (page.rows.isEmpty()) 212.dp else 180.dp).clip(RoundedCornerShape(16.dp)).background(Color.White).padding(14.dp)) {
                            QrCodeImage(page.code, sizePx = 512, modifier = Modifier.fillMaxSize())
                        }
                        Column(Modifier.weight(1f).padding(start = 32.dp)) {
                            page.facts.forEach { BigFact(it) }
                            Waiting(page.waiting)
                        }
                    }
                    if (page.rows.isNotEmpty()) Spacer(Modifier.height(16.dp))
                } else {
                    if (page.facts.isNotEmpty()) FactRow(page.facts, Modifier.padding(bottom = 14.dp))
                    Waiting(page.waiting)
                }
                SetupFields(page.fields, focused, touch = false, inputs, onLeaveField)
                SetupRows(page.rows, focused, touch = false)
            }
            // Its own box, there or not: the fields keep their place when it comes and goes.
            Box {
                if (side != null && page.fields.isNotEmpty()) side(Modifier.padding(start = 32.dp).width(212.dp))
            }
        }
        // The keyboard leaves little room: only the field that is typed in matters then.
        if (!typing && (page.buttons.isNotEmpty() || page.note.isNotEmpty())) {
            Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                page.buttons.forEach { button ->
                    SetupPill(button, button.id == focused, touch = false)
                    Spacer(Modifier.width(12.dp))
                }
                Text(
                    page.note,
                    style = small(),
                    color = TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(start = if (page.buttons.isEmpty()) 0.dp else 12.dp),
                )
            }
        }
    }
}

@Composable
private fun TouchPage(
    page: SetupPage,
    inputs: SetupInputs,
    onBack: () -> Unit,
    backLabel: String,
    onLeaveField: (SetupField, SetupMove?) -> Unit,
) {
    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth().widthIn(max = 620.dp).padding(horizontal = 8.dp).height(56.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onBack), contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, backLabel, tint = TextPrimary)
            }
            Text(page.label, style = heading(18), color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val scroll = remember(page.id) { ScrollState(0) }
        Column(Modifier.widthIn(max = 620.dp).fillMaxWidth().weight(1f).verticalScroll(scroll).padding(horizontal = 18.dp)) {
            Spacer(Modifier.height(6.dp))
            StepDots(page)
            if (page.step != SINGLE_PAGE) Spacer(Modifier.height(16.dp))
            SetupHeading(page, touch = true)
            Spacer(Modifier.height(18.dp))
            page.cards.forEach { TouchCard(it) }
            if (page.waiting.isEmpty()) page.facts.chunked(2).forEach { FactRow(it, Modifier.padding(bottom = 10.dp), columns = 2) }
            else page.facts.forEach { BigFact(it) }
            if (page.facts.isNotEmpty()) Spacer(Modifier.height(6.dp))
            Waiting(page.waiting)
            if (page.waiting.isNotEmpty() && page.fields.isNotEmpty()) Spacer(Modifier.height(18.dp))
            SetupFields(page.fields, null, touch = true, inputs, onLeaveField)
            SetupRows(page.rows, null, touch = true)
            if (page.note.isNotEmpty()) Text(page.note, style = small(), color = TextSecondary, modifier = Modifier.padding(top = 12.dp))
            Spacer(Modifier.height(16.dp))
        }
        if (page.buttons.isNotEmpty()) {
            Column(
                Modifier.widthIn(max = 620.dp).fillMaxWidth().padding(horizontal = 18.dp).padding(top = 8.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                page.buttons.forEach { SetupPill(it, focused = false, touch = true, Modifier.fillMaxWidth()) }
            }
        }
    }
}

@Composable
private fun StepDots(page: SetupPage) {
    if (page.step == SINGLE_PAGE) return
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(page.steps) { index ->
            val color = if (index <= page.step) Color.White else Color.White.copy(alpha = 0.24f)
            Box(Modifier.size(width = if (index == page.step) 20.dp else 7.dp, height = 7.dp).background(color, CircleShape))
        }
    }
}

@Composable
private fun SetupHeading(page: SetupPage, touch: Boolean) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MoodIcon(page.mood)
            Text(
                page.title,
                style = heading(if (touch) 22 else 28),
                color = TextPrimary,
                maxLines = if (touch) 3 else 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
            )
        }
        if (page.about.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Text(page.about, style = ArflixTypography.body, color = TextSecondary, maxLines = if (page.step == SINGLE_PAGE) 8 else if (touch) 6 else 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun MoodIcon(mood: SetupMood) {
    when (mood) {
        SetupMood.NONE -> return
        SetupMood.BUSY -> CircularProgressIndicator(Modifier.size(24.dp), color = TextPrimary, strokeWidth = 2.5.dp)
        SetupMood.GOOD, SetupMood.PROBLEM -> {
            val good = mood == SetupMood.GOOD
            Box(Modifier.size(26.dp).background(if (good) SuccessGreen else WarningOrange, CircleShape), contentAlignment = Alignment.Center) {
                Icon(if (good) Icons.Default.Check else Icons.Default.PriorityHigh, null, tint = Color.Black, modifier = Modifier.size(18.dp))
            }
        }
    }
    Spacer(Modifier.width(12.dp))
}

@Composable
private fun TvCard(card: SetupCard, focused: Boolean, modifier: Modifier) {
    Column(
        modifier
            .setupSurface(focused, 16.dp)
            .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = card.onClick)
            .heightIn(min = 150.dp)
            .padding(20.dp),
    ) {
        Icon(card.icon, null, tint = TextPrimary, modifier = Modifier.size(28.dp))
        Spacer(Modifier.height(16.dp))
        Text(card.title, style = heading(17), color = TextPrimary)
        Spacer(Modifier.height(6.dp))
        Text(card.about, style = small(), color = TextSecondary)
    }
}

@Composable
private fun TouchCard(card: SetupCard) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
            .clip(shape)
            .then(if (card.extra) Modifier.border(1.dp, Color.White.copy(alpha = 0.18f), shape) else Modifier.background(SURFACE))
            .clickable(role = Role.Button, onClick = card.onClick)
            .heightIn(min = 72.dp)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(card.icon, null, tint = TextPrimary, modifier = Modifier.size(26.dp))
        Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            Text(card.title, style = heading(16), color = TextPrimary)
            Spacer(Modifier.height(2.dp))
            Text(card.about, style = small(), color = TextSecondary)
        }
        if (!card.extra) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = TextSecondary)
    }
}

@Composable
private fun FactRow(facts: List<SetupFact>, modifier: Modifier, columns: Int = facts.size) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        facts.forEach { fact ->
            Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(SURFACE).padding(horizontal = 16.dp, vertical = 12.dp)) {
                Text(fact.value, style = heading(20), color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(fact.label, style = small(), color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        repeat(columns - facts.size) { Spacer(Modifier.weight(1f)) }
    }
}

/** Something to read across the room and type elsewhere. */
@Composable
private fun BigFact(fact: SetupFact) {
    Column(Modifier.padding(bottom = 18.dp)) {
        Text(fact.label, style = small(), color = TextSecondary)
        Text(fact.value, style = heading(40).copy(letterSpacing = 4.sp), color = TextPrimary, maxLines = 1)
    }
}

@Composable
private fun Waiting(text: String) {
    if (text.isEmpty()) return
    Row(verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(18.dp), color = TextSecondary, strokeWidth = 2.dp)
        Text(text, style = small(), color = TextSecondary, modifier = Modifier.padding(start = 12.dp))
    }
}

@Composable
private fun SetupFields(
    fields: List<SetupField>,
    focused: String?,
    touch: Boolean,
    inputs: SetupInputs,
    onLeaveField: (SetupField, SetupMove?) -> Unit,
) {
    fields.forEachIndexed { index, field ->
        // A field keeps its text and keyboard when the ones around it change.
        key(field.id) {
            val lit = if (touch) inputs.editing == field.id else field.id == focused
            Column(Modifier.fillMaxWidth().revealWhen(lit).padding(bottom = 14.dp)) {
                Text(field.label, style = small(), color = TextSecondary, modifier = Modifier.padding(start = 2.dp, bottom = 6.dp))
                if (field.help.isNotEmpty()) Text(field.help, style = small(), color = TextSecondary.copy(alpha = 0.75f), modifier = Modifier.padding(start = 2.dp, bottom = 6.dp))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .setupSurface(lit, 12.dp, outlined = true)
                        .clickable(remember { MutableInteractionSource() }, indication = null) { inputs.edit(field.id) }
                        .height(if (field.multiline) 74.dp else if (touch) 50.dp else 44.dp)
                        .padding(horizontal = 14.dp, vertical = if (field.multiline) 10.dp else 0.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SetupTextInput(field, inputs, index == fields.lastIndex, { onLeaveField(field, it) }, Modifier.weight(1f))
                    if (field.good) Icon(Icons.Default.Check, null, tint = SuccessGreen, modifier = Modifier.padding(start = 10.dp).size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun SetupRows(rows: List<SetupRow>, focused: String?, touch: Boolean) {
    if (rows.isEmpty()) return
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(SURFACE)) {
        rows.forEachIndexed { index, row ->
            if (index > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.07f)))
            val lit = row.id == focused
            val press = when (row) {
                is SetupRow.Choice -> Modifier.clickable(role = Role.Button, onClick = row.onClick)
                is SetupRow.Switch -> Modifier.toggleable(row.on, role = Role.Switch) { row.onToggle() }
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .revealWhen(lit)
                    .then(if (lit) Modifier.setupSurface(true, 14.dp) else Modifier)
                    .then(press)
                    .heightIn(min = if (touch) 54.dp else 42.dp)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(row.title, style = ArflixTypography.body.copy(fontSize = if (touch) 15.sp else 14.sp), color = TextPrimary, modifier = Modifier.weight(1f).padding(vertical = 6.dp))
                Spacer(Modifier.width(12.dp))
                when (row) {
                    is SetupRow.Choice -> {
                        Text(row.value, style = ArflixTypography.body, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = if (touch) 170.dp else 320.dp))
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = TextSecondary, modifier = Modifier.padding(start = 6.dp).size(20.dp))
                    }
                    is SetupRow.Switch -> SetupSwitch(row.on)
                }
            }
        }
    }
}

@Composable
internal fun SetupSwitch(on: Boolean) {
    Box(
        Modifier.size(width = 40.dp, height = 24.dp).background(if (on) SuccessGreen else Color.White.copy(alpha = 0.20f), CircleShape).padding(3.dp),
        contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(Modifier.size(18.dp).background(Color.White, CircleShape))
    }
}

@Composable
private fun SetupPill(button: SetupButton, focused: Boolean, touch: Boolean, modifier: Modifier = Modifier) {
    val accent = resolveAccentColor(fallback = Pink)
    // The ring stands around the button with a gap, so it also shows on a white one.
    Box(
        modifier
            .border(2.dp, if (focused) accent else Color.Transparent, CircleShape)
            .padding(if (touch) 0.dp else 4.dp)
            .clip(CircleShape)
            .background(if (button.main) Color.White else Color.White.copy(alpha = 0.12f))
            .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = button.onClick)
            .heightIn(min = if (touch) 50.dp else 36.dp)
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            button.text,
            style = heading(if (touch) 15 else 14),
            color = if (button.main) Color.Black else TextPrimary,
            maxLines = 1,
        )
    }
}

private val SURFACE = Color.White.copy(alpha = 0.06f)

@Composable
private fun Modifier.setupSurface(focused: Boolean, corner: Dp, outlined: Boolean = false): Modifier {
    val shape = RoundedCornerShape(corner)
    val accent = resolveAccentColor(fallback = Pink)
    return clip(shape)
        .background(if (focused) Color.White.copy(alpha = 0.12f) else SURFACE)
        .then(
            when {
                focused -> Modifier.border(2.dp, accent, shape)
                outlined -> Modifier.border(1.dp, Color.White.copy(alpha = 0.12f), shape)
                else -> Modifier
            }
        )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Modifier.revealWhen(lit: Boolean): Modifier {
    val requester = remember { BringIntoViewRequester() }
    LaunchedEffect(lit) { if (lit) requester.bringIntoView() }
    return bringIntoViewRequester(requester)
}

private fun heading(size: Int) = ArflixTypography.cardTitle.copy(
    fontFamily = InterHeadingFontFamily, fontWeight = FontWeight.SemiBold, fontSize = size.sp, lineHeight = (size * 1.28f).sp, letterSpacing = if (size > 20) (-0.3).sp else 0.sp,
)

private fun small() = ArflixTypography.caption.copy(fontSize = 12.sp, lineHeight = 17.sp, letterSpacing = 0.sp)
