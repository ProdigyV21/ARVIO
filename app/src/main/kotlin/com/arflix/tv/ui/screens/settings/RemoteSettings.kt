package com.arflix.tv.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arflix.tv.R
import com.arflix.tv.remote.rememberRemote
import com.arflix.tv.ui.components.setup.SINGLE_PAGE
import com.arflix.tv.ui.components.setup.SetupButton
import com.arflix.tv.ui.components.setup.SetupFact
import com.arflix.tv.ui.components.setup.SetupInputs
import com.arflix.tv.ui.components.setup.SetupPage
import com.arflix.tv.ui.components.setup.SetupRow
import com.arflix.tv.ui.components.setup.SetupScreen
import com.arflix.tv.ui.theme.MotionDialog
import com.arflix.tv.util.DeviceIpAddress
import com.arflix.tv.util.LocalDeviceType

/** Lets phones control this device: the two switches, and the code that pairs a phone. */
@Composable
internal fun RemoteDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val control = rememberRemote().remoteControl()
    val home by control.homeEnabled.collectAsStateWithLifecycle()
    val cloud by control.cloudEnabled.collectAsStateWithLifecycle()
    val port by control.port.collectAsStateWithLifecycle()
    val token by control.token.collectAsStateWithLifecycle()
    val code by control.pairing.code.collectAsStateWithLifecycle()
    var unpaired by remember { mutableStateOf(false) }
    val address = remember(port) { port?.let { p -> DeviceIpAddress.get(context)?.let { "http://$it:$p" } } }
    // The digits count only while they can be read here.
    DisposableEffect(control) {
        control.pairing.open()
        onDispose { control.pairing.close() }
    }
    val inputs = remember { SetupInputs() }
    MotionDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(dismissOnClickOutside = false, usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        SetupScreen(
            page = SetupPage(
                id = "remote", label = "", step = SINGLE_PAGE,
                title = stringResource(R.string.remote_title),
                about = stringResource(
                    when {
                        !home -> R.string.remote_about_off
                        address == null -> R.string.remote_no_network
                        else -> R.string.remote_about_on
                    }
                ),
                code = if (home && address != null) "$address/#$token" else "",
                facts = if (home && address != null) listOf(
                    // Isolated left-to-right, so an address keeps its order in RTL text.
                    SetupFact("\u2066${address.removePrefix("http://")}\u2069", stringResource(R.string.remote_address)),
                    SetupFact("\u2066${code.orEmpty().chunked(3).joinToString(" ")}\u2069", stringResource(R.string.remote_code)),
                ) else emptyList(),
                rows = listOf(
                    SetupRow.Switch("home", stringResource(R.string.remote_home_switch), home) { control.setHomeEnabled(!home) },
                    SetupRow.Switch("cloud", stringResource(R.string.remote_cloud_switch), cloud) { control.setCloudEnabled(!cloud) },
                ),
                buttons = listOfNotNull(
                    SetupButton("done", stringResource(R.string.setup_done), main = true, onClick = onDismiss),
                    SetupButton("unpair", stringResource(R.string.remote_unpair_all)) { control.unpairAll(); unpaired = true }.takeIf { home },
                ),
                note = stringResource(if (unpaired) R.string.remote_unpaired_all else R.string.remote_note),
                // Further down the page the code would start half out of sight.
                firstFocus = if (home) "done" else "home",
            ),
            touch = LocalDeviceType.current.isTouchDevice(),
            inputs = inputs,
            onBack = onDismiss,
            backLabel = stringResource(R.string.back),
        )
    }
}
