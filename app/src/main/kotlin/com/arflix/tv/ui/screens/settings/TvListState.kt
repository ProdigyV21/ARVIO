package com.arflix.tv.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import com.arflix.tv.R
import com.arflix.tv.data.repository.IptvAccountBadge
import com.arflix.tv.data.repository.IptvAccountInfo
import com.arflix.tv.data.repository.IptvAccountInfoParser
import com.arflix.tv.data.repository.IptvPlaylistEntry
import com.arflix.tv.data.repository.IptvSourceStatus
import com.arflix.tv.data.repository.StalkerPortalEntry
import java.net.URI
import java.text.DateFormat
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** A playlist or a portal: on the settings pages both are "a TV list". */
internal data class TvList(
    val id: String,
    val name: String,
    val section: IptvSourceSection,
    /** The server it comes from, without login or path. */
    val host: String,
    val enabled: Boolean,
    /** Films, series or both are shown. */
    val films: Boolean,
    /** Tells whether saved account facts still belong to this login. */
    val fingerprint: String,
)

/** Every TV list in the order they are shown: playlists, then portals. */
internal fun tvLists(playlists: List<IptvPlaylistEntry>, portals: List<StalkerPortalEntry>): List<TvList> =
    playlists.map {
        TvList(it.id, it.name, IptvSourceSection.PLAYLISTS, hostOf(it.m3uUrl), it.enabled, it.importVod != false || it.importSeries != false, IptvAccountInfoParser.fingerprint(it))
    } + portals.map {
        TvList(it.id, it.name, IptvSourceSection.PORTALS, hostOf(it.portalUrl), it.enabled, it.importVod != false || it.importSeries != false, IptvAccountInfoParser.fingerprint(it))
    }

/** Only the server name, because the rest of an address often holds the login. */
internal fun hostOf(address: String): String {
    val first = address.trim().substringBefore(' ')
    val withScheme = if ("://" in first) first else "http://$first"
    return runCatching { URI(withScheme.substringBefore('?')).host }.getOrNull().orEmpty()
}

internal enum class TvListCondition { OFF, REFRESHING, EXPIRED, NO_ANSWER, SENT_NOTHING, WORKS, UNKNOWN }

/** What matters most about a list right now. */
internal fun tvListCondition(enabled: Boolean, refreshing: Boolean, status: IptvSourceStatus?, account: IptvAccountBadge?): TvListCondition = when {
    !enabled -> TvListCondition.OFF
    refreshing -> TvListCondition.REFRESHING
    account is IptvAccountBadge.Expired -> TvListCondition.EXPIRED
    status?.problem == IptvSourceStatus.PROBLEM_NO_CHANNELS -> TvListCondition.SENT_NOTHING
    status?.problem != null -> TvListCondition.NO_ANSWER
    status != null && status.loadedAtMs > 0L -> TvListCondition.WORKS
    else -> TvListCondition.UNKNOWN
}

internal fun sameDay(a: Long, b: Long): Boolean {
    val first = Calendar.getInstance().apply { timeInMillis = a }
    val second = Calendar.getInstance().apply { timeInMillis = b }
    return first.get(Calendar.YEAR) == second.get(Calendar.YEAR) && first.get(Calendar.DAY_OF_YEAR) == second.get(Calendar.DAY_OF_YEAR)
}

/** [list] in one line: how many channels it has and since when, or what is wrong with it. */
@Composable
internal fun tvListState(
    list: TvList,
    status: IptvSourceStatus?,
    account: IptvAccountInfo?,
    refreshing: Boolean,
    locale: Locale = Locale.getDefault(),
    hours24: Boolean = true,
): SourceState {
    val now = remember(status, account) { System.currentTimeMillis() }
    val badge = account?.takeIf { it.sourceFingerprint == list.fingerprint }?.let { IptvAccountInfoParser.badge(it, now) }
    val channels = NumberFormat.getIntegerInstance(locale).format(status?.channels ?: 0)
    val old = if ((status?.channels ?: 0) > 0) stringResource(R.string.list_state_old_channels, channels) else null
    return when (tvListCondition(list.enabled, refreshing, status, badge)) {
        TvListCondition.OFF -> SourceState(SourceTone.OFF, stringResource(R.string.source_state_off))
        TvListCondition.REFRESHING -> SourceState(SourceTone.BUSY, stringResource(R.string.list_state_refreshing))
        TvListCondition.EXPIRED -> SourceState(SourceTone.ATTENTION, stringResource(R.string.list_state_expired))
        TvListCondition.NO_ANSWER -> SourceState(SourceTone.ATTENTION, stringResource(R.string.iptv_status_unreachable), old)
        TvListCondition.SENT_NOTHING -> SourceState(SourceTone.ATTENTION, stringResource(R.string.iptv_status_no_channels), old)
        TvListCondition.UNKNOWN -> SourceState(SourceTone.OFF, list.host.ifEmpty { stringResource(R.string.list_state_unknown) })
        TvListCondition.WORKS -> {
            val loadedAt = status?.loadedAtMs ?: 0L
            val text = if (sameDay(loadedAt, now)) {
                stringResource(R.string.list_state_today, channels, SimpleDateFormat(if (hours24) "HH:mm" else "h:mm a", locale).format(Date(loadedAt)))
            } else {
                stringResource(R.string.list_state_date, channels, DateFormat.getDateInstance(DateFormat.MEDIUM, locale).format(Date(loadedAt)))
            }
            val ends = (badge as? IptvAccountBadge.Warning)?.let { stringResource(R.string.list_state_ends, DateFormat.getDateInstance(DateFormat.LONG, locale).format(Date(it.expiresAtMs))) }
            SourceState(SourceTone.GOOD, text, ends)
        }
    }
}

/** Server, end of the subscription and streams at once, for the top of the menu. */
@Composable
internal fun tvListDetail(list: TvList, account: IptvAccountInfo?, locale: Locale = Locale.getDefault()): String {
    val info = account?.takeIf { it.sourceFingerprint == list.fingerprint }
    return listOfNotNull(
        list.host.takeIf { it.isNotEmpty() },
        info?.expiresAtMs?.takeIf { it > System.currentTimeMillis() }?.let {
            stringResource(R.string.tv_list_valid_until, DateFormat.getDateInstance(DateFormat.LONG, locale).format(Date(it)))
        },
        info?.maxConnections?.let {
            if (it == 1) stringResource(R.string.tv_list_one_stream)
            else stringResource(R.string.tv_list_streams, NumberFormat.getIntegerInstance(locale).format(it))
        },
    ).joinToString(", ")
}
