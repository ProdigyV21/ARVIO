package com.arflix.tv.ui.screens.settings

import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.arflix.tv.R
import com.arflix.tv.ui.components.MobileSettingsRow
import com.arflix.tv.ui.components.SettingsRow
import com.arflix.tv.ui.components.SettingsToggleRow
import com.arflix.tv.ui.screens.player.dubbing.local.LocalDub
import com.arflix.tv.ui.screens.tv.live.dubbing.LiveDubPrefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Settings > Language > AI dubbing: its Google key, apart from the one of the AI subtitles. */
internal const val LIVE_DUB_KEY_ROW = 92

/** Settings > Language > AI dubbing: the dub this device makes itself, off until somebody wants it. */
internal object LocalDubRow {
    const val ID = 93

    /** Only where that dub can run. The lists of rows know no context, so whoever shows them has it checked first. */
    var isShown = false

    fun check(context: Context) {
        isShown = LocalDub.isFastEnough(context)
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    fun toggle(context: Context) {
        val app = context.applicationContext
        scope.launch { LiveDubPrefs.toggleLocal(app) }
    }
}

@Composable
internal fun LocalDubTvRow(isFocused: Boolean, modifier: Modifier) {
    val context = LocalContext.current
    SettingsToggleRow(
        title = stringResource(R.string.local_dubbing_title),
        subtitle = stringResource(R.string.local_dubbing_desc),
        isEnabled = rememberIsLocalDubOn(),
        isFocused = isFocused,
        onToggle = { LocalDubRow.toggle(context) },
        modifier = modifier,
    )
}

@Composable
internal fun LocalDubMobileRow(showDivider: Boolean) {
    val context = LocalContext.current
    MobileSettingsRow(
        title = stringResource(R.string.local_dubbing_title),
        subtitle = stringResource(R.string.local_dubbing_desc),
        value = "",
        toggleChecked = rememberIsLocalDubOn(),
        showDivider = showDivider,
        onClick = { LocalDubRow.toggle(context) },
    )
}

@Composable
private fun rememberIsLocalDubOn(): Boolean {
    val context = LocalContext.current.applicationContext
    val isOn by remember(context) { LiveDubPrefs.isLocalOnFlow(context) }.collectAsState(initial = false)
    return isOn
}

/** Its form, which the row shows itself: a window of its own, that takes the keys while it is open. */
internal var isLiveDubKeyFormOpen by mutableStateOf(false)

@Composable
internal fun LiveDubKeyTvRow(isFocused: Boolean, modifier: Modifier) {
    SettingsRow(
        Icons.Default.VpnKey,
        stringResource(R.string.live_dubbing_key_title),
        stringResource(R.string.live_dubbing_key_desc),
        maskAiApiKey(rememberLiveDubKey(), stringResource(R.string.ai_key_not_set)),
        isFocused,
        { isLiveDubKeyFormOpen = true },
        modifier,
    )
    if (isLiveDubKeyFormOpen) LiveDubKeyForm()
}

@Composable
internal fun LiveDubKeyMobileRow(showDivider: Boolean) {
    MobileSettingsRow(
        title = stringResource(R.string.live_dubbing_key_title),
        subtitle = stringResource(R.string.live_dubbing_key_desc),
        value = maskAiApiKey(rememberLiveDubKey(), stringResource(R.string.ai_key_not_set)),
        isToggle = false,
        showDivider = showDivider,
        onClick = { isLiveDubKeyFormOpen = true },
    )
    if (isLiveDubKeyFormOpen) LiveDubKeyForm()
}

@Composable
private fun rememberLiveDubKey(): String {
    val context = LocalContext.current.applicationContext
    val key by remember(context) { LiveDubPrefs.freeKeyFlow(context) }.collectAsState(initial = "")
    return key
}

@Composable
private fun LiveDubKeyForm() {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val saved = rememberLiveDubKey()
    var typed by remember { mutableStateOf("") }
    val save = { key: String ->
        scope.launch {
            LiveDubPrefs.setFreeKey(context, key)
            isLiveDubKeyFormOpen = false
        }
    }
    InputModal(
        title = stringResource(R.string.live_dubbing_key_title),
        supportingText = stringResource(R.string.live_dubbing_key_help),
        fields = listOf(
            InputField(stringResource(R.string.ai_api_key_title), typed, placeholder = "AIzaSy...", onValueChange = { typed = it }),
        ),
        onRemove = if (saved.isEmpty()) null else ({ save("") }),
        onConfirm = { if (typed.isBlank()) isLiveDubKeyFormOpen = false else save(typed) },
        onDismiss = { isLiveDubKeyFormOpen = false },
    )
}
