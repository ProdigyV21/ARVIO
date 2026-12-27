package com.arflix.tv.data.repository

import com.arflix.tv.data.api.StremioStream
import com.arflix.tv.data.model.StreamBehaviorHints
import com.arflix.tv.data.model.StreamSource
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

/**
 * Something an addon sent in place of a playable source: a message, e.g. AIOStreams' "[❌] Comet —
 * Invalid API key", or a link to a title in another app, e.g. WatchHub's Prime Video entry. Shown
 * in the source list instead of being dropped, so "no sources" comes with its reason.
 */
data class AddonNotice(
    val addonId: String,
    val addonName: String,
    val title: String,
    val message: String,
    /** Set on a title in another app: its links, best one first, for phones and tablets and for TVs. */
    val links: List<String> = emptyList(),
    val tvLinks: List<String> = emptyList()
) {
    val opensOtherApp: Boolean get() = links.isNotEmpty() || tvLinks.isNotEmpty()
}

/**
 * Collects [AddonNotice]s for one source search. Put it in the search's coroutine context; the
 * addon fetches below it record into it without threading a list through every call.
 */
internal class AddonNoticeSink : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<AddonNoticeSink>

    private val notices = ConcurrentLinkedQueue<AddonNotice>()

    fun add(notice: AddonNotice) {
        notices.add(notice)
    }

    fun snapshot(): List<AddonNotice> = notices.toList().distinct()
}

/** Why a connected home server gives no sources, among the messages of the addons. */
internal fun homeServerNotices(
    problems: List<HomeServerConnectionProblem>,
    text: (Int, String) -> String
): List<AddonNotice> = problems.map { problem ->
    AddonNotice(
        addonId = HomeServerRepository.ADDON_ID,
        addonName = problem.serverName,
        title = problem.serverName,
        message = text(problem.reason.messageRes, problem.serverName)
    )
}

private const val AIOSTREAMS_INFO_URL = "https://github.com/Viren070/AIOStreams"

/**
 * AIOStreams reports failures as link-less streams pointing at its GitHub page, named "[❌] <what>"
 * with the reason in the description. Its statistics rows use the same link without the ❌, and
 * are left out.
 */
internal fun aioStreamsNotices(
    streams: List<StremioStream>,
    addonId: String,
    addonName: String
): List<AddonNotice> = streams.mapNotNull { stream ->
    if (stream.url != null || stream.infoHash != null || stream.ytId != null) return@mapNotNull null
    if (stream.externalUrl?.trim()?.trimEnd('/')?.equals(AIOSTREAMS_INFO_URL, ignoreCase = true) != true) {
        return@mapNotNull null
    }
    val name = stream.name?.trim().orEmpty()
    if (!name.contains("❌")) return@mapNotNull null
    val title = name.replace("[❌]", "").replace("❌", "").trim().ifBlank { addonName }
    val message = (stream.description ?: stream.title)?.trim().orEmpty()
    AddonNotice(addonId = addonId, addonName = addonName, title = title, message = message)
}

/** Links to a title in another app (Netflix, Prime Video, …), which the player can't play. */
internal fun externalAppLinks(
    streams: List<StremioStream>,
    addonId: String,
    addonName: String
): List<AddonNotice> = streams.mapNotNull { stream ->
    if (!stream.opensOtherApp()) return@mapNotNull null
    // GitHub pages come with an addon's messages and statistics, not with a title to watch.
    if (stream.externalUrl?.contains("github.com/", ignoreCase = true) == true) return@mapNotNull null
    val lines = listOfNotNull(stream.name, stream.title, stream.description)
        .flatMap { it.lines() }.map { it.trim() }.filter { it.isNotBlank() }.distinct()
    AddonNotice(
        addonId = addonId,
        addonName = addonName,
        title = lines.firstOrNull() ?: addonName,
        message = lines.drop(1).joinToString("\n"),
        links = stream.appLinks(isTv = false),
        tvLinks = stream.appLinks(isTv = true)
    )
}

private const val ADDON_NOTICE_ROW_URL = "arvio-addon-notice://"

/**
 * A notice as a display-only row under its addon's sources, like the Telegram search row: listed
 * with its reason after the real sources, never counted, played or pre-warmed.
 */
internal fun addonNoticeRow(index: Int, notice: AddonNotice): StreamSource = StreamSource(
    source = "⚠️ ${notice.title}",
    addonName = notice.addonName,
    addonId = notice.addonId,
    quality = "",
    size = "",
    url = "$ADDON_NOTICE_ROW_URL$index",
    description = notice.message.ifBlank { null }
)

private const val EXTERNAL_LINK_ROW_URL = "arvio-external-link://"

/**
 * A link to another app as a row among its addon's sources. Like a notice it is never played or
 * pre-warmed; selecting it opens the app. [hint] says so under the name, after what the addon
 * says of it ("Subscription", "Rent, Buy").
 */
private fun externalLinkRow(notice: AddonNotice, hint: String, isTv: Boolean): StreamSource = StreamSource(
    source = notice.title,
    addonName = "${notice.addonName} - ${notice.title}",
    addonId = notice.addonId,
    quality = "",
    size = "",
    url = EXTERNAL_LINK_ROW_URL +
        (if (isTv) notice.tvLinks else notice.links).joinToString("\n"),
    behaviorHints = StreamBehaviorHints(provider = notice.message.lines().first(), sourceLabel = hint),
    description = notice.message.takeIf { '\n' in it }
)

/** The links an external-link row opens, best one first; empty for every other row. */
internal fun externalLinksOf(stream: StreamSource): List<String> =
    stream.url?.takeIf { it.startsWith(EXTERNAL_LINK_ROW_URL) }
        ?.removePrefix(EXTERNAL_LINK_ROW_URL)?.lines()?.filter { it.isNotBlank() }.orEmpty()

internal fun isExternalLinkRow(stream: StreamSource): Boolean =
    stream.url?.startsWith(EXTERNAL_LINK_ROW_URL) == true

/** Every notice as the row the source list shows for it. */
internal fun addonNoticeRows(notices: List<AddonNotice>, opensAppHint: String, isTv: Boolean): List<StreamSource> =
    notices.mapIndexed { index, notice ->
        if (notice.opensOtherApp) externalLinkRow(notice, opensAppHint, isTv) else addonNoticeRow(index, notice)
    }

internal fun isAddonNoticeRow(stream: StreamSource): Boolean =
    stream.url?.startsWith(ADDON_NOTICE_ROW_URL) == true
