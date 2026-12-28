package com.arflix.tv.data.repository

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import com.arflix.tv.data.model.IptvChannel
import com.arflix.tv.data.model.IptvVodSourceIds
import com.arflix.tv.data.model.StalkerVodLink
import com.arflix.tv.data.model.StreamSource
import com.arflix.tv.network.IptvAccountAvailability
import com.arflix.tv.network.IptvProviderAccount
import com.google.gson.JsonObject
import com.google.gson.reflect.TypeToken
import java.util.Locale
import kotlinx.coroutines.flow.first
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient

internal suspend fun IptvRepository.fetchXtreamAccountInfo(playlist: IptvPlaylistEntry, client: OkHttpClient): IptvAccountInfo? {
    val fingerprint = IptvAccountInfoParser.fingerprint(playlist)
    val now = System.currentTimeMillis()
    // An independently configured EPG feed can belong to a different account.
    val creds = resolveXtreamCredentials(playlist.m3uUrl)
        ?: return IptvAccountInfoParser.unavailable(fingerprint, now)
    val url = "${creds.baseUrl}/player_api.php".toHttpUrlOrNull()
        ?.newBuilder()
        ?.addQueryParameter("username", creds.username)
        ?.addQueryParameter("password", creds.password)
        ?.build()
        ?.toString()
        ?: return IptvAccountInfoParser.unavailable(fingerprint, now)
    val body: JsonObject? = requestJson(url, JsonObject::class.java, client = client)
    return IptvAccountInfoParser.parseXtream(body?.toString(), fingerprint, System.currentTimeMillis())
}

internal fun IptvRepository.accountInfoKey(): Preferences.Key<String> =
    profileManager.profileStringKey("iptv_account_info")

internal fun IptvRepository.decodeAccountInfo(raw: String?): Map<String, IptvAccountInfo> {
    if (raw.isNullOrBlank()) return emptyMap()
    return runCatching {
        val type = TypeToken.getParameterized(
            Map::class.java, String::class.java, IptvAccountInfo::class.java
        ).type
        gson.fromJson<Map<String, IptvAccountInfo>>(raw, type)
    }.getOrNull().orEmpty()
}

/** Read from the stored entry, which saving may have rewritten from what was typed. */
internal suspend fun IptvRepository.savedSourceLimitFingerprint(sourceId: String): String? {
    val config = observePersonalConfig().first()
    return config.playlists.firstOrNull { it.id == sourceId }?.let(::iptvConnectionLimitFingerprint)
        ?: config.stalkerPortals.firstOrNull { it.id == sourceId }?.let(::iptvConnectionLimitFingerprint)
}

/** One configured playlist or portal as the limit policy sees it. */
internal class IptvLimitSource(
    val id: String,
    val limitFingerprint: String,
    val infoFingerprint: String,
    /** Every account its streams can count against; an EPG login can differ from the M3U one. */
    val streamAccounts: Set<IptvProviderAccount>,
    val primaryAccount: IptvProviderAccount?,
    /** The account its stored [IptvAccountInfo] describes. */
    val infoAccount: IptvProviderAccount?,
)

internal fun IptvRepository.iptvLimitSources(config: IptvConfig): List<IptvLimitSource> =
    config.playlists.ifEmpty { activePlaylists(config) }.map { playlist ->
        val m3uAccount = iptvM3uAccount(playlist)
        val playlistAccount = iptvPlaylistAccount(playlist)
        IptvLimitSource(
            id = playlist.id,
            limitFingerprint = iptvConnectionLimitFingerprint(playlist),
            infoFingerprint = IptvAccountInfoParser.fingerprint(playlist),
            streamAccounts = setOfNotNull(m3uAccount, playlistAccount),
            primaryAccount = playlistAccount ?: m3uAccount,
            infoAccount = m3uAccount
        )
    } + config.stalkerPortals.map { portal ->
        val account = IptvProviderAccount.stalker(portal.portalUrl, portal.macAddress)
        IptvLimitSource(
            id = portal.id,
            limitFingerprint = iptvConnectionLimitFingerprint(portal),
            infoFingerprint = IptvAccountInfoParser.fingerprint(portal),
            streamAccounts = setOfNotNull(account),
            primaryAccount = account,
            infoAccount = account
        )
    }

internal fun iptvConnectionLimitFor(
    account: IptvProviderAccount,
    sources: List<IptvLimitSource>,
    limits: Map<String, Map<String, String>>,
): IptvConnectionLimit = strictestIptvConnectionLimit(
    sources.filter { account in it.streamAccounts }
        .map { storedIptvConnectionLimit(limits[it.id], it.limitFingerprint) }
)

internal fun iptvPolicyFor(
    account: IptvProviderAccount?,
    sources: List<IptvLimitSource>,
    limits: Map<String, Map<String, String>>,
    info: Map<String, IptvAccountInfo>,
): IptvStreamPolicy? {
    if (account == null) return null
    val owners = sources.filter { account in it.streamAccounts }
    val allowance = owners
        .mapNotNull { reliableIptvAllowance(info[it.id], it.infoFingerprint, it.infoAccount, account) }
        .minOrNull()
    return iptvStreamPolicy(
        account, iptvConnectionLimitFor(account, sources, limits), allowance, IptvAccountAvailability.latestUsage.fresh(account),
        unansweredPanel = hasUnansweredPanel(account, owners, info)
    )
}

/** An Xtream login has a panel to ask, unless that panel already answered without naming a number of connections. */
private fun hasUnansweredPanel(
    account: IptvProviderAccount,
    owners: List<IptvLimitSource>,
    info: Map<String, IptvAccountInfo>,
): Boolean {
    if (account.kind != IptvProviderAccount.Kind.XTREAM) return false
    val asked = owners.filter { it.infoAccount == account }
    return asked.isNotEmpty() && asked.none { source ->
        val answer = info[source.id]
        answer != null && answer.sourceFingerprint == source.infoFingerprint &&
            answer.status == IptvAccountInfo.STATUS_ACTIVE && (answer.maxConnections ?: 0) <= 0
    }
}

/** Null means no owner: the stream stays untagged, as it is today. Never reads the URL that plays. */
internal fun IptvRepository.iptvChannelAccount(channel: IptvChannel, config: IptvConfig): IptvProviderAccount? {
    if (channel.id.startsWith("stalker:")) {
        val portal = StalkerPortalSupport.portalForChannel(channel.id, config.stalkerPortals) ?: return null
        return IptvProviderAccount.stalker(portal.portalUrl, portal.macAddress)
    }
    val ownerId = StalkerPortalSupport.playlistIdFromChannelId(channel.id)
    val playlist = config.playlists.ifEmpty { activePlaylists(config) }.firstOrNull { it.id == ownerId } ?: return null
    return if (channel.xtreamStreamId != null) iptvPlaylistAccount(playlist) else iptvM3uAccount(playlist)
}

internal fun IptvRepository.iptvVodAccount(stream: StreamSource, config: IptvConfig): IptvProviderAccount? {
    val markerPortalId = stream.url?.let(StalkerVodLink::parseMarker)?.portalId
    val ownerId = stream.iptvSourceId ?: markerPortalId ?: return null
    return if (stream.addonId.trim().lowercase(Locale.US) == IptvVodSourceIds.STALKER) {
        config.stalkerPortals.firstOrNull { it.id == ownerId }
            ?.let { IptvProviderAccount.stalker(it.portalUrl, it.macAddress) }
    } else {
        config.playlists.ifEmpty { activePlaylists(config) }.firstOrNull { it.id == ownerId }
            ?.let(::iptvPlaylistAccount)
    }
}

/** The login Xtream API channels and VOD URLs are built with, which may come from the EPG field. */
private fun IptvRepository.iptvPlaylistAccount(playlist: IptvPlaylistEntry): IptvProviderAccount? {
    val (loginUrl, creds) = (playlist.allEpgUrls() + playlist.m3uUrl)
        .firstNotNullOfOrNull { url -> resolveXtreamCredentials(url)?.let { url to it } } ?: return null
    return if (hasExplicitXtreamLogin(normalizeStoredIptvUrl(loginUrl))) {
        IptvProviderAccount.xtream(creds.baseUrl, creds.username, creds.password)
    } else {
        iptvM3uAccount(playlist)
    }
}

/** A numeric path tail is only a guess at a login, so such a list counts as plain M3U. */
internal fun IptvRepository.iptvM3uAccount(playlist: IptvPlaylistEntry): IptvProviderAccount? {
    val url = normalizeStoredIptvUrl(playlist.m3uUrl)
    val creds = resolveXtreamCredentials(url).takeIf { hasExplicitXtreamLogin(url) }
    return if (creds != null) IptvProviderAccount.xtream(creds.baseUrl, creds.username, creds.password)
    else IptvProviderAccount.m3u(url)
}

private fun hasExplicitXtreamLogin(url: String): Boolean {
    val parsed = url.toHttpUrlOrNull() ?: return false
    val inQuery = listOf("username", "user", "uname").any { !parsed.queryParameter(it).isNullOrBlank() } &&
        listOf("password", "pass", "pwd").any { !parsed.queryParameter(it).isNullOrBlank() }
    val segments = parsed.pathSegments
    return inQuery || (segments.size >= 4 && segments.first().lowercase(Locale.US) in setOf("live", "movie", "series"))
}

internal fun IptvRepository.connectionLimitsKey(): Preferences.Key<String> =
    profileManager.profileStringKey("iptv_connection_limits")

// Plain maps, not a class: release builds rename the fields of unkept classes, and a
// setting must still read after an update.
internal fun IptvRepository.decodeConnectionLimits(raw: String?): Map<String, Map<String, String>> {
    if (raw.isNullOrBlank()) return emptyMap()
    return runCatching {
        val entry = TypeToken.getParameterized(Map::class.java, String::class.java, String::class.java).type
        val type = TypeToken.getParameterized(Map::class.java, String::class.java, entry).type
        gson.fromJson<Map<String, Map<String, String>>>(raw, type)
    }.getOrNull().orEmpty()
}

internal fun IptvRepository.writeConnectionLimits(
    prefs: androidx.datastore.preferences.core.MutablePreferences,
    limits: Map<String, Map<String, String>>,
) {
    if (limits.isEmpty()) prefs.remove(connectionLimitsKey())
    else prefs[connectionLimitsKey()] = gson.toJson(limits)
}
