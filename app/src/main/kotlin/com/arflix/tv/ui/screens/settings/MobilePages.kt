package com.arflix.tv.ui.screens.settings

/**
 * Pages of the phone layout of Settings; a link may name one of them. The main page has the same
 * seven entries as the TV menu, and what is behind them stands in the same groups and order.
 */
internal object MobilePages {
    const val MAIN = "MAIN"

    // The seven entries.
    const val ACCOUNTS = "Accounts"
    const val SOURCES = "Sources"
    const val HOME = "Home"
    const val PLAYBACK = "Playback & Controls"
    const val SUBTITLES = "Audio & Subtitles"
    const val APPEARANCE = "Appearance"
    const val SYSTEM = "System"

    const val PLAYBACK_MORE = "Playback options"
    const val SUBTITLES_MORE = "Subtitle options"
    const val APPEARANCE_MORE = "Interface options"
    const val AI_SUBTITLES = "AI Subtitles"
    const val AI_DUBBING = "AI Dubbing"
    const val SOURCE_ORDER = "Stream Integrations"
    const val NEWS = "News"
    const val MUSIC = "Music"
    const val ADDONS = "Addons"
    const val PLUGINS = "Plugins & Extensions"
    const val CATALOGS = "Catalogs"
    const val LIVE_TV = "TV"
    const val CHANNEL_GROUPS = "IPTV_CATEGORIES"
    const val HOME_SERVER = "Home Server"
    const val TELEGRAM = "Telegram"
    const val USENET = "Usenet"
    const val DEVICE = "Device"
    const val TRACKING = "Tracking Integrations"
    const val PRIVACY = "Privacy & Data"
    const val CLOUD = "Cloud Sync & Account"

    /** The page each page is opened from. */
    private val PARENTS = mapOf(
        ACCOUNTS to MAIN, SOURCES to MAIN, HOME to MAIN, PLAYBACK to MAIN, SUBTITLES to MAIN, APPEARANCE to MAIN, SYSTEM to MAIN,
        CLOUD to ACCOUNTS, TRACKING to ACCOUNTS,
        LIVE_TV to SOURCES, ADDONS to SOURCES, HOME_SERVER to SOURCES, PLUGINS to SOURCES, TELEGRAM to SOURCES, USENET to SOURCES,
        MUSIC to SOURCES, SOURCE_ORDER to SOURCES, CHANNEL_GROUPS to LIVE_TV,
        CATALOGS to HOME,
        PLAYBACK_MORE to PLAYBACK,
        AI_SUBTITLES to SUBTITLES, AI_DUBBING to SUBTITLES, SUBTITLES_MORE to SUBTITLES,
        NEWS to APPEARANCE, APPEARANCE_MORE to APPEARANCE,
        DEVICE to SYSTEM, PRIVACY to SYSTEM,
    )
    val ALL: Set<String> = PARENTS.keys

    fun parentOf(page: String): String = PARENTS[page] ?: MAIN

    /** The page [section] stands for: one of these pages, or a page of the TV. Null when a phone has no such page. */
    fun of(section: String?): String? {
        if (section in ALL) return section
        val location = tvSettingsLocation(section) ?: return null
        fun pageOf(name: String?) = SECTIONS.entries.firstOrNull { it.value == name }?.key
        return pageOf(location.page) ?: pageOf(TV_SETTINGS_MENU[location.menuIndex])
    }

    /** The TV page with the same settings. */
    fun sectionOf(page: String): String? = SECTIONS[page]

    private val SECTIONS = mapOf(
        ACCOUNTS to "accounts",
        SOURCES to SOURCES_SECTION,
        HOME to HOME_SECTION,
        PLAYBACK to "playback",
        SUBTITLES to "language",
        APPEARANCE to "appearance",
        SYSTEM to SYSTEM_SECTION,
        PLAYBACK_MORE to PLAYBACK_MORE_SECTION,
        SUBTITLES_MORE to SUBTITLES_MORE_SECTION,
        APPEARANCE_MORE to INTERFACE_MORE_SECTION,
        AI_SUBTITLES to "ai_subtitles",
        AI_DUBBING to AI_DUBBING_SECTION,
        SOURCE_ORDER to "stream_integrations",
        NEWS to "news",
        MUSIC to "music",
        ADDONS to "stremio",
        PLUGINS to "plugins",
        CATALOGS to "catalogs",
        LIVE_TV to "iptv",
        HOME_SERVER to "home_server",
        DEVICE to DEVICE_SECTION,
        PRIVACY to PRIVACY_SECTION,
    )
}

/** Settings for the big screen: a phone neither shows nor needs them. */
private val NOT_ON_PHONES = setOf(
    49, HOME_BILLBOARD_ROW, TITLE_COLORS_ROW, LIGHT_MODE_ROW, 47, 27, 26, 55, P2P_TORRENTS_ROW, LIVE_TIMESHIFT_ROW, 37,
    // The app version stands on the System page itself.
    LINK_UPDATES_ROW,
)

/** The groups of [page] with the rows a phone has, in the order of the TV page. */
internal fun mobileRowGroups(page: String): List<TvSettingsRowGroup> =
    tvGeneralRowGroups(MobilePages.sectionOf(page) ?: return emptyList())
        .map { group -> TvSettingsRowGroup(group.title, group.rows.filter { it !in NOT_ON_PHONES }) }
        .filter { it.rows.isNotEmpty() }

/** The phone page that shows [row]; null when a phone does not have it. */
internal fun mobilePageOfRow(row: Int): String? = MobilePages.ALL.firstOrNull { page -> mobileRowGroups(page).any { row in it.rows } }
