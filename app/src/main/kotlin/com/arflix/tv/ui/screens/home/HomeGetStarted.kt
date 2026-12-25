package com.arflix.tv.ui.screens.home

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arflix.tv.ui.theme.MotionDialog as Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.arflix.tv.R
import com.arflix.tv.data.model.AddonType
import com.arflix.tv.data.repository.HomeServerRepository
import com.arflix.tv.data.repository.IptvRepository
import com.arflix.tv.data.repository.StreamRepository
import com.arflix.tv.ui.theme.BackgroundElevated
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

/**
 * ARVIO ships without content, so a profile with no source at all is shown, once, where to add
 * one (TV playlist, addon or home server). Never shown again for that profile after a choice,
 * "Later", or once any source exists.
 */
@HiltViewModel
class HomeGetStartedViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val streamRepository: StreamRepository,
    private val iptvRepository: IptvRepository,
    private val homeServerRepository: HomeServerRepository,
) : ViewModel() {
    private val _visible = MutableStateFlow(false)
    val visible = _visible.asStateFlow()
    private var profileId: String? = null
    private var checkJob: Job? = null

    fun check(profileId: String) {
        if (profileId == this.profileId) return
        this.profileId = profileId
        _visible.value = false
        checkJob?.cancel()
        checkJob = viewModelScope.launch {
            if (withContext(Dispatchers.IO) { prefs().getBoolean(doneKey(profileId), false) }) return@launch
            // A signed-in user's sources arrive from the cloud shortly after start: wait for them.
            delay(SETTLE_MS)
            val hasSource = withTimeoutOrNull(5_000) { hasAnySource() }
            if (hasSource == null) return@launch
            if (hasSource) markDone(profileId) else _visible.value = true
        }
    }

    fun dismiss() {
        _visible.value = false
        profileId?.let(::markDone)
    }

    private suspend fun hasAnySource(): Boolean {
        val addons = streamRepository.installedAddons.first()
        if (addons.any { it.isEnabled && it.type != AddonType.SUBTITLE && it.type != AddonType.METADATA }) return true
        if (iptvRepository.hasAnyConfiguredSource(iptvRepository.observeConfig().first())) return true
        return homeServerRepository.connections.first().isNotEmpty()
    }

    private fun prefs() = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun markDone(profileId: String) {
        viewModelScope.launch(Dispatchers.IO) { prefs().edit().putBoolean(doneKey(profileId), true).apply() }
    }

    private fun doneKey(profileId: String) = "${KEY_DONE}_$profileId"

    private companion object {
        const val PREFS = "arvio_get_started"
        const val KEY_DONE = "sources_prompt_done"
        const val SETTLE_MS = 4_000L
    }
}

/**
 * [profileId] is null while no profile is active, or one that isn't asked (kids).
 * [onOpenSettings] gets a settings section id: "iptv", "stremio" or "home_server".
 */
@Composable
fun HomeGetStartedPrompt(
    profileId: String?,
    onOpenSettings: (String) -> Unit,
    viewModel: HomeGetStartedViewModel = hiltViewModel(),
) {
    LaunchedEffect(profileId) { profileId?.let(viewModel::check) }
    val visible by viewModel.visible.collectAsStateWithLifecycle()
    if (profileId == null || !visible) return
    val firstOption = remember { FocusRequester() }
    fun choose(section: String) {
        viewModel.dismiss()
        onOpenSettings(section)
    }
    Dialog(onDismissRequest = viewModel::dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.padding(16.dp).widthIn(max = 560.dp),
            shape = RoundedCornerShape(20.dp),
            color = BackgroundElevated,
            contentColor = Color.White,
        ) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(stringResource(R.string.get_started_title), fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.get_started_body), fontSize = 15.sp, color = Color.White.copy(alpha = 0.75f))
                Spacer(Modifier.size(6.dp))
                GetStartedOption(
                    icon = Icons.Default.LiveTv,
                    title = stringResource(R.string.get_started_iptv_title),
                    subtitle = stringResource(R.string.get_started_iptv_desc),
                    modifier = Modifier.focusRequester(firstOption),
                    onClick = { choose("iptv") },
                )
                GetStartedOption(
                    icon = Icons.Default.Extension,
                    title = stringResource(R.string.get_started_addons_title),
                    subtitle = stringResource(R.string.get_started_addons_desc),
                    onClick = { choose("stremio") },
                )
                GetStartedOption(
                    icon = Icons.Default.Storage,
                    title = stringResource(R.string.get_started_server_title),
                    subtitle = stringResource(R.string.get_started_server_desc),
                    onClick = { choose("home_server") },
                )
                Spacer(Modifier.size(4.dp))
                Text(stringResource(R.string.get_started_footer), fontSize = 13.sp, color = Color.White.copy(alpha = 0.6f))
                GetStartedLater(onClick = viewModel::dismiss)
            }
        }
        LaunchedEffect(Unit) { runCatching { firstOption.requestFocus() } }
    }
}

@Composable
private fun GetStartedOption(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val content = if (focused) Color.Black else Color.White
    Row(
        modifier
            .fillMaxWidth()
            .background(if (focused) Color.White else Color.White.copy(alpha = 0.06f), RoundedCornerShape(14.dp))
            .border(1.dp, Color.White.copy(alpha = if (focused) 0f else 0.10f), RoundedCornerShape(14.dp))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(26.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = content, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = content.copy(alpha = 0.7f), fontSize = 13.sp)
        }
        Icon(Icons.Default.ChevronRight, contentDescription = null, tint = content.copy(alpha = 0.6f))
    }
}

@Composable
private fun GetStartedLater(onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Text(
            stringResource(R.string.get_started_later),
            color = if (focused) Color.Black else Color.White,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .background(if (focused) Color.White else Color.Transparent, RoundedCornerShape(50))
                .clickable(interactionSource = interaction, indication = null, onClick = onClick)
                .padding(horizontal = 18.dp, vertical = 10.dp),
        )
    }
}
