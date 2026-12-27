package com.arflix.tv.ui.screens.settings

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arflix.tv.R
import com.arflix.tv.data.model.RuntimeKind
import com.arflix.tv.ui.components.localizeSettingValue
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.TextPrimary
import com.arflix.tv.ui.theme.TextSecondary
import com.arflix.tv.updater.UpdateStatus

/** The entries of the main page, in the cards they share. */
private val ENTRY_CARDS = listOf(
    listOf(MobilePages.ACCOUNTS),
    listOf(MobilePages.SOURCES, MobilePages.HOME, MobilePages.PLAYBACK, MobilePages.SUBTITLES, MobilePages.APPEARANCE),
    listOf(MobilePages.SYSTEM),
)

/** The main page on a phone: a search box and the same seven entries as the TV, each with what is set behind it. */
@Composable
internal fun MobileSettingsMainList(summaryOf: @Composable (String) -> String, bottomInset: Dp, onFind: () -> Unit, onOpen: (String) -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp + bottomInset),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(contentType = "find") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color.White.copy(alpha = 0.07f))
                    .clickable(role = Role.Button, onClick = onFind)
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Default.Search, null, tint = TextSecondary, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(12.dp))
                Text(stringResource(R.string.find_setting), style = ArflixTypography.body.copy(fontSize = 15.sp), color = TextSecondary)
            }
        }
        items(ENTRY_CARDS, contentType = { "card" }) { pages ->
            Column(Modifier.clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.045f))) {
                pages.forEachIndexed { index, page ->
                    MainEntry(page, summaryOf(page)) { onOpen(page) }
                    if (index < pages.lastIndex) Box(Modifier.fillMaxWidth().padding(start = 68.dp).height(1.dp).background(Color.White.copy(alpha = 0.06f)))
                }
            }
        }
    }
}

@Composable
private fun MainEntry(page: String, summary: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 66.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(36.dp).background(Color.White.copy(alpha = 0.09f), CircleShape), contentAlignment = Alignment.Center) {
            Icon(tvSettingsMenuIcon(MobilePages.sectionOf(page).orEmpty()), null, tint = TextPrimary, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(mobileCategoryTitle(page), style = ArflixTypography.cardTitle.copy(fontSize = 16.sp), color = TextPrimary)
            if (summary.isNotEmpty()) {
                Text(
                    summary,
                    style = ArflixTypography.caption.copy(fontSize = 13.sp, lineHeight = 17.sp, letterSpacing = 0.sp),
                    color = TextSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = TextSecondary, modifier = Modifier.size(20.dp))
    }
}

/** What is set behind an entry of the main page, in one line. */
@Composable
internal fun mobileEntrySummary(page: String, state: SettingsUiState, appVersion: String): String {
    val parts = when (page) {
        MobilePages.ACCOUNTS -> {
            val services = trackingServices(state)
            listOfNotNull(
                stringResource(if (state.isLoggedIn) R.string.settings_sum_cloud_on else R.string.settings_sum_cloud_off),
                if (services.isEmpty()) null else stringResource(R.string.settings_sum_connected, services.joinToString(", ")),
            )
        }
        MobilePages.SOURCES -> listOfNotNull(
            countOf(state.iptvPlaylists.size + state.iptvStalkerPortals.size, R.string.settings_sum_lists_one, R.string.settings_sum_lists_many),
            countOf(state.addons.count { it.runtimeKind == RuntimeKind.STREMIO }, R.string.settings_sum_addons_one, R.string.settings_sum_addons_many),
            homeServersInShort(state),
        ).ifEmpty { listOf(stringResource(R.string.settings_sum_sources_none)) }
        MobilePages.HOME -> listOfNotNull(
            countOf(state.catalogs.size, R.string.settings_sum_rows_one, R.string.settings_sum_rows_many),
            localizeSettingValue(state.cardLayoutMode),
        )
        MobilePages.PLAYBACK -> listOfNotNull(
            stringResource(if (state.autoPlaySingleSource) R.string.settings_sum_autoplay_on else R.string.settings_sum_autoplay_off),
            state.autoPlayMaxQuality.takeIf { state.autoPlaySingleSource && it.firstOrNull()?.isDigit() == true }?.let { stringResource(R.string.settings_sum_up_to, it) },
        )
        MobilePages.SUBTITLES -> listOf(
            TMDB_LANGUAGES.firstOrNull { it.first == state.contentLanguage }?.second ?: state.contentLanguage,
            if (state.defaultSubtitle.equals("Off", ignoreCase = true)) stringResource(R.string.settings_sum_subtitles_off)
            else stringResource(R.string.settings_sum_subtitles, localizeSettingValue(state.defaultSubtitle)),
        )
        MobilePages.APPEARANCE -> listOfNotNull(
            stringResource(R.string.settings_sum_accent, localizeSettingValue(state.accentColor)),
            listOfNotNull(
                R.string.nav_news.takeIf { "news" !in state.hiddenNavigationSections && !state.isKidsProfile },
                R.string.nav_music.takeIf { "music_phone" !in state.hiddenNavigationSections && !state.isKidsProfile },
            ).map { stringResource(it) }.let { tabs ->
                when (tabs.size) {
                    0 -> null
                    1 -> stringResource(R.string.settings_sum_on, tabs[0])
                    else -> stringResource(R.string.settings_sum_both_on, tabs[0], tabs[1])
                }
            },
        )
        MobilePages.SYSTEM -> listOfNotNull(
            stringResource(R.string.settings_sum_version, appVersion),
            when (state.updateStatus) {
                is UpdateStatus.UpdateAvailable, is UpdateStatus.ReadyToInstall -> stringResource(R.string.settings_sum_update)
                else -> null
            },
        )
        else -> emptyList()
    }
    return parts.joinToString(", ")
}

/** The watch history services this profile is signed in to. */
internal fun trackingServices(state: SettingsUiState): List<String> = listOfNotNull(
    "Trakt".takeIf { state.isTraktAuthenticated },
    "MDBList".takeIf { state.isMdbListConnected },
    "Simkl".takeIf { state.isSimklConnected },
    "WeTrakr".takeIf { state.isWeTrakrConnected },
)
