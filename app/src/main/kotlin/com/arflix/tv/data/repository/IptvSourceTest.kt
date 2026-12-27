package com.arflix.tv.data.repository

import com.arflix.tv.network.IptvProviderRequestGuard
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** What the source form holds, tried before it is saved: a playlist or a portal. */
sealed interface IptvSourceDraft {
    data class Playlist(val entry: IptvPlaylistEntry) : IptvSourceDraft
    data class Portal(val entry: StalkerPortalEntry) : IptvSourceDraft

    companion object {
        /** A login makes it an Xtream source, the way the form saves it. */
        fun playlist(url: String, user: String, password: String, backupUrls: String): IptvSourceDraft {
            val hasLogin = user.isNotBlank() && password.isNotBlank()
            return Playlist(
                IptvPlaylistEntry(
                    id = "", name = "",
                    m3uUrl = if (hasLogin) "${url.trim()} ${user.trim()} ${password.trim()}" else url.trim(),
                    backupUrls = IptvSourceFailover.fromFormInput(
                        backupUrls, if (hasLogin) user else "", if (hasLogin) password else "",
                    ).ifEmpty { null },
                )
            )
        }

        fun portal(url: String, macAddress: String, backupUrls: String): IptvSourceDraft =
            Portal(StalkerPortalEntry("", "", url.trim(), macAddress.trim(), backupUrls = StalkerBackups.fromFormInput(backupUrls)))
    }
}

sealed interface IptvSourceTestResult {
    data class Works(val channels: Int) : IptvSourceTestResult
    /** Nothing answered at the address. */
    data object Unreachable : IptvSourceTestResult
    /** Something answered, but not with channels: a wrong address, login or subscription. */
    data object NoChannels : IptvSourceTestResult
}

/** Loads the channels of [draft] the way Live TV would, without saving anything. */
internal suspend fun IptvRepository.testSourceImpl(draft: IptvSourceDraft): IptvSourceTestResult = withContext(Dispatchers.IO) {
    when (draft) {
        is IptvSourceDraft.Playlist -> testPlaylist(draft.entry)
        is IptvSourceDraft.Portal -> testPortal(draft.entry)
    }
}

/** The user tests or just saved these sources, so their servers are asked again even right after an error. */
internal fun allowSourceRetry(playlists: List<IptvPlaylistEntry>, portals: List<StalkerPortalEntry>) {
    val addresses = playlists.flatMap { IptvSourceFailover.candidates(it.m3uUrl, it.backupUrls) } +
        portals.flatMap { portal -> StalkerBackups.servers(portal).map { it.portalUrl } }
    addresses.mapNotNull { it.toHttpUrlOrNull() }.forEach(IptvProviderRequestGuard.shared::allowRetryNow)
}

private suspend fun IptvRepository.testPlaylist(entry: IptvPlaylistEntry): IptvSourceTestResult {
    // Its own id and no guide discovery: a test must not touch what a saved source uses.
    val draft = normalizePlaylistEntry(entry.copy(id = TEST_SOURCE_ID, importLiveTv = true, epgEnabled = false), 0)
        ?: return IptvSourceTestResult.Unreachable
    allowSourceRetry(listOf(draft), emptyList())
    return try {
        val channels = fetchChannelsForPlaylistWithRetries(draft) { }.size
        if (channels > 0) IptvSourceTestResult.Works(channels) else IptvSourceTestResult.NoChannels
    } catch (error: Exception) {
        if (error is CancellationException) throw error
        if (generateSequence<Throwable>(error) { it.cause }.any { it is IOException }) {
            IptvSourceTestResult.Unreachable
        } else {
            IptvSourceTestResult.NoChannels
        }
    } finally {
        activeSourceUrls.remove(TEST_SOURCE_ID)
    }
}

private suspend fun IptvRepository.testPortal(entry: StalkerPortalEntry): IptvSourceTestResult {
    val draft = StalkerPortalSupport.normalizeStalkerPortalEntry(entry, 0) ?: return IptvSourceTestResult.Unreachable
    val servers = StalkerBackups.servers(draft)
    allowSourceRetry(emptyList(), listOf(draft))
    // A second handshake can end the session of the portal that is playing, so an unchanged portal is asked through that one.
    val saved = configuredPortals().firstOrNull { StalkerBackups.servers(it) == servers }
    val api = if (saved != null) {
        getOrCreateStalkerApi(saved, initializeProfile = true)
    } else {
        openFirstStalkerServer(servers)?.second?.also { opened ->
            opened.getProfile()
            // Sessions with the same MAC address may just have been ended by this one.
            forgetStalkerSessions(servers.mapTo(HashSet()) { it.macAddress })
        }
    } ?: return IptvSourceTestResult.Unreachable
    val channels = runCatching { api.getChannels().size }
        .onFailure { if (it is CancellationException) throw it }
        .getOrDefault(0)
    return if (channels > 0) IptvSourceTestResult.Works(channels) else IptvSourceTestResult.NoChannels
}

private const val TEST_SOURCE_ID = "source_test"
