package com.arflix.tv.ui.screens.tv.live

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.SettingsInputAntenna
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.arflix.tv.R
import com.arflix.tv.data.repository.IptvConfig
import com.arflix.tv.data.repository.StalkerPortalSupport
import com.arflix.tv.ui.theme.ErrorRed
import com.arflix.tv.ui.theme.WarningOrange
import com.arflix.tv.ui.focus.mirrorHorizontalForRtl

data class TvProviderFilter(
    val id: String,
    val label: String,
    val count: Int,
)

data class PlaylistCategorySection(
    val id: String,
    val label: String,
    val count: Int,
    val categories: List<LiveCategory>,
)

fun buildPlaylistCategorySections(
    config: IptvConfig,
    categories: List<LiveCategory>,
    hiddenGroups: Set<String> = emptySet(),
): List<PlaylistCategorySection> {
    val playlists = config.playlists
        .asSequence()
        .filter { it.enabled && it.id.isNotBlank() }
        .distinctBy { it.id }
        .toList()
    val knownPlaylistIds = playlists.mapTo(HashSet()) { it.id }
    val configuredSections = playlists.mapNotNull { playlist ->
        val providerCategories = categories
            .filter { it.playlistId == playlist.id }
            .filterNot { category ->
                val groupName = category.playlistGroupName ?: category.label
                val playlistId = category.playlistId ?: playlist.id
                (playlistId.isNotBlank() && com.arflix.tv.data.model.PlaylistGroupKey.build(playlistId, groupName) in hiddenGroups) ||
                    groupName in hiddenGroups ||
                    category.label in hiddenGroups
            }
        providerCategories.takeIf { it.isNotEmpty() }?.let {
            PlaylistCategorySection(
                id = playlist.id,
                label = playlist.name.ifBlank { playlist.id },
                count = it.sumOf(LiveCategory::count),
                categories = it,
            )
        }
    }
    val unmatchedSections = categories
        .filter { category -> category.playlistId.isNullOrBlank() || category.playlistId !in knownPlaylistIds }
        .filterNot { category ->
            val groupName = category.playlistGroupName ?: category.label
            val playlistId = category.playlistId.orEmpty()
            (playlistId.isNotBlank() && com.arflix.tv.data.model.PlaylistGroupKey.build(playlistId, groupName) in hiddenGroups) ||
                groupName in hiddenGroups ||
                category.label in hiddenGroups
        }
        .groupBy { category -> category.playlistId?.takeIf { it.isNotBlank() } ?: "other" }
        .entries
        .sortedWith(compareBy<Map.Entry<String, List<LiveCategory>>> { if (it.key.startsWith("stalker")) 0 else 1 }.thenBy { it.key })
        .mapNotNull { (sourceId, sourceCategories) ->
            if (sourceCategories.isEmpty()) return@mapNotNull null
            // Multi-portal Stalker ids look like "stalker1"/"stalker2" (see
            // StalkerPortalSupport), not the legacy single-portal "stalker" - look
            // up the name the user configured for that portal before falling back
            // to a generic capitalized id.
            val stalkerPortalName = config.stalkerPortals
                .firstOrNull { it.id == sourceId }
                ?.name
                ?.takeIf { it.isNotBlank() }
                ?: config.addonSources.firstOrNull { it.id == sourceId }?.name?.let { name ->
                    // A playlist can carry the add-on's name (an M3U called "PenguPlay").
                    if (config.playlists.any { it.name.trim().equals(name.trim(), ignoreCase = true) }) "$name (add-on)" else name
                }
            PlaylistCategorySection(
                id = "source:$sourceId",
                label = when {
                    stalkerPortalName != null -> stalkerPortalName
                    sourceId == "stalker" -> "Stalker"
                    sourceId == "other" -> "Other sources"
                    else -> sourceId.replaceFirstChar { it.uppercase() }
                },
                count = sourceCategories.sumOf(LiveCategory::count),
                categories = sourceCategories,
            )
        }
    val sections = configuredSections + unmatchedSections
    return sections.takeIf { it.size > 1 }.orEmpty()
}

data class PlaybackDiagnostic(
    val title: String,
    val detail: String,
    val severity: PlaybackDiagnosticSeverity = PlaybackDiagnosticSeverity.Info,
)

enum class PlaybackDiagnosticSeverity {
    Info,
    Warning,
    Error,
}

fun buildTvProviderFilters(
    config: IptvConfig,
    channels: List<EnrichedChannel>,
    playlistGroupCounts: List<Triple<String, String, Int>> = emptyList(),
): List<TvProviderFilter> {
    val enabledPlaylists = config.playlists
        .filter { it.enabled && it.importLiveTv != false && it.id.isNotBlank() }
        .distinctBy { it.id }
    val enabledPortals = config.stalkerPortals
        .filter { it.enabled && it.importLiveTv != false && it.id.isNotBlank() }
        .distinctBy { it.id }
    val addonSources = config.addonSources.distinctBy { it.id }
    val knownIds = (enabledPlaylists.map { it.id } + enabledPortals.map { it.id } + addonSources.map { it.id }).toHashSet()
    val pagedCounts = playlistGroupCounts
        .asSequence()
        .filter { (playlistId, _, count) ->
            (playlistId in knownIds || playlistId.removePrefix("source:") in knownIds) && count > 0
        }
        .groupingBy { (playlistId, _, _) -> playlistId.removePrefix("source:") }
        .fold(0) { total, (_, _, count) -> total + count }
    val loadedCounts =
        channels
            .mapNotNull { channelPlaylistId(it, knownIds) }
            .groupingBy { it.removePrefix("source:") }
            .eachCount()
    // Partial page counts must not suppress another source already present in memory.
    val counts = loadedCounts + pagedCounts
    // An add-on without channels (games only) is not a Live TV source.
    val channelAddons = addonSources.filter { (counts[it.id] ?: 0) > 0 }
    if (enabledPlaylists.size + enabledPortals.size + channelAddons.size <= 1) return emptyList()

    return buildList {
        add(TvProviderFilter("all", "All providers", counts.values.sum()))
        enabledPlaylists.forEach { playlist ->
            val count = counts[playlist.id] ?: 0
            add(TvProviderFilter(playlist.id, playlist.name.ifBlank { playlist.id }, count))
        }
        enabledPortals.forEach { portal ->
            val count = counts[portal.id] ?: counts["source:${portal.id}"] ?: 0
            add(TvProviderFilter(portal.id, portal.name.ifBlank { portal.id }, count))
        }
        // A playlist can carry the add-on's name (an M3U called "PenguPlay"); tell them apart.
        val playlistNames = (enabledPlaylists.map { it.name.trim() } + enabledPortals.map { it.name.trim() })
            .mapTo(HashSet()) { it.lowercase() }
        channelAddons.forEach { addon ->
            val label = if (addon.name.trim().lowercase() in playlistNames) "${addon.name} (add-on)" else addon.name
            add(TvProviderFilter(addon.id, label, counts[addon.id] ?: 0))
        }
    }
}

fun providerMatches(channel: EnrichedChannel, providerId: String, config: IptvConfig): Boolean {
    if (providerId == "all") return true
    val targetId = providerId.removePrefix("source:")
    val knownIds = (config.playlists.filter { it.enabled && it.id.isNotBlank() }.map { it.id } +
        config.stalkerPortals.filter { it.enabled && it.id.isNotBlank() }.map { it.id } +
        config.addonSources.map { it.id }).toHashSet()
    val chPlId = channelPlaylistId(channel, knownIds)
    return chPlId == providerId || chPlId == targetId
}

/** The playlist (or portal) a channel came from, or null when it cannot be told. */
fun playlistIdOf(channel: EnrichedChannel, config: IptvConfig): String? {
    val knownIds = (config.playlists.filter { it.enabled && it.id.isNotBlank() }.map { it.id } +
        config.stalkerPortals.filter { it.enabled && it.id.isNotBlank() }.map { it.id } +
        config.addonSources.map { it.id }).toHashSet()
    return channelPlaylistId(channel, knownIds)
}

fun providerMatcher(providerId: String, config: IptvConfig): (EnrichedChannel) -> Boolean {
    if (providerId == "all") return { true }
    val targetId = providerId.removePrefix("source:")
    val knownIds = (config.playlists.filter { it.enabled && it.id.isNotBlank() }.map { it.id } +
        config.stalkerPortals.filter { it.enabled && it.id.isNotBlank() }.map { it.id } +
        config.addonSources.map { it.id }).toHashSet()
    return { channel ->
        val chPlId = channelPlaylistId(channel, knownIds)
        chPlId == providerId || chPlId == targetId
    }
}

private fun channelPlaylistId(channel: EnrichedChannel, knownIds: Set<String>): String? {
    val stalkerId = StalkerPortalSupport.playlistIdFromChannelId(channel.id)
    if (stalkerId in knownIds) return stalkerId
    val prefix = channel.id.substringBefore(':', missingDelimiterValue = "")
    if (prefix in knownIds) return prefix
    val rawPrefix = prefix.removePrefix("source:")
    return rawPrefix.takeIf { it in knownIds }
}

fun variantGroupKey(channel: EnrichedChannel): String {
    return channel.source.variantKey
        ?.trim()
        ?.takeIf { it.isNotBlank() }
        ?: channel.source.epgId
            ?.trim()
            ?.lowercase()
            ?.takeIf { it.isNotBlank() }
        ?: channel.id
}

fun buildVariantGroups(channels: List<EnrichedChannel>): Map<String, List<EnrichedChannel>> {
    // Keep IPTV channel rows exactly as the provider supplied them. Collapsing
    // variants hides provider-specific HD/SD/catchup rows and mixes playlists,
    // which makes EPG and catchup selection unpredictable.
    return emptyMap()
}

fun collapseChannelVariants(
    channels: List<EnrichedChannel>,
    variantGroups: Map<String, List<EnrichedChannel>>,
): List<EnrichedChannel> {
    if (variantGroups.isEmpty()) return channels
    val emitted = HashSet<String>()
    return buildList(channels.size) {
        channels.forEach { channel ->
            val key = variantGroupKey(channel)
            val group = variantGroups[key]
            if (group == null) {
                add(channel)
            } else if (emitted.add(key)) {
                add(group.first())
            }
        }
    }
}

fun displayChannelIdFor(
    channelId: String?,
    allChannelsById: Map<String, EnrichedChannel>,
    variantGroups: Map<String, List<EnrichedChannel>>,
): String? {
    val channel = channelId?.let(allChannelsById::get) ?: return channelId
    return variantGroups[variantGroupKey(channel)]?.firstOrNull()?.id ?: channel.id
}

fun variantCountFor(channel: EnrichedChannel, variantGroups: Map<String, List<EnrichedChannel>>): Int {
    return variantGroups[variantGroupKey(channel)]?.size ?: 1
}

private fun Quality.rank(): Int = when (this) {
    Quality.K4 -> 4
    Quality.FHD -> 3
    Quality.HD -> 2
    Quality.SD -> 1
    Quality.UNKNOWN -> 0
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun ProviderSelector(
    providers: List<TvProviderFilter>,
    selectedId: String,
    onSelect: (String) -> Unit,
    focusRequester: FocusRequester? = null,
    onMoveUp: () -> Unit = {},
    onMoveDown: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    if (providers.size <= 1) return
    var focusedId by remember { mutableStateOf<String?>(null) }
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            providers.forEachIndexed { index, provider ->
                val selected = provider.id == selectedId
                val focused = focusedId == provider.id
                val selectedIndex = providers.indexOfFirst { it.id == selectedId }.takeIf { it >= 0 } ?: index
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 110.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                selected -> liveAccent().copy(alpha = 0.18f)
                                focused -> LiveColors.PanelRaised
                                else -> LiveColors.PanelDeep
                            }
                        )
                        .border(
                            width = if (focused) 2.dp else 1.dp,
                            color = when {
                                focused -> LiveColors.FocusRing
                                selected -> liveAccent()
                                else -> LiveColors.Divider
                            },
                            shape = CircleShape,
                        )
                        .then(if (selected && focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                        .onFocusChanged { if (it.hasFocus) focusedId = provider.id }
                        .focusable()
                        .onKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                            when (event.key.mirrorHorizontalForRtl(isRtl)) {
                                Key.DirectionLeft -> {
                                    val next = providers.getOrNull((selectedIndex - 1).coerceAtLeast(0)) ?: provider
                                    focusedId = next.id
                                    onSelect(next.id)
                                    true
                                }
                                Key.DirectionRight -> {
                                    val next = providers.getOrNull((selectedIndex + 1).coerceAtMost(providers.lastIndex)) ?: provider
                                    focusedId = next.id
                                    onSelect(next.id)
                                    true
                                }
                                Key.DirectionUp -> {
                                    onMoveUp()
                                    true
                                }
                                Key.DirectionDown -> {
                                    onMoveDown()
                                    true
                                }
                                Key.DirectionCenter, Key.Enter -> {
                                    onSelect(provider.id)
                                    true
                                }
                                else -> false
                            }
                        }
                        .clickable { onSelect(provider.id) }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.SettingsInputAntenna,
                            contentDescription = null,
                            tint = if (selected) liveAccent() else LiveColors.FgMute,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = provider.label,
                            style = LiveType.CatLabel.copy(
                                color = if (selected) LiveColors.Fg else LiveColors.FgDim,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 13.sp,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = provider.count.toString(),
                            style = LiveType.NumberMono.copy(
                                color = if (selected) liveAccent() else LiveColors.FgMute,
                                fontSize = 11.sp,
                            ),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun EpgStatusStrip(
    isLoading: Boolean,
    warning: String?,
    matchedCount: Int,
    totalChannels: Int,
    hasGuideSource: Boolean,
    modifier: Modifier = Modifier,
) {
    val visible = isLoading ||
        !warning.isNullOrBlank() ||
        (!hasGuideSource && totalChannels > 0)
    if (!visible) return
    val text = when {
        !warning.isNullOrBlank() -> warning
        isLoading -> stringResource(R.string.live_status_loading_guide)
        !hasGuideSource -> stringResource(R.string.live_status_no_epg_source)
        else -> stringResource(R.string.live_status_guide_pending)
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 10.dp, end = 14.dp, top = 2.dp, bottom = 4.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(LiveColors.PanelDeep)
            .border(1.dp, LiveColors.Divider, RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.Info,
                contentDescription = null,
                tint = if (warning.isNullOrBlank()) liveAccent() else WarningOrange,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = stringResource(R.string.live_status_matched, text ?: "", matchedCount, totalChannels),
                style = LiveType.SectionTag.copy(color = LiveColors.FgDim),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun ChannelNumberOverlay(
    buffer: String,
    matchCount: Int,
    exactChannelName: String?,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = buffer.isNotBlank(),
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(Color.Black.copy(alpha = 0.78f))
                .border(1.dp, LiveColors.DividerStrong, RoundedCornerShape(12.dp))
                .padding(horizontal = 18.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = buffer,
                style = LiveType.NumberMono.copy(color = LiveColors.Fg, fontSize = 24.sp),
            )
            Text(
                text = exactChannelName ?: if (matchCount > 0) stringResource(R.string.live_label_matches, matchCount) else stringResource(R.string.live_empty_no_channel),
                style = LiveType.SectionTag.copy(color = if (matchCount > 0) LiveColors.FgDim else ErrorRed),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun PlaybackDiagnosticBanner(
    diagnostic: PlaybackDiagnostic?,
    modifier: Modifier = Modifier,
    /** Leaves a failure up until the channel is tried again, where there is only a black picture behind it. */
    keepFailure: Boolean = false,
) {
    var expired by remember(diagnostic) { mutableStateOf(false) }
    LaunchedEffect(diagnostic) {
        if (diagnostic != null) {
            kotlinx.coroutines.delay(8_000)
            expired = true
        }
    }
    AnimatedVisibility(
        visible = diagnostic != null &&
            (!expired || (keepFailure && diagnostic.severity == PlaybackDiagnosticSeverity.Error)),
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier,
    ) {
        val current = diagnostic ?: return@AnimatedVisibility
        val tint = when (current.severity) {
            PlaybackDiagnosticSeverity.Info -> liveAccent()
            PlaybackDiagnosticSeverity.Warning -> WarningOrange
            PlaybackDiagnosticSeverity.Error -> ErrorRed
        }
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(Color.Black.copy(alpha = 0.78f))
                .border(1.dp, tint.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.ErrorOutline,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(20.dp),
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(current.title, style = LiveType.CellTitle.copy(color = LiveColors.Fg, fontSize = 13.sp))
                Text(
                    current.detail,
                    style = LiveType.SectionTag.copy(color = LiveColors.FgDim),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
/**
 * The guide warning, or else which of the user's sources did not answer in the last load, so a
 * dead playlist or portal is named instead of its channels just missing. It shows again whenever
 * the set of unreachable sources changes, and goes once they all answer.
 */
@Composable
internal fun LiveSourceWarningBanner(
    epgWarning: String?,
    unreachableSources: kotlinx.coroutines.flow.StateFlow<List<String>>,
    modifier: Modifier = Modifier,
) {
    val unreachable by unreachableSources.collectAsState()
    val sourcesWarning = when (unreachable.size) {
        0 -> null
        1 -> androidx.compose.ui.res.stringResource(com.arflix.tv.R.string.iptv_source_unreachable_one, unreachable.first())
        else -> androidx.compose.ui.res.stringResource(
            com.arflix.tv.R.string.iptv_source_unreachable_many,
            unreachable.joinToString(", "),
        )
    }
    EpgWarningBanner(warning = epgWarning ?: sourcesWarning, modifier = modifier)
}

@Composable
fun EpgWarningBanner(
    warning: String?,
    modifier: Modifier = Modifier,
) {
    var visible by remember(warning) { mutableStateOf(warning != null) }
    LaunchedEffect(warning) {
        if (warning != null) {
            kotlinx.coroutines.delay(12_000)
            visible = false
        }
    }
    AnimatedVisibility(
        visible = visible && warning != null,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier,
    ) {
        val text = warning ?: return@AnimatedVisibility
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(Color.Black.copy(alpha = 0.78f))
                .border(1.dp, WarningOrange.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                .clickable { visible = false }
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.ErrorOutline,
                contentDescription = null,
                tint = WarningOrange,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text,
                style = LiveType.SectionTag.copy(color = LiveColors.FgDim),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun VariantPickerOverlay(
    channel: EnrichedChannel?,
    variants: List<EnrichedChannel>,
    onDismiss: () -> Unit,
    onPick: (EnrichedChannel) -> Unit,
) {
    if (channel == null || variants.size <= 1) return
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(channel.id, variants) {
        runCatching { firstFocus.requestFocus() }
    }
    BackHandler {
        onDismiss()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.72f))
            .onKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.Back) {
                    onDismiss()
                    true
                } else {
                    false
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .width(560.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(LiveColors.PanelRaised)
                .border(1.dp, LiveColors.DividerStrong, RoundedCornerShape(16.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.SwapHoriz,
                    contentDescription = null,
                    tint = liveAccent(),
                    modifier = Modifier.size(22.dp),
                )
                Column {
                    Text(stringResource(R.string.live_label_choose_source), style = LiveType.ChannelName.copy(color = LiveColors.Fg, fontSize = 18.sp))
                    Text(
                        channel.name,
                        style = LiveType.SectionTag.copy(color = LiveColors.FgDim),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                itemsIndexed(variants, key = { index, item -> "${item.id}#$index" }, contentType = { _, _ -> "LiveTvEnhancements.variants" }) { index, variant ->
                    VariantRow(
                        channel = variant,
                        modifier = if (index == 0) Modifier.focusRequester(firstFocus) else Modifier,
                        onPick = {
                            onPick(variant)
                            onDismiss()
                        },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun VariantRow(
    channel: EnrichedChannel,
    onPick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (focused) LiveColors.Panel else LiveColors.PanelDeep)
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = if (focused) LiveColors.FocusRing else LiveColors.Divider,
                shape = RoundedCornerShape(12.dp),
            )
            .onFocusChanged { focused = it.hasFocus }
            .focusable()
            .clickable(onClick = onPick)
            .onKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && (event.key == Key.DirectionCenter || event.key == Key.Enter)) {
                    onPick()
                    true
                } else {
                    false
                }
            }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .background(if (focused) liveAccent() else LiveColors.FgMute, CircleShape),
        )
        Text(
            text = channel.number.toString(),
            style = LiveType.NumberMono.copy(color = LiveColors.FgMute),
            modifier = Modifier.width(44.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = channel.name,
                style = LiveType.CellTitle.copy(color = LiveColors.Fg, fontSize = 13.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = channel.source.streamUrl.substringBefore('?').takeLast(42),
                style = LiveType.SectionTag.copy(color = LiveColors.FgMute),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (channel.quality != Quality.UNKNOWN) Text(
            text = channel.quality.label,
            style = LiveType.Badge.copy(color = LiveColors.Fg),
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(LiveColors.PanelRaised)
                .padding(horizontal = 8.dp, vertical = 3.dp),
        )
        Text(
            text = channel.lang,
            style = LiveType.Badge.copy(color = LiveColors.FgMute),
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(LiveColors.PanelRaised)
                .padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

/**
 * Ids of channels that an earlier source already carries (see IptvChannelMerge), for
 * lists held in memory. Channels in hidden or locked groups take no part, so a copy
 * stays visible when the row it would merge into is hidden.
 */
fun mergedSourceCopyIds(channels: List<EnrichedChannel>, excludedGroups: Set<String>): Set<String> {
    val candidates = if (excludedGroups.isEmpty()) channels else channels.filterNot { isRestrictedPlaylistGroup(it, excludedGroups) }
    val primaries = com.arflix.tv.data.repository.IptvChannelMerge.primaryIndices(
        candidates,
        sourceOf = { channelPlaylistId(it.id) },
        keyOf = { com.arflix.tv.data.repository.IptvChannelMerge.key(it.source.epgId, it.source.tvgName) },
    )
    var copies: HashSet<String>? = null
    primaries.forEachIndexed { index, primary ->
        if (primary >= 0) (copies ?: HashSet<String>().also { copies = it }).add(candidates[index].id)
    }
    return copies ?: emptySet()
}
