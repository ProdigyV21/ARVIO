package com.arflix.tv.remote

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavHostController
import com.arflix.tv.data.model.MediaType
import com.arflix.tv.navigation.Screen
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.delay

@EntryPoint
@InstallIn(SingletonComponent::class)
interface RemoteEntryPoint {
    fun remoteHub(): RemoteHub
    fun remoteControl(): RemoteControl
    fun remoteBrowser(): RemoteBrowser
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
                is RemoteCommand.Open -> navController.navigate(routeOf(command)) {
                    // What plays now makes room, instead of waiting underneath.
                    if (command.play) popUpTo(Screen.Player.route) { inclusive = true }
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

internal fun routeOf(open: RemoteCommand.Open): String = when {
    !open.play -> Screen.Details.createRoute(open.mediaType, open.tmdbId, open.season, open.episode)
    // Without a position the details page knows best where to go on.
    open.positionMs == null || open.mediaType == MediaType.TV && open.episode == null ->
        Screen.Details.createRoute(open.mediaType, open.tmdbId, open.season, open.episode, autoPlay = true)
    else -> Screen.Player.createRoute(open.mediaType, open.tmdbId, open.season, open.episode, startPositionMs = open.positionMs)
}
