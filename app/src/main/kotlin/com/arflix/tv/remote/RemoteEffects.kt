package com.arflix.tv.remote

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavHostController
import com.arflix.tv.data.model.AnimeStructuringStyle
import com.arflix.tv.data.model.EpisodeIdentity
import com.arflix.tv.data.model.MediaType
import com.arflix.tv.data.repository.MediaRepository
import com.arflix.tv.data.repository.ProfileManager
import com.arflix.tv.navigation.Screen
import com.arflix.tv.util.AnimeMapper
import com.arflix.tv.util.settingsDataStore
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

@EntryPoint
@InstallIn(SingletonComponent::class)
interface RemoteEntryPoint {
    fun remoteHub(): RemoteHub
    fun remoteControl(): RemoteControl
    fun remoteBrowser(): RemoteBrowser
    fun mediaRepository(): MediaRepository
    fun animeMapper(): AnimeMapper
    fun profileManager(): ProfileManager
}

@Composable
internal fun rememberRemote(): RemoteEntryPoint {
    val context = LocalContext.current
    return remember(context) { EntryPointAccessors.fromApplication(context.applicationContext, RemoteEntryPoint::class.java) }
}

/** Makes the player on screen the one remotes see and control. [playback] is null while nothing plays yet. */
@Composable
internal fun RemotePlayerEffect(playback: () -> RemotePlayback?, onCommand: suspend (RemoteCommand) -> Unit) {
    val remote = rememberRemote()
    val hub = remote.remoteHub()
    val latestPlayback by rememberUpdatedState(playback)
    val latestOnCommand by rememberUpdatedState(onCommand)
    val owner = remember { Any() }
    LaunchedEffect(hub) { hub.commands.collect { latestOnCommand(it) } }
    LaunchedEffect(hub) {
        val control = remote.remoteControl()
        while (true) {
            // Hundreds of subtitles are gone through for it: nothing a player without a remote should pay for.
            if (control.homeEnabled.value || control.cloudEnabled.value) latestPlayback()?.let { hub.publish(owner, it) }
            delay(500)
        }
    }
    DisposableEffect(hub) { onDispose { hub.clear(owner) } }
}

/** Opens what a remote asks for. Every page keeps its own rules, such as those of a kids profile. */
@Composable
internal fun RemoteNavigationEffect(navController: NavHostController, isProfileOpen: Boolean) {
    val context = LocalContext.current
    val remote = rememberRemote()
    DisposableEffect(isProfileOpen) {
        remote.remoteHub().isProfileOpen = isProfileOpen
        onDispose { remote.remoteHub().isProfileOpen = false }
    }
    if (!isProfileOpen) return
    LaunchedEffect(remote) {
        remote.remoteHub().commands.collect { command ->
            when (command) {
                RemoteCommand.Home -> if (!navController.popBackStack(Screen.Home.route, inclusive = false)) navController.navigate(Screen.Home.route)
                is RemoteCommand.Open -> {
                    val shown = if (command.opensPlayer) {
                        val style = context.settingsDataStore.data.first()[remote.profileManager().profileStringKey(AnimeStructuringStyle.PREFERENCE_KEY)]
                        shownEpisode(command, AnimeStructuringStyle.fromId(style), remote.mediaRepository(), remote.animeMapper())
                    } else null
                    navController.navigate(routeOf(command, shown)) {
                        // What plays now makes room, instead of waiting underneath.
                        if (command.play) popUpTo(Screen.Player.route) { inclusive = true }
                    }
                }
                is RemoteCommand.Channel ->
                    // An open Live TV page switches by itself (LiveTvScreen).
                    if (navController.currentDestination?.route != Screen.Tv.route && remote.remoteBrowser().visibleChannel(command.id) != null) {
                        navController.navigate(Screen.Tv.createRoute(command.id)) { popUpTo(Screen.Player.route) { inclusive = true } }
                    }
                else -> Unit
            }
        }
    }
}

/** Without a position the details page knows best where to go on. */
private val RemoteCommand.Open.opensPlayer
    get() = play && positionMs != null && (mediaType != MediaType.TV || episode != null)

/**
 * Remotes name an episode by its TMDB numbers. The player also needs those this profile shows for
 * anime, which the details page gives it otherwise. Null when they are the same or cannot be found.
 */
internal suspend fun shownEpisode(open: RemoteCommand.Open, style: AnimeStructuringStyle, media: MediaRepository, anime: AnimeMapper): EpisodeIdentity? {
    val season = open.season ?: return null
    val episode = open.episode ?: return null
    if (open.mediaType != MediaType.TV || style != AnimeStructuringStyle.BROADCAST) return null
    return try {
        withTimeoutOrNull(5_000) {
            withContext(Dispatchers.IO) {
                // The player tells anime by the genres this keeps in memory.
                val show = media.getTvDetails(open.tmdbId)
                if (!anime.isAnimeContent(open.tmdbId, show.genreIds, show.originalLanguage)) null
                else anime.resolveAnimeSeasonStructure(open.tmdbId)?.identityForTmdb(season, episode)
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}

internal fun routeOf(open: RemoteCommand.Open, shown: EpisodeIdentity? = null): String =
    if (!open.opensPlayer) Screen.Details.createRoute(open.mediaType, open.tmdbId, open.season, open.episode, autoPlay = open.play)
    else Screen.Player.createRoute(
        open.mediaType, open.tmdbId, shown?.displaySeason ?: open.season, shown?.displayEpisode ?: open.episode,
        tmdbSeasonNumber = open.season, tmdbEpisodeNumber = open.episode,
        kitsuId = shown?.kitsuId, kitsuEpisodeNumber = shown?.kitsuEpisode, startPositionMs = open.positionMs,
    )
