package com.arflix.tv.ui.screens.settings.usenet

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.arflix.tv.R
import com.arflix.tv.data.usenet.NewznabIndexer
import com.arflix.tv.data.usenet.UsenetServerConfig
import com.arflix.tv.ui.screens.settings.InputField
import com.arflix.tv.ui.screens.settings.InputModal
import com.arflix.tv.ui.screens.settings.ToggleField
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.ErrorRed
import com.arflix.tv.ui.theme.SuccessGreen
import com.arflix.tv.ui.theme.TextPrimary
import com.arflix.tv.ui.theme.TextSecondary
import com.arflix.tv.ui.theme.appBackgroundDark
import com.arflix.tv.util.LocalDeviceType

/**
 * Settings > Usenet: the user's news server (provider) and Newznab indexers. Both are needed:
 * the indexer finds NZBs for a title, the provider serves the articles they list.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun UsenetSettingsScreen(
    onBack: () -> Unit,
    showHeader: Boolean = true,
    viewModel: UsenetSettingsViewModel = hiltViewModel()
) {
    val settings by viewModel.settings.collectAsState()
    val serverCheck by viewModel.serverCheck.collectAsState()
    val indexerChecks by viewModel.indexerChecks.collectAsState()
    val isMobile = LocalDeviceType.current.isTouchDevice()

    var editServer by remember { mutableStateOf(false) }
    // null = closed, "" = new indexer, else the id being edited.
    var editIndexerId by remember { mutableStateOf<String?>(null) }

    if (showHeader && !editServer && editIndexerId == null) BackHandler { onBack() }

    val firstRow = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (!isMobile) runCatching { firstRow.requestFocus() } }

    val rootModifier = if (showHeader) Modifier.fillMaxSize().background(appBackgroundDark()) else Modifier.fillMaxWidth()
    val padding = if (isMobile && !showHeader) PaddingValues(horizontal = 20.dp, vertical = 8.dp) else PaddingValues(horizontal = 32.dp, vertical = 24.dp)

    Box(modifier = rootModifier) {
        // Embedded in the phone settings page, the page scrolls already: a second scroller would be
        // measured with unbounded height and crash.
        Column(
            modifier = if (showHeader) {
                Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
            } else {
                Modifier.fillMaxWidth().padding(padding)
            },
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (showHeader) {
                Row(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.ArrowBack,
                        contentDescription = stringResource(R.string.back),
                        tint = TextPrimary,
                        modifier = Modifier.clickable { onBack() }.padding(end = 16.dp)
                    )
                    Text(text = stringResource(R.string.usenet_title), style = ArflixTypography.sectionTitle, color = TextPrimary)
                }
            }
            Text(
                text = stringResource(R.string.usenet_intro),
                style = ArflixTypography.caption.copy(fontSize = 13.sp),
                color = TextSecondary,
                modifier = Modifier.widthIn(max = 720.dp)
            )
            Spacer(Modifier.height(6.dp))

            UsenetRow(
                title = stringResource(R.string.usenet_enabled),
                value = stringResource(if (settings.enabled) R.string.on else R.string.off),
                modifier = Modifier.focusRequester(firstRow),
                onClick = { viewModel.setEnabled(!settings.enabled) }
            )

            SectionLabel(stringResource(R.string.usenet_provider))
            val server = settings.server
            UsenetRow(
                title = server?.let { "${it.host}:${it.port}" } ?: stringResource(R.string.usenet_provider_not_set),
                subtitle = server?.let {
                    listOfNotNull(
                        if (it.ssl) "SSL" else null,
                        it.username.takeIf { u -> u.isNotBlank() },
                        stringResource(R.string.usenet_connections_count, it.connections)
                    ).joinToString(" · ")
                }.orEmpty(),
                value = stringResource(if (server == null) R.string.usenet_set_up else R.string.usenet_edit),
                onClick = { editServer = true }
            )
            if (server != null) {
                UsenetRow(
                    title = stringResource(R.string.usenet_test_connection),
                    subtitle = checkText(serverCheck),
                    subtitleColor = checkColor(serverCheck),
                    value = "",
                    onClick = { viewModel.testServer() }
                )
            }

            SectionLabel(stringResource(R.string.usenet_indexers))
            settings.indexers.forEach { idx ->
                val check = indexerChecks[idx.id] ?: UsenetCheck.Idle
                UsenetRow(
                    title = idx.name,
                    subtitle = checkText(check).ifBlank { idx.url },
                    subtitleColor = checkColor(check),
                    value = stringResource(R.string.usenet_edit),
                    onClick = { editIndexerId = idx.id }
                )
            }
            UsenetRow(
                title = stringResource(R.string.usenet_add_indexer),
                value = "+",
                onClick = { editIndexerId = "" }
            )

            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.usenet_note_supported),
                style = ArflixTypography.caption.copy(fontSize = 12.sp),
                color = TextSecondary.copy(alpha = 0.75f),
                modifier = Modifier.widthIn(max = 720.dp)
            )
            Spacer(Modifier.height(24.dp))
        }

        if (editServer) ServerDialog(
            initial = settings.server,
            onSave = { viewModel.saveServer(it); editServer = false },
            onDismiss = { editServer = false }
        )
        editIndexerId?.let { id ->
            IndexerDialog(
                initial = settings.indexers.firstOrNull { it.id == id },
                onSave = { name, url, key ->
                    viewModel.saveIndexer(id.ifBlank { null }, name, url, key)
                    editIndexerId = null
                },
                onDismiss = { editIndexerId = null }
            )
        }
    }
}

@Composable
private fun checkText(check: UsenetCheck): String = when (check) {
    UsenetCheck.Idle -> ""
    UsenetCheck.Running -> stringResource(R.string.usenet_checking)
    UsenetCheck.Ok -> stringResource(R.string.usenet_check_ok)
    is UsenetCheck.Failed -> check.message
}

private fun checkColor(check: UsenetCheck): Color = when (check) {
    UsenetCheck.Ok -> SuccessGreen
    is UsenetCheck.Failed -> ErrorRed
    else -> TextSecondary
}

@Composable
private fun ServerDialog(initial: UsenetServerConfig?, onSave: (UsenetServerConfig) -> Unit, onDismiss: () -> Unit) {
    var host by remember { mutableStateOf(initial?.host.orEmpty()) }
    var port by remember { mutableStateOf((initial?.port ?: 563).toString()) }
    var ssl by remember { mutableStateOf(initial?.ssl ?: true) }
    var user by remember { mutableStateOf(initial?.username.orEmpty()) }
    var pass by remember { mutableStateOf(initial?.password.orEmpty()) }
    var conns by remember { mutableStateOf((initial?.connections ?: 8).toString()) }
    InputModal(
        title = stringResource(R.string.usenet_provider),
        supportingText = stringResource(R.string.usenet_provider_help),
        phoneInput = true,
        fields = listOf(
            InputField(stringResource(R.string.usenet_label_host), host, placeholder = "news.example.com", onValueChange = { host = it }),
            InputField(stringResource(R.string.usenet_label_port), port, placeholder = "563", numeric = true, onValueChange = { port = it.filter(Char::isDigit) }),
            InputField(stringResource(R.string.settings_label_username), user, onValueChange = { user = it }),
            InputField(stringResource(R.string.settings_label_password), pass, isSecret = true, onValueChange = { pass = it }),
            InputField(stringResource(R.string.usenet_label_connections), conns, placeholder = "8", helper = stringResource(R.string.usenet_connections_help), numeric = true, onValueChange = { conns = it.filter(Char::isDigit) })
        ),
        toggleFields = listOf(
            ToggleField(stringResource(R.string.usenet_label_ssl), ssl) { on ->
                ssl = on
                // Follow the usual ports when the user hasn't picked their own.
                if (port == "563" && !on) port = "119" else if (port == "119" && on) port = "563"
            }
        ),
        onConfirm = {
            val h = host.trim().removePrefix("nntps://").removePrefix("nntp://").substringBefore('/')
            if (h.isNotBlank()) {
                onSave(
                    UsenetServerConfig(
                        host = h,
                        port = port.toIntOrNull()?.takeIf { it in 1..65535 } ?: if (ssl) 563 else 119,
                        ssl = ssl,
                        username = user.trim(),
                        password = pass,
                        connections = (conns.toIntOrNull() ?: 8).coerceIn(1, 50)
                    )
                )
            } else onDismiss()
        },
        onDismiss = onDismiss
    )
}

@Composable
private fun IndexerDialog(initial: NewznabIndexer?, onSave: (String, String, String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var url by remember { mutableStateOf(initial?.url.orEmpty()) }
    var key by remember { mutableStateOf(initial?.apiKey.orEmpty()) }
    InputModal(
        title = stringResource(if (initial == null) R.string.usenet_add_indexer else R.string.usenet_edit_indexer),
        supportingText = stringResource(R.string.usenet_indexer_help) +
            if (initial != null) "\n\n" + stringResource(R.string.usenet_indexer_remove_hint) else "",
        phoneInput = true,
        fields = listOf(
            InputField(stringResource(R.string.usenet_label_indexer_name), name, placeholder = "My indexer", onValueChange = { name = it }),
            InputField(stringResource(R.string.usenet_label_indexer_url), url, placeholder = "https://api.indexer.example", onValueChange = { url = it }),
            InputField(stringResource(R.string.usenet_label_api_key), key, isSecret = true, onValueChange = { key = it })
        ),
        onConfirm = {
            if (url.isBlank() && initial == null) onDismiss() else onSave(name.trim(), url.trim(), key.trim())
        },
        onDismiss = onDismiss
    )
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text.uppercase(),
        style = ArflixTypography.label.copy(fontSize = 12.sp, letterSpacing = 1.sp),
        color = TextSecondary,
        modifier = Modifier.padding(top = 14.dp, bottom = 2.dp)
    )
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun UsenetRow(
    title: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String = "",
    subtitleColor: Color = TextSecondary
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 900.dp)
            .onFocusChanged { focused = it.isFocused }
            .background(if (focused) Color.White else Color.White.copy(alpha = 0.05f), shape)
            .border(1.dp, Color.White.copy(alpha = if (focused) 0f else 0.08f), shape)
            .clickable { onClick() }
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = ArflixTypography.cardTitle.copy(fontSize = 15.sp),
                color = if (focused) Color.Black else TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = ArflixTypography.caption.copy(fontSize = 12.sp),
                    color = if (focused) Color.Black.copy(alpha = 0.7f) else subtitleColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (value.isNotBlank()) {
            Text(
                text = value,
                style = ArflixTypography.label.copy(fontSize = 13.sp),
                color = if (focused) Color.Black else TextSecondary,
                modifier = Modifier.padding(start = 12.dp)
            )
        }
    }
}
