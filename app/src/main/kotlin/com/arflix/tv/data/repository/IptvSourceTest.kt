package com.arflix.tv.data.repository

import com.arflix.tv.data.model.IptvChannel
import com.arflix.tv.network.IptvProviderRequestGuard
import com.arflix.tv.network.OkHttpProvider
import com.arflix.tv.network.isIptvProviderRequestPaused
import com.google.gson.JsonObject
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import java.io.EOFException
import java.io.IOException
import java.net.ConnectException
import java.net.ProtocolException
import java.net.UnknownHostException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request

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

/** What a source turned out to hold. Null is what the provider does not tell. */
data class IptvSourceContents(
    val channels: Int,
    val groups: Int = 0,
    val films: Int? = null,
    val series: Int? = null,
    /** How many days the TV guide looks ahead; null when only [hasGuide] is known, or nothing. */
    val guideDays: Int? = null,
    val hasGuide: Boolean? = null,
    val validUntilMs: Long? = null,
    val streamsAtOnce: Int? = null,
)

sealed interface IptvSourceTestResult {
    data class Works(val contents: IptvSourceContents) : IptvSourceTestResult {
        constructor(channels: Int) : this(IptvSourceContents(channels))
    }
    /** The provider answered and did not accept the login, or refused the link. */
    data object LoginRefused : IptvSourceTestResult
    /** The login is right, the subscription is over or switched off. */
    data class Ended(val sinceMs: Long?) : IptvSourceTestResult
    /** The server answered that this address does not exist, or with a web page. */
    data object NotAList : IptvSourceTestResult
    /** Nothing answered at the address. */
    data object Unreachable : IptvSourceTestResult
    /** Too many requests lately: the app or the provider makes us wait. */
    data object Paused : IptvSourceTestResult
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
    val login = if (hasXtreamQueryLogin(draft.m3uUrl)) resolveXtreamCredentials(draft.m3uUrl) else null
    val answer = login?.let { askXtreamLogin(it) } ?: XtreamLoginAnswer.Unknown
    if (draft.backupUrls.isNullOrEmpty()) {
        when (answer) {
            is XtreamLoginAnswer.Failed -> return answer.result
            is XtreamLoginAnswer.Accepted, XtreamLoginAnswer.Unknown -> Unit
        }
    }
    val channels = try {
        if (login != null) fetchChannelsForPlaylistWithRetries(draft) { } else fetchTestPlaylist(draft)
    } catch (error: Exception) {
        if (error is CancellationException) throw error
        return (answer as? XtreamLoginAnswer.Failed)?.result ?: sourceTestFailure(error)
    } finally {
        activeSourceUrls.remove(TEST_SOURCE_ID)
    }
    if (channels.isEmpty()) return (answer as? XtreamLoginAnswer.Failed)?.result ?: IptvSourceTestResult.NoChannels
    val found = IptvSourceContents(channels = channels.size, groups = channels.distinctBy { it.group }.size)
    if (answer !is XtreamLoginAnswer.Accepted || login == null) {
        val hasGuide = if (draft.allEpgUrls().isNotEmpty()) true else discoverM3uHeaderEpgUrls(draft.m3uUrl)?.isNotEmpty()
        return IptvSourceTestResult.Works(found.copy(hasGuide = hasGuide))
    }
    return IptvSourceTestResult.Works(
        found.copy(
            films = countXtreamCatalog(login, "get_vod_streams"),
            series = countXtreamCatalog(login, "get_series"),
            guideDays = xtreamGuideDays(login, channels),
            validUntilMs = answer.info.expiresAtMs,
            streamsAtOnce = answer.info.maxConnections,
        )
    )
}

/** Main address first, then the backups, without the request block a refused link would cause: the next try may be right. */
private suspend fun IptvRepository.fetchTestPlaylist(draft: IptvPlaylistEntry): List<IptvChannel> {
    var firstError: Exception? = null
    IptvSourceFailover.candidates(draft.m3uUrl, draft.backupUrls).forEach { url ->
        try {
            val channels = try {
                downloadTestPlaylist(url)
            } catch (error: IOException) {
                // The server is there, so the link may be fine: once more before it is called wrong.
                if (!wasCutOff(error)) throw error
                downloadTestPlaylist(url)
            }
            if (channels.isNotEmpty()) return channels
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (firstError == null) firstError = error
        }
    }
    firstError?.let { throw it }
    return emptyList()
}

private suspend fun IptvRepository.downloadTestPlaylist(url: String): List<IptvChannel> =
    runInterruptible { fetchAndParseM3uOnce(url, { }, iptvTestHttpClient, discoverGuide = false) }

/** The connection closed before the whole answer had come in. */
private fun wasCutOff(error: Throwable): Boolean =
    generateSequence(error) { it.cause }.take(16).any { it is EOFException || it is ProtocolException }

/** What a failed download says about the address. */
internal fun sourceTestFailure(error: Throwable): IptvSourceTestResult {
    val causes = generateSequence(error) { it.cause }.take(16).toList()
    val status = causes.firstNotNullOfOrNull { (it as? IptvPlaylistStatusException)?.status }
    return when {
        isIptvProviderRequestPaused(error) || status == 429 -> IptvSourceTestResult.Paused
        status == 401 || status == 403 -> IptvSourceTestResult.LoginRefused
        status == 404 || causes.any { it is IptvNotAPlaylistException } -> IptvSourceTestResult.NotAList
        causes.any { it is IOException } || (status != null && status >= 500) -> IptvSourceTestResult.Unreachable
        else -> IptvSourceTestResult.NoChannels
    }
}

internal sealed interface XtreamLoginAnswer {
    data class Accepted(val info: IptvAccountInfo) : XtreamLoginAnswer
    data class Failed(val result: IptvSourceTestResult) : XtreamLoginAnswer
    /** The panel does not tell, so only its channels can. */
    data object Unknown : XtreamLoginAnswer
}

/** What [body] under HTTP [status] says about the login it was asked with. */
internal fun readXtreamLogin(status: Int, body: String?, nowMs: Long): XtreamLoginAnswer {
    if (status == 401 || status == 403) return XtreamLoginAnswer.Failed(IptvSourceTestResult.LoginRefused)
    if (status == 429) return XtreamLoginAnswer.Failed(IptvSourceTestResult.Paused)
    if (status !in 200..299) return XtreamLoginAnswer.Unknown
    if (IptvAccountInfoParser.isXtreamLoginRefused(body)) return XtreamLoginAnswer.Failed(IptvSourceTestResult.LoginRefused)
    val info = IptvAccountInfoParser.parseXtream(body, fingerprint = "", nowMs = nowMs) ?: return XtreamLoginAnswer.Unknown
    if (info.status == IptvAccountInfo.STATUS_EXPIRED) {
        return XtreamLoginAnswer.Failed(IptvSourceTestResult.Ended(info.expiresAtMs?.takeIf { it <= nowMs }))
    }
    return XtreamLoginAnswer.Accepted(info)
}

private suspend fun IptvRepository.askXtreamLogin(login: XtreamCredentials): XtreamLoginAnswer {
    val url = "${login.baseUrl}/player_api.php".toHttpUrlOrNull()
        ?.newBuilder()
        ?.addQueryParameter("username", login.username)
        ?.addQueryParameter("password", login.password)
        ?.build() ?: return XtreamLoginAnswer.Unknown
    val request = Request.Builder().url(url)
        .header("User-Agent", OkHttpProvider.userAgentOr(IPTV_USER_AGENT))
        .header("Accept", "application/json,*/*")
        .build()
    return try {
        runInterruptible {
            iptvTestHttpClient.newCall(request).execute().use { response ->
                readXtreamLogin(response.code, response.peekBody(MAX_LOGIN_ANSWER_BYTES).string(), System.currentTimeMillis())
            }
        }
    } catch (error: IOException) {
        when {
            isIptvProviderRequestPaused(error) -> XtreamLoginAnswer.Failed(IptvSourceTestResult.Paused)
            error is UnknownHostException || error is ConnectException -> XtreamLoginAnswer.Failed(IptvSourceTestResult.Unreachable)
            else -> XtreamLoginAnswer.Unknown
        }
    }
}

/** How many entries the catalog has, read without keeping them. Null when it does not come within [COUNT_TIMEOUT_MS]. */
private suspend fun IptvRepository.countXtreamCatalog(login: XtreamCredentials, action: String): Int? = withTimeoutOrNull(COUNT_TIMEOUT_MS) {
    requestJson(
        "${login.baseUrl}/player_api.php?username=${login.username}&password=${login.password}&action=$action",
        Int::class.javaObjectType,
        client = iptvCatalogHttpClient,
        parser = ::countJsonEntries,
    )
}

/** The number of entries in a JSON array, or in an object with one entry per key. */
internal fun countJsonEntries(source: java.io.Reader): Int {
    val reader = JsonReader(source).apply { isLenient = true }
    var count = 0
    when (reader.peek()) {
        JsonToken.BEGIN_ARRAY -> {
            reader.beginArray()
            while (reader.hasNext()) { reader.skipValue(); count++ }
        }
        JsonToken.BEGIN_OBJECT -> {
            reader.beginObject()
            while (reader.hasNext()) {
                reader.nextName()
                // An error message is an object as well, with texts instead of entries.
                if (reader.peek() == JsonToken.BEGIN_OBJECT) count++
                reader.skipValue()
            }
        }
        else -> Unit
    }
    return count
}

/** Asks the whole guide of a few channels that have one, and tells how far it goes. */
private suspend fun IptvRepository.xtreamGuideDays(login: XtreamCredentials, channels: List<IptvChannel>): Int? {
    val nowMs = System.currentTimeMillis()
    channels.asSequence().filter { !it.epgId.isNullOrBlank() }.mapNotNull { it.xtreamStreamId }.take(GUIDE_CHANNELS_TO_ASK).forEach { id ->
        val answer: JsonObject? = withTimeoutOrNull(COUNT_TIMEOUT_MS) {
            requestJson(
                "${login.baseUrl}/player_api.php?username=${login.username}&password=${login.password}&action=get_simple_data_table&stream_id=$id",
                JsonObject::class.java,
                client = xtreamLookupHttpClient,
            )
        }
        guideDaysAhead(answer, nowMs)?.let { return it }
    }
    return null
}

internal fun guideDaysAhead(answer: JsonObject?, nowMs: Long): Int? {
    val listings = answer?.get("epg_listings")?.takeIf { it.isJsonArray }?.asJsonArray ?: return null
    val lastEndMs = listings.maxOfOrNull { entry ->
        runCatching { entry.asJsonObject.get("stop_timestamp").asString.toLong() * 1000 }.getOrDefault(0L)
    } ?: return null
    if (lastEndMs <= nowMs) return null
    return ((lastEndMs - nowMs + DAY_MS / 2) / DAY_MS).toInt().coerceAtLeast(1)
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
    val channels = runCatching { api.getChannels() }
        .onFailure { if (it is CancellationException) throw it }
        .getOrDefault(emptyList())
    val info = runCatching { IptvAccountInfoParser.parseStalker(api.getAccountInfoBody(), "", System.currentTimeMillis()) }
        .onFailure { if (it is CancellationException) throw it }
        .getOrNull()
    if (channels.isEmpty()) {
        return if (info?.status == IptvAccountInfo.STATUS_EXPIRED) IptvSourceTestResult.Ended(info.expiresAtMs) else IptvSourceTestResult.NoChannels
    }
    return IptvSourceTestResult.Works(
        IptvSourceContents(
            channels = channels.size,
            groups = channels.distinctBy { it.group }.size,
            validUntilMs = info?.expiresAtMs,
            streamsAtOnce = info?.maxConnections,
        )
    )
}

private const val TEST_SOURCE_ID = "source_test"
private const val MAX_LOGIN_ANSWER_BYTES = 256L * 1024
private const val COUNT_TIMEOUT_MS = 25_000L
private const val GUIDE_CHANNELS_TO_ASK = 3
private const val DAY_MS = 24L * 60 * 60 * 1000
