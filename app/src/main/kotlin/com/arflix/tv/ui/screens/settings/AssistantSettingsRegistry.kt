package com.arflix.tv.ui.screens.settings

import android.content.Context
import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.arflix.tv.BuildConfig
import com.arflix.tv.R
import com.arflix.tv.data.assistant.AssistantSetting
import com.arflix.tv.data.assistant.AssistantSettingsSource
import com.arflix.tv.data.model.AnimeStructuringStyle
import com.arflix.tv.data.repository.AddonGuidePrefs
import com.arflix.tv.p2p.P2pSettings
import com.arflix.tv.player.cache.PlaybackCache
import com.arflix.tv.ui.components.CARD_LAYOUT_MODE_LANDSCAPE
import com.arflix.tv.ui.components.CARD_LAYOUT_MODE_POSTER
import com.arflix.tv.ui.components.settingValueLabel
import com.arflix.tv.ui.screens.details.minQualityThreshold
import com.arflix.tv.ui.screens.home.TvHomeStyle
import com.arflix.tv.data.model.AutoplayLimits
import com.arflix.tv.ui.screens.player.PlaybackBufferPrefs
import com.arflix.tv.ui.screens.player.PlaybackBufferSize
import com.arflix.tv.ui.screens.player.SubtitleEdgeStyle
import com.arflix.tv.ui.screens.player.SubtitleFontOption
import com.arflix.tv.ui.screens.player.preview.SEEK_THUMBNAILS_AVAILABLE
import com.arflix.tv.ui.screens.tv.live.LiveTimeshiftPrefs
import com.arflix.tv.ui.theme.VisualEffects
import com.arflix.tv.util.LocalAppLanguage
import com.arflix.tv.util.LocalDeviceType
import com.arflix.tv.util.hasTranslatedMenus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** Pages of the phone layout of Settings; a link may name one of them. */
internal object MobilePages {
    const val MAIN = "MAIN"
    const val SOURCES = "Stream Integrations"
    const val PLAYBACK = "Playback & Controls"
    const val SUBTITLES = "Audio & Subtitles"
    const val APPEARANCE = "Appearance"
    const val NEWS = "News"
    const val MUSIC = "Music"
    const val ADDONS = "Addons"
    const val PLUGINS = "Plugins & Extensions"
    const val CATALOGS = "Catalogs"
    const val LIVE_TV = "TV"
    const val HOME_SERVER = "Home Server"
    const val DEVICE = "Device"
    const val TRACKING = "Tracking Integrations"
    const val PRIVACY = "Privacy & Data"
    const val CLOUD = "Cloud Sync & Account"

    val ALL = setOf(
        SOURCES, PLAYBACK, SUBTITLES, APPEARANCE, NEWS, MUSIC, ADDONS, PLUGINS, CATALOGS, LIVE_TV, HOME_SERVER, DEVICE,
        TRACKING, PRIVACY, CLOUD,
    )
    val HIDDEN_FROM_KIDS = setOf(NEWS, MUSIC)
}

/**
 * A setting the assistant may explain, open and (with [set]) change.
 *
 * [row] is its row on the TV pages (see tvGeneralRowGroups); a page that is not made of such rows is
 * named by [page] instead. [phone] is its page in the phone layout. A setting without a place on this
 * device is left out. Values are the stored ones, not the labels.
 */
internal class SettingSpec(
    @StringRes val title: Int,
    @StringRes val about: Int?,
    val row: Int? = null,
    val page: String? = null,
    val phone: String? = null,
    val value: () -> String = { "" },
    val options: List<String> = emptyList(),
    val label: (Resources, String) -> String? = { _, _ -> null },
    val set: (String) -> Unit = {},
    /** What the list of values says for a value, when that is more than its [label]. */
    val inList: (Resources, String) -> String? = { _, _ -> null },
) {
    val id: String get() = "${row ?: page.orEmpty()}:$title"

    fun labelOf(resources: Resources, appLanguage: String, value: String): String =
        if (value.isEmpty()) "" else label(resources, value) ?: settingValueLabel(value, resources, appLanguage)

    fun pickerLabel(resources: Resources, appLanguage: String, value: String): String =
        inList(resources, value) ?: labelOf(resources, appLanguage, value)
}

/** Where a setting is opened: a TV page and its [row], or a page of the phone layout and the [name] its row shows there. */
data class SettingPlace(val section: String?, val row: Int? = null, val name: String? = null)

internal class AssistantSettingsRegistry(
    private val loaded: suspend () -> Unit,
    /** Read again on every use: which choices there are depends on the profile and the device. */
    private val readSpecs: () -> List<SettingSpec>,
    private val resources: Resources,
    private val appLanguage: String,
    private val touch: Boolean,
    private val isKids: () -> Boolean,
    /** An administrator decides about this device: explain and open, never change. */
    private val isReadOnly: () -> Boolean,
) : AssistantSettingsSource {

    override suspend fun rows(): List<AssistantSetting> {
        loaded()
        val readOnly = isReadOnly()
        return readSpecs().mapNotNull { spec ->
            val where = whereOf(spec) ?: return@mapNotNull null
            AssistantSetting(
                id = spec.id,
                name = resources.getString(spec.title),
                where = where,
                about = spec.about?.let(resources::getString).orEmpty(),
                value = labelOf(spec, spec.value()),
                options = if (readOnly) emptyList() else spec.options.map { labelOf(spec, it) },
            )
        }
    }

    override fun set(id: String, option: String): (() -> Unit)? {
        val spec = readSpecs().firstOrNull { it.id == id }?.takeUnless { isReadOnly() } ?: return null
        val value = spec.options.firstOrNull { labelOf(spec, it) == option } ?: return null
        val before = spec.value()
        if (before == value) return null
        spec.set(value)
        return { spec.set(before) }
    }

    fun placeOf(id: String): SettingPlace? {
        val spec = readSpecs().firstOrNull { it.id == id } ?: return null
        if (touch) return spec.phone?.let { page -> SettingPlace(page.takeUnless { it == MobilePages.MAIN }, name = resources.getString(spec.title)) }
        return (spec.page ?: tvPageOf(spec.row))?.let { SettingPlace(it, spec.row) }
    }

    private fun labelOf(spec: SettingSpec, value: String): String = spec.labelOf(resources, appLanguage, value)

    private fun whereOf(spec: SettingSpec): String? {
        if (touch) {
            val page = spec.phone?.takeUnless { isKids() && it in MobilePages.HIDDEN_FROM_KIDS } ?: return null
            return if (page == MobilePages.MAIN) resources.getString(R.string.settings)
            else mobilePageTitle(page)?.let(resources::getString) ?: page
        }
        val location = tvSettingsLocation(spec.page ?: tvPageOf(spec.row) ?: return null) ?: return null
        return listOfNotNull(TV_SETTINGS_MENU[location.menuIndex], location.page)
            .joinToString(" › ") { section -> tvSectionTitleRes(section)?.let(resources::getString) ?: section.replaceFirstChar { it.uppercase() } }
    }

    /** The page that shows [row] on this device; null when this build or profile leaves it out. */
    private fun tvPageOf(row: Int?): String? = tvGeneralSectionIds.firstOrNull { row != null && row in tvGeneralRowsForSection(it) }
}

@Composable
internal fun rememberAssistantSettings(viewModel: SettingsViewModel): AssistantSettingsRegistry {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val language = LocalAppLanguage.current
    val touch = LocalDeviceType.current.isTouchDevice()
    return remember(viewModel, context, configuration, language, touch) {
        AssistantSettingsRegistry(
            loaded = { withTimeoutOrNull(SETTINGS_WAIT_MS) { viewModel.uiState.first { it.subtitleOptions.isNotEmpty() } } },
            readSpecs = { assistantSettingSpecs(viewModel, context) },
            resources = context.resources,
            appLanguage = language,
            touch = touch,
            isKids = { viewModel.uiState.value.isKidsProfile },
            isReadOnly = { viewModel.isManaged },
        )
    }
}

private const val SETTINGS_WAIT_MS = 5_000L
private const val ON = "On"
private const val OFF = "Off"
private val ON_OFF = listOf(ON, OFF)
private fun onOff(on: Boolean) = if (on) ON else OFF

/** Everything in Settings the assistant knows about. Anything secret has no value here. */
internal fun assistantSettingSpecs(vm: SettingsViewModel, context: Context): List<SettingSpec> =
    languageSpecs(vm) + playbackSpecs(vm, context) + appearanceSpecs(vm, context) + liveTvSpecs(vm) + deviceSpecs(vm) + pageSpecs()

private fun switch(
    @StringRes title: Int,
    @StringRes about: Int?,
    row: Int?,
    phone: String?,
    page: String? = null,
    read: () -> Boolean,
    write: (Boolean) -> Unit,
) = SettingSpec(title, about, row, page, phone, { onOff(read()) }, ON_OFF, set = { write(it == ON) })

private fun choice(
    @StringRes title: Int,
    @StringRes about: Int?,
    row: Int?,
    phone: String?,
    options: List<String>,
    page: String? = null,
    label: (Resources, String) -> String? = { _, _ -> null },
    inList: (Resources, String) -> String? = { _, _ -> null },
    read: () -> String,
    write: (String) -> Unit,
) = SettingSpec(title, about, row, page, phone, read, options, label, write, inList)

private fun link(@StringRes title: Int, @StringRes about: Int?, row: Int? = null, phone: String?, page: String? = null) =
    SettingSpec(title, about, row, page, phone)

private fun languageSpecs(vm: SettingsViewModel): List<SettingSpec> {
    val s = { vm.uiState.value }
    val languages = s().subtitleOptions
    val audio = s().audioLanguageOptions
    return listOf(
        choice(
            R.string.app_language, R.string.app_language_desc, 0, MobilePages.MAIN, TMDB_LANGUAGES.map { it.first },
            label = { _, code -> TMDB_LANGUAGES.firstOrNull { it.first == code }?.second ?: code },
            inList = { resources, code ->
                if (hasTranslatedMenus(code)) null
                else resources.getString(R.string.app_language_menus_in_english, TMDB_LANGUAGES.firstOrNull { it.first == code }?.second ?: code)
            },
            read = { s().contentLanguage }, write = vm::setContentLanguage,
        ),
        choice(R.string.default_audio, R.string.audio_desc, 3, MobilePages.MAIN, audio, read = { s().defaultAudioLanguage }, write = vm::setDefaultAudioLanguage),
        choice(
            R.string.secondary_audio, R.string.secondary_audio_desc, SECONDARY_AUDIO_ROW, MobilePages.MAIN, secondaryAudioLanguageOptions(audio),
            read = { s().secondaryAudioLanguage }, write = vm::setSecondaryAudioLanguage,
        ),
        choice(R.string.default_subtitle, R.string.subtitle_desc, 1, MobilePages.MAIN, languages, read = { s().defaultSubtitle }, write = vm::setDefaultSubtitle),
        choice(
            R.string.secondary_subtitle, R.string.secondary_subtitle_desc, 2, MobilePages.MAIN, languages,
            read = { s().secondarySubtitle }, write = vm::setSecondarySubtitle,
        ),
        switch(R.string.filter_subtitles, R.string.filter_subtitles_desc, 9, MobilePages.SUBTITLES, read = { s().filterSubtitlesByLanguage }, write = vm::setFilterSubtitlesByLanguage),
        switch(R.string.use_forced_subtitles, R.string.use_forced_subtitles_desc, 45, MobilePages.SUBTITLES, read = { s().useForcedSubtitles }, write = vm::setUseForcedSubtitles),
        switch(R.string.ai_find_best_match_title, R.string.ai_find_best_match_desc, 38, MobilePages.SUBTITLES, read = { s().subtitleAiFindBestMatch }, write = vm::setSubtitleAiFindBestMatch),
        switch(R.string.subtitle_preload_title, R.string.subtitle_preload_desc, 39, MobilePages.SUBTITLES, read = { s().subtitlePreloadEnabled }, write = vm::setSubtitlePreloadEnabled),
        choice(
            R.string.subtitle_size, R.string.subtitle_size_desc, 4, MobilePages.SUBTITLES, listOf("Small", "Medium", "Large", "Extra Large"),
            read = { s().subtitleSize }, write = vm::setSubtitleSize,
        ),
        choice(
            R.string.subtitle_color, R.string.subtitle_color_desc, 5, MobilePages.SUBTITLES, listOf("White", "Yellow", "Green", "Cyan"),
            read = { s().subtitleColor }, write = vm::setSubtitleColor,
        ),
        choice(
            R.string.subtitle_offset, R.string.subtitle_offset_desc, 6, MobilePages.SUBTITLES, listOf("Bottom", "Low", "Medium", "High"),
            read = { s().subtitleOffset }, write = vm::setSubtitleOffset,
        ),
        choice(R.string.subtitle_style, R.string.subtitle_style_desc, 7, MobilePages.SUBTITLES, SubtitleEdgeStyle.STYLES, read = { s().subtitleStyle }, write = vm::setSubtitleStyle),
        choice(
            R.string.subtitle_outline_color, R.string.subtitle_outline_color_desc, SUBTITLE_OUTLINE_COLOR_ROW, MobilePages.SUBTITLES,
            SubtitleEdgeStyle.OUTLINE_COLORS, read = { s().subtitleOutlineColor }, write = vm::setSubtitleOutlineColor,
        ),
        choice(
            R.string.subtitle_font, R.string.subtitle_font_desc, 42, MobilePages.SUBTITLES, SubtitleFontOption.entries.map { it.preferenceValue },
            read = { s().subtitleFont }, write = vm::setSubtitleFont,
        ),
        switch(R.string.subtitle_stylized, R.string.subtitle_stylized_desc, 8, MobilePages.SUBTITLES, read = { s().subtitleStylized }, write = vm::setSubtitleStylized),
        switch(R.string.ai_subtitle_translation_title, R.string.ai_subtitle_translation_desc, 28, MobilePages.SUBTITLES, read = { s().subtitleAiEnabled }, write = vm::setSubtitleAiEnabled),
        switch(R.string.ai_auto_select_title, R.string.ai_auto_select_desc, 30, MobilePages.SUBTITLES, read = { s().subtitleAiAutoSelect }, write = vm::setSubtitleAiAutoSelect),
        switch(R.string.ai_remove_hi_title, R.string.ai_remove_hi_desc, 31, MobilePages.SUBTITLES, read = { s().subtitleRemoveHearingImpaired }, write = vm::setSubtitleRemoveHearingImpaired),
        link(R.string.ai_model_title, null, 29, MobilePages.SUBTITLES),
        link(R.string.ai_api_key_title, R.string.ai_api_key_desc, 32, MobilePages.SUBTITLES),
        // Turning these on needs an AI key and has a screen of its own to say so.
        link(R.string.live_ai_subs_title, R.string.live_ai_subs_desc, LIVE_AI_SUBS_ROWS.first(), MobilePages.SUBTITLES),
        link(R.string.live_ai_subs_auto_title, R.string.live_ai_subs_auto_desc, LIVE_AI_SUBS_ROWS.last(), MobilePages.SUBTITLES),
    ) + if (!BuildConfig.AUDIO_SYNC_AVAILABLE) emptyList() else listOf(
        switch(R.string.subtitle_hearing_sync_title, R.string.subtitle_hearing_sync_desc, 48, MobilePages.SUBTITLES, read = { s().subtitleHearingSync }, write = vm::setSubtitleHearingSync),
    )
}

private fun playbackSpecs(vm: SettingsViewModel, context: Context): List<SettingSpec> {
    val s = { vm.uiState.value }
    val gigabytes = { resources: Resources, size: String -> if (size == "0") resources.getString(R.string.autoplay_unlimited) else "$size GB" }
    val buffer = { resources: Resources, size: String ->
        resources.getString(
            when (size) {
                PlaybackBufferSize.Large.name -> R.string.playback_buffer_large
                PlaybackBufferSize.Maximum.name -> R.string.playback_buffer_maximum
                else -> R.string.playback_buffer_auto
            }
        )
    }
    // Filters the member wrote themselves would be lost by picking a ready-made one.
    val filterPresets = if (s().qualityFilterPresetLabel == "CUSTOM") emptyList() else listOf("OFF", "1080p+", "1080p only", "720p+")
    return listOfNotNull(
        switch(R.string.auto_play_next_title, R.string.auto_play_desc, 10, MobilePages.PLAYBACK, read = { s().autoPlayNext }, write = vm::setAutoPlayNext),
        switch(R.string.autoplay, R.string.autoplay_desc, 11, MobilePages.PLAYBACK, read = { s().autoPlaySingleSource }, write = vm::setAutoPlaySingleSource),
        switch(R.string.auto_source_failover, R.string.auto_source_failover_desc, AUTO_SOURCE_FAILOVER_ROW, MobilePages.PLAYBACK, read = { s().autoSourceFailover }, write = vm::setAutoSourceFailover),
        choice(
            R.string.auto_play_min_quality, R.string.auto_play_quality_desc, 12, MobilePages.PLAYBACK, listOf("Any", "720p", "1080p", "4K")
                // A minimum above the maximum would leave nothing to play.
                .filter { minQualityThreshold(it) <= AutoplayLimits(s().autoPlayMaxQuality).qualityScore },
            read = { s().autoPlayMinQuality }, write = vm::setAutoPlayMinQuality,
        ),
        choice(R.string.auto_play_max_quality, null, 43, MobilePages.PLAYBACK, AutoplayLimits.qualityOptions, read = { s().autoPlayMaxQuality }, write = vm::setAutoPlayMaxQuality),
        choice(
            R.string.auto_play_max_size, null, 44, MobilePages.PLAYBACK, AutoplayLimits.sizeOptionsGb.map { it.toString() }, label = gigabytes,
            read = { s().autoPlayMaxSizeGb.toString() }, write = { vm.setAutoPlayMaxSize(it.toInt()) },
        ),
        switch(R.string.show_addon_stream_details, R.string.show_addon_stream_details_desc, 55, null, read = { s().showAddonStreamDetails }, write = vm::setShowAddonStreamDetails),
        switch(R.string.p2p_torrents, R.string.p2p_torrents_desc, P2P_TORRENTS_ROW, null, read = { P2pSettings.enabled.value }, write = P2pSettings::setEnabled),
        choice(R.string.quality_filters, R.string.quality_filters_desc, 16, MobilePages.PLAYBACK, filterPresets, read = { s().qualityFilterPresetLabel }, write = vm::setQualityFilterPreset),
        choice(
            R.string.frame_rate, R.string.frame_rate_desc, 15, MobilePages.PLAYBACK, listOf("Off", "Seamless only", "Always"),
            read = { s().frameRateMatchingMode }, write = vm::setFrameRateMatchingMode,
        ),
        switch(R.string.dv_compat_title, R.string.dv_compat_desc, 40, MobilePages.PLAYBACK, read = { s().dolbyVisionCompatEnabled }, write = vm::setDolbyVisionCompatEnabled),
        choice(
            R.string.volume_boost, R.string.volume_boost_desc, 27, null, listOf(0, 3, 6, 9, 12, 15).map { it.toString() },
            label = { _, db -> if (db == "0") "0 dB" else "+$db dB" },
            read = { s().volumeBoostDb.toString() }, write = { vm.setVolumeBoost(it.toInt()) },
        ),
        switch(R.string.external_player, R.string.external_player_desc, EXTERNAL_PLAYER_ROW, MobilePages.PLAYBACK, read = { s().externalPlayer }, write = vm::setExternalPlayer),
        if (!SEEK_THUMBNAILS_AVAILABLE) null
        else switch(R.string.seek_thumbnails, R.string.seek_thumbnails_desc, SEEK_THUMBNAILS_ROW, MobilePages.PLAYBACK, read = { s().seekThumbnailsEnabled }, write = vm::setSeekThumbnailsEnabled),
        switch(R.string.trailer_auto_play, R.string.trailer_desc, 13, MobilePages.PLAYBACK, read = { s().trailerAutoPlay }, write = vm::setTrailerAutoPlay),
        switch(R.string.trailer_sound, R.string.trailer_sound_desc, 14, MobilePages.PLAYBACK, read = { s().trailerSoundEnabled }, write = vm::setTrailerSoundEnabled),
        choice(
            R.string.trailer_delay, R.string.trailer_delay_desc, 34, MobilePages.PLAYBACK, listOf(0, 1, 2, 3, 5).map { it.toString() }, label = { _, seconds -> "${seconds}s" },
            read = { s().trailerDelaySeconds.toString() }, write = { vm.setTrailerDelay(it.toInt()) },
        ),
        switch(R.string.trailer_in_cards, R.string.trailer_in_cards_desc, 37, MobilePages.PLAYBACK, read = { s().trailerInCards }, write = vm::setTrailerInCards),
        choice(
            R.string.playback_buffer_vod, R.string.playback_buffer_vod_desc, VOD_BUFFER_ROW, MobilePages.PLAYBACK, PlaybackBufferSize.entries.map { it.name }, label = buffer,
            read = { PlaybackBufferPrefs.vod(context).value.name }, write = { PlaybackBufferPrefs.setVod(context, PlaybackBufferSize.valueOf(it)) },
        ),
        choice(
            R.string.playback_buffer_live, R.string.playback_buffer_live_desc, LIVE_BUFFER_ROW, MobilePages.PLAYBACK,
            listOf(PlaybackBufferSize.Auto.name, PlaybackBufferSize.Large.name), label = buffer,
            read = { PlaybackBufferPrefs.live(context).value.name }, write = { PlaybackBufferPrefs.setLive(context, PlaybackBufferSize.valueOf(it)) },
        ),
        choice(
            R.string.live_timeshift_setting, R.string.live_timeshift_setting_desc, LIVE_TIMESHIFT_ROW, null, LiveTimeshiftPrefs.STEPS.map { it.toString() },
            label = { resources, minutes -> if (minutes == "0") resources.getString(R.string.live_timeshift_off) else resources.getString(R.string.live_timeshift_minutes, minutes.toInt()) },
            read = { LiveTimeshiftPrefs.minutes(context).value.toString() }, write = { LiveTimeshiftPrefs.set(context, it.toInt()) },
        ),
        switch(
            R.string.addon_public_guide, R.string.addon_public_guide_desc, ADDON_PUBLIC_GUIDE_ROW, MobilePages.PLAYBACK,
            read = { AddonGuidePrefs.isEnabled(context) }, write = { AddonGuidePrefs.setEnabled(context, it) },
        ),
        choice(
            R.string.playback_cache_size, null, 53, MobilePages.PLAYBACK,
            PlaybackCache.CHOICES_GB.filter { PlaybackCache.fits(it, s().playbackCacheMaxBytes) }.map { it.toString() }, label = gigabytes,
            read = { s().playbackCacheLimitGb.toString() }, write = { vm.setPlaybackCacheSize(it.toInt()) },
        ),
        link(R.string.clear_playback_cache, R.string.clear_playback_cache_desc, 54, MobilePages.PLAYBACK),
        link(R.string.storage_overview, R.string.storage_overview_desc, STORAGE_ROW, MobilePages.PLAYBACK),
        link(R.string.playback_compatibility, R.string.playback_compatibility_desc, 60, MobilePages.PLAYBACK),
    )
}

private fun appearanceSpecs(vm: SettingsViewModel, context: Context): List<SettingSpec> {
    val s = { vm.uiState.value }
    fun tab(@StringRes title: Int, row: Int, phone: String?) = navigationSectionForRow(row).let { section ->
        switch(title, null, row, phone, read = { section !in s().hiddenNavigationSections }, write = { vm.setNavigationSectionVisible(section, it) })
    }
    return listOf(
        choice(
            R.string.home_style, R.string.netflix_home_style_desc, 49, null, TvHomeStyle.entries.map { it.id },
            label = { resources, id ->
                resources.getString(
                    when (TvHomeStyle.fromId(id)) {
                        TvHomeStyle.CLASSIC -> R.string.home_style_classic
                        TvHomeStyle.CARDS -> R.string.home_style_cards
                        else -> R.string.home_style_cards_hero
                    }
                )
            },
            read = { TvHomeStyle.of(s().netflixHomeStyle, s().netflixHomeBackdrop).id }, write = { id -> TvHomeStyle.fromId(id)?.let(vm::setHomeStyle) },
        ),
        link(R.string.home_billboard_setting, R.string.home_billboard_setting_desc, HOME_BILLBOARD_ROW, null),
        switch(R.string.watchlist_on_home, R.string.watchlist_on_home_desc, 50, MobilePages.APPEARANCE, read = { s().watchlistOnHome }, write = vm::setWatchlistOnHome),
        switch(R.string.coming_up_on_home, R.string.coming_up_on_home_desc, 59, MobilePages.APPEARANCE, read = { s().comingUpOnHome }, write = vm::setComingUpOnHome),
        choice(
            R.string.card_layout, R.string.card_layout_desc, 17, MobilePages.APPEARANCE, listOf(CARD_LAYOUT_MODE_LANDSCAPE, CARD_LAYOUT_MODE_POSTER),
            read = { s().cardLayoutMode }, write = vm::setCardLayoutMode,
        ),
        link(R.string.custom_poster_template, R.string.custom_poster_template_desc, CUSTOM_POSTER_ROW, MobilePages.APPEARANCE),
        choice(R.string.accent_color, R.string.accent_color_desc, 24, MobilePages.APPEARANCE, ACCENT_COLORS, read = { s().accentColor }, write = vm::setAccentColor),
        switch(
            R.string.title_colors, R.string.title_colors_desc, TITLE_COLORS_ROW, null,
            read = { VisualEffects.titleColors(context).value }, write = { VisualEffects.setTitleColors(context, it) },
        ),
        switch(
            R.string.light_mode, R.string.light_mode_desc, LIGHT_MODE_ROW, null,
            read = { VisualEffects.lightMode(context).value }, write = { VisualEffects.setLightMode(context, it) },
        ),
        switch(R.string.oled_black_background, R.string.oled_black_background_desc, 20, MobilePages.APPEARANCE, read = { s().oledBlackBackground }, write = vm::setOledBlackBackground),
        choice(
            R.string.clock_format, R.string.clock_format_desc, 21, MobilePages.APPEARANCE, listOf("24h", "12h"),
            label = { resources, format -> resources.getString(if (format == "12h") R.string.settings_clock_12h else R.string.settings_clock_24h) },
            read = { s().clockFormat }, write = vm::setClockFormat,
        ),
        switch(R.string.smooth_scrolling, R.string.smooth_scrolling_desc, 36, MobilePages.APPEARANCE, read = { s().smoothScrolling }, write = vm::setSmoothScrolling),
        switch(R.string.spoiler_blur, R.string.spoiler_blur_desc, 23, MobilePages.APPEARANCE, read = { s().spoilerBlurEnabled }, write = vm::setSpoilerBlurEnabled),
        switch(R.string.show_budget, R.string.show_budget_desc, 22, MobilePages.APPEARANCE, read = { s().showBudget }, write = vm::setShowBudget),
        switch(R.string.show_episode_ratings, R.string.show_episode_ratings_desc, 41, MobilePages.APPEARANCE, read = { s().showEpisodeRatings }, write = vm::setShowEpisodeRatings),
        choice(
            R.string.anime_episode_structuring, R.string.anime_episode_structuring_desc, 46, MobilePages.APPEARANCE, AnimeStructuringStyle.entries.map { it.id },
            label = { resources, id ->
                resources.getString(if (id == AnimeStructuringStyle.STANDARD.id) R.string.anime_structuring_standard else R.string.anime_structuring_broadcast)
            },
            read = { s().animeStructuringStyle.id }, write = { vm.setAnimeStructuringStyle(AnimeStructuringStyle.fromId(it)) },
        ),
        tab(R.string.navigation_show_search, 56, MobilePages.APPEARANCE),
        tab(R.string.navigation_show_library, 57, MobilePages.APPEARANCE),
        tab(R.string.navigation_show_tv, 58, MobilePages.APPEARANCE),
        tab(R.string.navigation_show_news, NEWS_TAB_ROW, MobilePages.NEWS),
        tab(R.string.navigation_show_music_tv, MUSIC_TAB_ROW, MobilePages.MUSIC),
        tab(R.string.navigation_show_music_phone, MUSIC_PHONE_TAB_ROW, MobilePages.MUSIC),
        // Switching between the TV and phone layout starts the app again, after a warning of its own.
        link(R.string.ui_mode, R.string.ui_mode_desc, 18, MobilePages.APPEARANCE),
        choice(
            R.string.guide_rows, R.string.guide_rows_desc, 47, null, listOf(0, 6, 7, 8, 9, 10).map { it.toString() },
            label = { resources, rows -> if (rows == "0") resources.getString(R.string.auto) else rows },
            read = { s().guideRowCount.toString() }, write = { vm.setGuideRowCount(it.toInt()) },
        ),
    )
}

private fun liveTvSpecs(vm: SettingsViewModel): List<SettingSpec> {
    val s = { vm.uiState.value }
    fun option(@StringRes title: Int, @StringRes about: Int, read: () -> Boolean, write: (Boolean) -> Unit) =
        switch(title, about, null, MobilePages.LIVE_TV, page = "iptv", read = read, write = write)
    return listOf(
        choice(
            R.string.settings_iptv_channel_order, R.string.settings_iptv_channel_order_description, null, MobilePages.LIVE_TV, listOf("provider", "number", "name"), page = "iptv",
            label = { resources, order ->
                resources.getString(
                    when (order) {
                        "number" -> R.string.settings_iptv_order_number
                        "name" -> R.string.settings_iptv_order_name
                        else -> R.string.settings_iptv_order_provider
                    }
                )
            },
            read = { s().iptvSortOrder }, write = vm::setIptvSortOrder,
        ),
        option(R.string.settings_iptv_vod_search, R.string.settings_iptv_vod_search_desc, { s().vodSearchEnabled }, vm::setVodSearchEnabled),
        option(R.string.settings_epg_vod_actions, R.string.settings_epg_vod_actions_desc, { s().epgVodActionsEnabled }, vm::setEpgVodActionsEnabled),
        option(R.string.settings_iptv_favorites_home, R.string.settings_iptv_favorites_home_desc, { s().iptvFavoritesOnHome }, vm::setIptvFavoritesOnHome),
        option(R.string.settings_iptv_fallback_logos, R.string.settings_iptv_fallback_logos_desc, { s().fallbackChannelLogosEnabled }, vm::setFallbackChannelLogosEnabled),
        option(R.string.settings_iptv_start_last_channel, R.string.settings_iptv_start_last_channel_desc, { s().iptvStartLastChannel }, vm::setIptvStartLastChannel),
        option(R.string.settings_iptv_merge_sources, R.string.settings_iptv_merge_sources_desc, { s().iptvMergeSourceChannels }, vm::setIptvMergeSourceChannels),
        link(R.string.settings_help_iptv_playlist, R.string.settings_help_iptv_playlist_desc, phone = MobilePages.LIVE_TV, page = "iptv"),
    )
}

private fun deviceSpecs(vm: SettingsViewModel): List<SettingSpec> {
    val s = { vm.uiState.value }
    return listOf(
        choice(R.string.dns_provider, R.string.dns_desc, 25, MobilePages.PLAYBACK, s().dnsProviderOptions, read = { s().dnsProvider }, write = vm::setDnsProvider),
        switch(R.string.show_loading_stats, R.string.show_loading_stats_desc, 26, null, read = { s().showLoadingStats }, write = vm::setShowLoadingStats),
        link(R.string.custom_user_agent, R.string.custom_user_agent_desc, 35, MobilePages.PLAYBACK),
        switch(
            R.string.skip_profile, R.string.skip_profile_desc, null, MobilePages.PLAYBACK, page = "accounts",
            read = { s().skipProfileSelection }, write = vm::setSkipProfileSelection,
        ),
        switch(
            R.string.settings_quiet_update_notifications, R.string.settings_quiet_update_notifications_desc, null, MobilePages.MAIN, page = UPDATES_SECTION,
            read = { s().quietUpdateNotifications }, write = vm::setQuietUpdateNotifications,
        ),
        switch(
            R.string.settings_diagnostics_sharing, R.string.settings_diagnostics_sharing_desc, null, MobilePages.PRIVACY, page = PRIVACY_SECTION,
            read = { s().diagnosticsSharingEnabled }, write = vm::setDiagnosticsSharingEnabled,
        ),
        switch(
            R.string.settings_usage_statistics, R.string.settings_usage_statistics_desc, null, MobilePages.PRIVACY, page = PRIVACY_SECTION,
            read = { s().usageStatisticsEnabled }, write = vm::setUsageStatisticsEnabled,
        ),
    )
}

/** Pages and dialogs that are too much for one value: the assistant explains them and opens them. */
private fun pageSpecs(): List<SettingSpec> = listOfNotNull(
    link(R.string.addons, R.string.settings_help_addon_desc, phone = MobilePages.ADDONS, page = "stremio"),
    link(R.string.catalogs, R.string.settings_desc_catalogs, phone = MobilePages.CATALOGS, page = "catalogs"),
    link(R.string.settings_home_server, R.string.settings_desc_home_server, phone = MobilePages.HOME_SERVER, page = "home_server"),
    if (!BuildConfig.FEATURE_PLUGINS_ENABLED) null
    else link(R.string.settings_cat_plugins_extensions, null, phone = MobilePages.PLUGINS, page = "plugins"),
    link(R.string.settings_stream_integrations, R.string.settings_desc_stream_integrations, phone = MobilePages.SOURCES, page = "stream_integrations"),
    link(R.string.assistant_telegram, R.string.settings_telegram_desc, LINK_TELEGRAM_ROW, MobilePages.MAIN),
    link(R.string.usenet_title, R.string.usenet_settings_desc, LINK_USENET_ROW, MobilePages.MAIN),
    link(R.string.settings_arvio_cloud, R.string.settings_cloud_account_desc, phone = MobilePages.CLOUD, page = "accounts"),
    link(R.string.settings_tracking_integrations, R.string.settings_trakt_desc, phone = MobilePages.TRACKING, page = "accounts"),
    link(R.string.news_topics_section, R.string.news_topics_desc, 62, MobilePages.NEWS),
    link(R.string.news_sources_section, R.string.news_sources_desc, 63, MobilePages.NEWS),
    link(R.string.music_sources_title, R.string.music_sources_desc, MUSIC_SOURCES_ROW, MobilePages.MUSIC),
    link(R.string.music_cache_clear, null, MUSIC_CACHE_ROW, MobilePages.MUSIC),
    link(R.string.device_section, R.string.device_section_desc, phone = MobilePages.DEVICE, page = DEVICE_SECTION),
    link(R.string.app_update, R.string.settings_help_app_updates_desc, phone = MobilePages.MAIN, page = UPDATES_SECTION),
    link(R.string.settings_privacy_data_title, R.string.settings_privacy_data_sub_desc, phone = MobilePages.PRIVACY, page = PRIVACY_SECTION),
)
