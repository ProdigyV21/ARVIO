package com.arflix.tv.ui.screens.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arflix.tv.ui.theme.MotionDialog as Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Text
import com.arflix.tv.R
import com.arflix.tv.ui.screens.watchlist.OledControl
import kotlinx.coroutines.delay

/** Row value for the Home banner setting: the shown kinds in order, or Off. */
@Composable
fun homeBillboardSummary(config: HomeBillboardConfig): String =
    if (config.shown.isEmpty()) stringResource(R.string.off)
    else config.shown.map { netflixBillboardKindLabel(it) }.joinToString(", ")

/** Settings > Interface > Home banner: switch each kind of slide on or off and set the order. */
@Composable
fun HomeBillboardSettingsDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val config by remember(context) { HomeBillboardPrefs.config(context) }.collectAsState()
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(80); runCatching { first.requestFocus() } }
    // Per kind: its switch, Up and Down. A moved kind keeps focus on the button that moved it.
    val requesters = remember { HomeBillboardKind.entries.associateWith { List(3) { FocusRequester() } } }
    var focusTarget by remember { mutableStateOf<Pair<HomeBillboardKind, Int>?>(null) }
    LaunchedEffect(config.order, focusTarget) {
        val (kind, button) = focusTarget ?: return@LaunchedEffect
        delay(16)
        runCatching { requesters.getValue(kind)[button].requestFocus() }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
      // Dims the page behind, so the top bar does not show through.
      Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.72f)), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 640.dp).fillMaxWidth(0.92f)
                .clip(RoundedCornerShape(16.dp)).background(Color(0xFF141414)).padding(22.dp)
                .testTag("home-billboard-dialog")
        ) {
            Text(stringResource(R.string.home_billboard_setting), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(stringResource(R.string.home_billboard_dialog_desc), color = Color.LightGray, fontSize = 13.sp)
            Spacer(Modifier.height(14.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                config.order.forEachIndexed { index, kind ->
                    val on = kind in config.enabled
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OledControl(
                            label = netflixBillboardKindLabel(kind),
                            selected = on,
                            trailingIcon = if (on) Icons.Outlined.Check else null,
                            modifier = Modifier.weight(1f)
                                .focusRequester(if (index == 0) first else requesters.getValue(kind)[0])
                                .testTag("home-billboard-kind-${kind.id}"),
                            onClick = { HomeBillboardPrefs.update(context) { it.toggled(kind) } }
                        )
                        OledControl(
                            label = stringResource(R.string.home_billboard_move_up),
                            icon = Icons.Filled.KeyboardArrowUp,
                            modifier = Modifier.focusRequester(requesters.getValue(kind)[1]).testTag("home-billboard-up-${kind.id}"),
                            onClick = {
                                HomeBillboardPrefs.update(context) { it.moved(kind, -1) }
                                focusTarget = kind to 1
                            }
                        )
                        OledControl(
                            label = stringResource(R.string.home_billboard_move_down),
                            icon = Icons.Filled.KeyboardArrowDown,
                            modifier = Modifier.focusRequester(requesters.getValue(kind)[2]).testTag("home-billboard-down-${kind.id}"),
                            onClick = {
                                HomeBillboardPrefs.update(context) { it.moved(kind, 1) }
                                focusTarget = kind to 2
                            }
                        )
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            OledControl(stringResource(R.string.news_done), selected = true, onClick = onDismiss)
        }
      }
    }
}
