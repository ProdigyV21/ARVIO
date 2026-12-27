package com.arflix.tv.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.window.DialogProperties
import com.arflix.tv.R
import com.arflix.tv.data.model.Addon
import com.arflix.tv.data.repository.HomeServerConnection
import com.arflix.tv.ui.components.setup.SetupInputs
import com.arflix.tv.ui.components.setup.SetupPage
import com.arflix.tv.ui.components.setup.SetupPhoneCard
import com.arflix.tv.ui.components.setup.SetupScreen
import com.arflix.tv.ui.theme.MotionDialog
import com.arflix.tv.util.LocalDeviceType

/** The open form: a new home server, or another login for [connection]. */
internal class ServerForm(val connection: HomeServerConnection? = null)

/** Connects a home server, or signs in to [connection] again. */
@Composable
internal fun ServerSetupHost(connection: HomeServerConnection?, viewModel: SettingsViewModel, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val touch = LocalDeviceType.current.isTouchDevice()
    val setup = remember {
        ServerSetup(
            start = connection?.let(::serverDraftOf),
            scope = scope,
            signIn = viewModel.serverSignIn(connection),
            close = onDismiss,
        )
    }
    SourceFormDialog(
        page = serverPage(setup, LocalConfiguration.current.locales[0], if (touch) ({ openExternalUrl(context, it) }) else null),
        touch = touch,
        onBack = setup::back,
    )
}

/** Adds an add-on. */
@Composable
internal fun AddonFormHost(viewModel: SettingsViewModel, onSetUp: (Addon) -> Unit, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val touch = LocalDeviceType.current.isTouchDevice()
    val form = remember {
        AddonForm(scope = scope, find = { viewModel.findAddon(it) }, install = viewModel::installFoundAddon, close = onDismiss)
    }
    SourceFormDialog(
        page = addonFormPage(
            form,
            AddonFormActions(
                touch = touch,
                locale = LocalConfiguration.current.locales[0],
                clipboard = if (clipboard.hasText()) ({ clipboard.getText()?.text.orEmpty() }) else null,
                onSetUp = onSetUp,
                onDone = onDismiss,
            ),
        ),
        touch = touch,
        onBack = form::back,
    )
}

@Composable
private fun SourceFormDialog(page: SetupPage, touch: Boolean, onBack: () -> Unit) {
    val inputs = remember { SetupInputs() }
    val back = {
        // An open keyboard takes the first Back itself, so this one is meant for the page.
        inputs.close()
        onBack()
    }
    MotionDialog(
        onDismissRequest = back,
        properties = DialogProperties(dismissOnClickOutside = false, usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        SetupScreen(
            page = page,
            touch = touch,
            inputs = inputs,
            onBack = back,
            backLabel = stringResource(R.string.back),
            side = if (touch) null else { modifier: Modifier -> SetupPhoneCard(page, messageLabel = null, onMessage = { false }, modifier = modifier) },
        )
    }
}
