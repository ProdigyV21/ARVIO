package com.arflix.tv.ui.screens.home

import com.arflix.tv.data.model.Category
import com.arflix.tv.data.model.MediaItem

internal fun MediaItem?.isSameHomeHero(other: MediaItem?): Boolean =
    this != null && other != null && id == other.id && mediaType == other.mediaType &&
        homeHeroSourceKey() == other.homeHeroSourceKey()

private fun MediaItem.homeHeroSourceKey(): String? = status?.takeIf { it.contains(':') }

// Background loads may seed an empty hero or decorate the same item, never change selection.
internal fun HomeUiState.withBackgroundHero(item: MediaItem?, logoUrl: String?): HomeUiState {
    if (item == null || item.isPlaceholder) return this
    return when {
        heroItem == null -> copy(heroItem = item, heroLogoUrl = logoUrl)
        heroItem.isSameHomeHero(item) && heroLogoUrl == null && logoUrl != null ->
            copy(heroLogoUrl = logoUrl)
        else -> this
    }
}

internal fun homeHeroLogo(
    item: MediaItem?,
    logoUrl: String?,
    preloadedItem: MediaItem?,
    preloadedLogoUrl: String?
): String? = logoUrl ?: preloadedLogoUrl?.takeIf { item.isSameHomeHero(preloadedItem) }

/**
 * The hero keeps the card that was focused when it was chosen, so rebuilding Continue Watching
 * left it on the old episode and progress (a launch showed "Continue S1E7" over a row already
 * on S1E8) until focus moved. When the hero is the Continue Watching card of [previous] and that
 * card moved on in [row], its playback fields follow; the details loaded for the hero stay.
 */
internal fun HomeUiState.withContinueWatchingHero(previous: List<Category>, row: List<MediaItem>): HomeUiState {
    val hero = heroItem ?: return this
    val before = previous.firstOrNull { it.id == "continue_watching" }?.items
        ?.firstOrNull { hero.isSameHomeHero(it) } ?: return this
    // Chosen from that card, not from another row showing the same title.
    if (before.subtitle != hero.subtitle || before.nextEpisode != hero.nextEpisode) return this
    val card = row.firstOrNull { hero.isSameHomeHero(it) } ?: return this
    val updated = hero.copy(
        subtitle = card.subtitle,
        progress = card.progress,
        episodeStill = card.episodeStill ?: hero.episodeStill.takeIf { card.nextEpisode == hero.nextEpisode },
        nextEpisode = card.nextEpisode,
        totalEpisodes = card.totalEpisodes,
        watchedEpisodes = card.watchedEpisodes,
        timeRemainingMinutes = card.timeRemainingMinutes,
        showPlaybackProgress = card.showPlaybackProgress
    )
    return if (updated == hero) this else copy(heroItem = updated)
}
