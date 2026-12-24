package com.arflix.tv.data.assistant

import com.arflix.tv.data.model.CatalogConfig
import com.arflix.tv.data.model.CatalogKind
import com.arflix.tv.data.model.CatalogSourceType
import com.arflix.tv.data.model.IptvChannel
import com.arflix.tv.data.model.PlaylistGroupKey
import com.arflix.tv.data.repository.CatalogRepository
import com.arflix.tv.data.repository.IptvGuideFixes
import com.arflix.tv.data.repository.IptvRepository
import com.arflix.tv.data.repository.IptvTvArrangement
import com.arflix.tv.data.repository.MediaRepository
import com.arflix.tv.data.repository.ProfileManager
import com.arflix.tv.data.repository.guidePlaylistIdOf
import com.arflix.tv.ui.screens.player.subtitles.ai.OwnAiModel
import com.arflix.tv.ui.screens.player.subtitles.ai.PremiumAiError
import com.arflix.tv.ui.screens.player.subtitles.ai.PremiumAiSubtitles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/** A row the assistant proposes, already looked up on TMDB. */
data class AssistantCatalog(
    val title: String,
    val sourceRef: String,
    val count: Int,
    /** TMDB keeps this row up to date; otherwise it is a fixed list. */
    val live: Boolean,
    val preview: List<Title>,
    val notFound: List<String>,
) {
    data class Title(val title: String, val year: Int, val posterPath: String, val rating: String)
}

/** What the assistant answered to [message]. Nothing changes until [ArvioAssistant.apply]. */
data class AssistantProposal(
    val message: String,
    val reply: String,
    /** The server's own notes on this answer; sent along with the next question. */
    val memo: String,
    val catalogs: List<AssistantCatalog>,
    val changes: List<AssistantChange>,
    internal val profileId: String,
    internal val tv: AssistantTvContext,
    internal val catalogRows: Map<String, AssistantCatalogRow>,
) {
    val hasProposal: Boolean get() = catalogs.isNotEmpty() || changes.isNotEmpty()

    /** The name the member knows a reference by. */
    fun nameOf(ref: String): String =
        tv.group(ref)?.label ?: tv.channel(ref)?.name ?: tv.playlist(ref)?.name ?: catalogRows[ref]?.title ?: ref
}

data class AssistantCatalogRow(val id: String, val title: String, val source: String)

/** Requests used this month, or the member's own AI key ([ownKey]), which has no limit of ours. */
data class AssistantUsage(val used: Int, val limit: Int, val ownKey: Boolean = false)

enum class AssistantError { SIGNED_OUT, NO_PREMIUM, MONTHLY_LIMIT, UNAVAILABLE, OFFLINE, OWN_KEY_FAILED, FAILED }

sealed interface AssistantResult<out T> {
    data class Ok<T>(val value: T, val usage: AssistantUsage) : AssistantResult<T>
    data class Failed(val error: AssistantError) : AssistantResult<Nothing>
}

/** What to put back when the member taps Undo. */
class AssistantUndo internal constructor(
    internal val profileId: String,
    internal val catalogs: CatalogRepository.CatalogBackup?,
    internal val tv: IptvTvArrangement?,
)

/**
 * The assistant: included with ARVIO Premium, and for everyone else on their own AI key. Someone says
 * in their own words which catalog they
 * want or how Live TV should look, ARVIO's server (resolver-worker/src/assistant.ts) turns that
 * into a proposal, and [apply] makes the change in the active profile, from where it syncs like
 * any other edit.
 *
 * The server is told names only: catalog titles and the kind of source behind them, TV categories and, when it asks, channel names,
 * each under a short reference. Playlist addresses, logins and provider ids stay on the device,
 * and categories behind the parental PIN are left out altogether.
 */
@Singleton
class ArvioAssistant @Inject constructor(
    private val server: PremiumAiSubtitles,
    private val ownModel: OwnAiModel,
    private val catalogRepository: CatalogRepository,
    private val iptvRepository: IptvRepository,
    private val mediaRepository: MediaRepository,
    private val profileManager: ProfileManager,
) {
    suspend fun usage(): AssistantResult<Unit> {
        val answer = server.request(PATH, null)
        val error = when {
            answer is PremiumAiSubtitles.Answer.Failed -> answer.error
            answer is PremiumAiSubtitles.Answer.Ok && answer.json.optBoolean("available") -> {
                val usage = usageOf(answer.json)
                if (usage.used < usage.limit) return AssistantResult.Ok(Unit, usage)
                PremiumAiError.MONTHLY_LIMIT
            }
            else -> PremiumAiError.UNAVAILABLE
        }
        return if (error in OWN_KEY_INSTEAD && ownModel.isAvailable.first()) AssistantResult.Ok(Unit, OWN_KEY_USAGE)
        else AssistantResult.Failed(errorOf(error))
    }

    private sealed interface Reply {
        data class Ok(val json: JSONObject, val usage: AssistantUsage) : Reply
        data class Failed(val error: AssistantError) : Reply
    }

    /** Asks on Premium, or on the member's own key when Premium can't: not a member, used up, or down. */
    private suspend fun send(body: JSONObject): Reply = when (val answer = server.request(PATH, body)) {
        is PremiumAiSubtitles.Answer.Ok -> Reply.Ok(answer.json, usageOf(answer.json))
        is PremiumAiSubtitles.Answer.Failed ->
            if (answer.error in OWN_KEY_INSTEAD && ownModel.isAvailable.first()) sendOnOwnKey(body)
            else Reply.Failed(errorOf(answer.error))
    }

    /** The server writes the question and reads the answer; the key and the call to its provider stay here. */
    private suspend fun sendOnOwnKey(body: JSONObject): Reply {
        val question = when (val answer = server.requestWithoutTicket(OWN_KEY_PATH, body)) {
            is PremiumAiSubtitles.Answer.Ok -> answer.json
            is PremiumAiSubtitles.Answer.Failed -> return Reply.Failed(ownKeyErrorOf(answer.error))
        }
        val reply = ownModel.complete(question.optString("system"), question.optString("user"))
            ?: return Reply.Failed(AssistantError.OWN_KEY_FAILED)
        val withAnswer = JSONObject(body.toString()).put("answer", reply)
        return when (val answer = server.requestWithoutTicket(OWN_KEY_PATH, withAnswer)) {
            is PremiumAiSubtitles.Answer.Ok -> Reply.Ok(answer.json, OWN_KEY_USAGE)
            is PremiumAiSubtitles.Answer.Failed -> Reply.Failed(ownKeyErrorOf(answer.error))
        }
    }

    suspend fun ask(message: String, earlier: List<AssistantProposal>): AssistantResult<AssistantProposal> = withContext(Dispatchers.Default) {
        val profileId = profileManager.getProfileIdSync()
        val arrangement = iptvRepository.readTvArrangement()
        val rows = catalogRepository.getEditableCatalogs().mapIndexed { index, catalog ->
            "c${index + 1}" to AssistantCatalogRow(catalog.id, catalog.title, sourceOf(catalog))
        }.toMap()
        var tv = tvContext(arrangement)
        val body = JSONObject()
            .put("message", message.take(MAX_MESSAGE_CHARS))
            .put("locale", mediaRepository.contentLanguage)
            .put("turns", JSONArray(earlier.takeLast(MAX_TURNS).map { JSONObject().put("user", it.message).put("memo", it.memo) }))
            .put("catalogs", JSONArray(rows.entries.take(MAX_CATALOGS).map { (ref, row) -> JSONObject().put("ref", ref).put("title", row.title).put("source", row.source) }))
            .put("playlists", JSONArray(tv.playlists.map {
                JSONObject().put("ref", it.ref).put("name", it.name).put("offset", arrangement.guideOffsets[it.id] ?: 0)
            }))
            .put("groups", groupsJson(tv, arrangement))

        var answer = when (val reply = send(body)) {
            is Reply.Failed -> return@withContext AssistantResult.Failed(reply.error)
            is Reply.Ok -> reply
        }
        answer.json.optJSONObject("lookup")?.let { lookup ->
            tv = tv.copy(channels = findChannels(lookup.strings("words"), lookup.strings("groups"), tv, arrangement))
            body.put("channels", channelsJson(tv, arrangement))
            answer = when (val reply = send(body)) {
                is Reply.Failed -> return@withContext AssistantResult.Failed(reply.error)
                is Reply.Ok -> reply
            }
        }
        val json = answer.json
        AssistantResult.Ok(
            AssistantProposal(
                message = message,
                reply = json.optString("reply"),
                memo = json.optString("memo"),
                catalogs = json.objects("catalogs").map(::catalogOf),
                changes = json.objects("changes").map(::changeOf),
                profileId = profileId,
                tv = tv,
                catalogRows = rows,
            ),
            answer.usage,
        )
    }

    /** Makes the proposed changes, or returns null when another profile is active by now. */
    suspend fun apply(proposal: AssistantProposal): AssistantUndo? {
        if (proposal.profileId != profileManager.getProfileIdSync()) return null
        val rowChanges = proposal.changes.filter { it.isCatalogChange }
        val tvChanges = proposal.changes - rowChanges.toSet()
        val rows = proposal.catalogs.filter { it.count > 0 }.map { it.title to it.sourceRef }
        val backup = if (rows.isEmpty() && rowChanges.isEmpty()) null else catalogRepository.backupCatalogs()
        for (change in rowChanges) {
            val ids = change.targets.mapNotNull { proposal.catalogRows[it]?.id }
            when (change.type) {
                "catalog_rename" -> ids.forEach { catalogRepository.renameCatalog(it, change.name) }
                "catalog_remove" -> ids.forEach { catalogRepository.removeCustomCatalog(it) }
                "catalog_move" -> ids.forEach { id ->
                    val index = catalogRepository.getEditableCatalogs().indexOfFirst { it.id == id }
                    if (index >= 0) catalogRepository.moveCatalogBy(id, change.position - 1 - index)
                }
            }
        }
        if (rows.isNotEmpty()) catalogRepository.addAssistantCatalogs(rows)
        val before = if (tvChanges.isEmpty()) null else iptvRepository.editTvArrangement("assistant") {
            applyAssistantTvChanges(it, tvChanges, proposal.tv)
        }
        return AssistantUndo(proposal.profileId, backup, before)
    }

    suspend fun undo(undo: AssistantUndo) {
        if (undo.profileId != profileManager.getProfileIdSync()) return
        undo.catalogs?.let { catalogRepository.restoreCatalogs(it) }
        undo.tv?.let { before -> iptvRepository.editTvArrangement("undo assistant") { before } }
    }

    // ---- What the assistant is told about Live TV ----

    private suspend fun tvContext(arrangement: IptvTvArrangement): AssistantTvContext {
        val counts = groupCounts()
        if (counts.isEmpty()) return AssistantTvContext()
        val config = iptvRepository.observeConfig().first()
        val names = config.playlists.associate { it.id to it.name } + config.stalkerPortals.associate { it.id to it.name }
        val playlists = counts.map { it.first }.distinct().take(MAX_PLAYLISTS).mapIndexed { index, id ->
            // Some players save the address as the name; that is not for the server.
            val name = names[id].orEmpty().takeIf { it.isNotBlank() && "://" !in it } ?: "Playlist ${index + 1}"
            AssistantTvContext.Playlist("p${index + 1}", id, name)
        }
        val locked = arrangement.lockedGroups.toSet()
        val ranks = arrangement.groupOrder.withIndex().associate { (index, key) -> key to index }
        val groups = playlists.flatMap { playlist ->
            counts.filter { it.first == playlist.id }
                .map { (id, group, count) -> Triple(PlaylistGroupKey.build(id, group), group, count) }
                .filter { it.first !in locked }
                .sortedBy { ranks[it.first] ?: Int.MAX_VALUE }
                .map { (key, group, count) -> AssistantTvContext.Group("", playlist.id, group, arrangement.groupNames[key] ?: group, count) }
        }
        return AssistantTvContext(playlists, groups.mapIndexed { index, group -> group.copy(ref = "g${index + 1}") })
    }

    /** (playlist id, category, channels) of every category, from the stored channel list. */
    private suspend fun groupCounts(): List<Triple<String, String, Int>> {
        val stored = withContext(Dispatchers.IO) { iptvRepository.pagedPlaylistGroupCounts() }.filter { it.first.isNotBlank() && it.third > 0 }
        val rows = stored.ifEmpty {
            loadedChannels().groupingBy { guidePlaylistIdOf(it.id) to it.group }.eachCount().map { (key, count) -> Triple(key.first, key.second, count) }
        }
        return rows.map { (id, group, count) -> Triple(id, group.trim().ifBlank { "Ungrouped" }, count) }.distinctBy { it.first to it.second }
    }

    private suspend fun loadedChannels(): List<IptvChannel> =
        (iptvRepository.getMemoryCachedSnapshot() ?: iptvRepository.getCachedSnapshotOrNull())?.channels.orEmpty()

    private suspend fun findChannels(
        words: List<String>,
        groupRefs: List<String>,
        tv: AssistantTvContext,
        arrangement: IptvTvArrangement,
    ): List<AssistantTvContext.Channel> = withContext(Dispatchers.IO) {
        val groups = groupRefs.mapNotNull(tv::group)
        val share = (MAX_CHANNELS / (words.size + groups.size).coerceAtLeast(1)).coerceAtLeast(MIN_CHANNELS_PER_SEARCH)
        val paged = iptvRepository.pagedChannelsReady()
        val loaded = if (paged) emptyList() else loadedChannels()
        val found = words.flatMap { word ->
            if (paged) iptvRepository.pagedSearchChannels(word, share)
            else loaded.asSequence().filter { it.name.contains(word, ignoreCase = true) }.take(share).toList()
        } + groups.flatMap { group ->
            if (paged) iptvRepository.pagedChannelWindow(group.playlistId, group.name, 0, share)
            else loaded.asSequence().filter { guidePlaylistIdOf(it.id) == group.playlistId && it.group.trim() == group.name }.take(share).toList()
        }
        val locked = arrangement.lockedGroups.toSet()
        val now = System.currentTimeMillis()
        val withGuide = runCatching { iptvRepository.cachedGuideChannelIds(now, now + GUIDE_WINDOW_MS) }.getOrDefault(emptySet())
        val fixes = IptvGuideFixes(arrangement.guideSources)
        found.distinctBy { it.id }
            .map { it to PlaylistGroupKey.build(guidePlaylistIdOf(it.id), it.group.trim().ifBlank { "Ungrouped" }) }
            .filter { (_, key) -> key !in locked }
            .take(MAX_CHANNELS)
            .mapIndexed { index, (channel, key) ->
                AssistantTvContext.Channel("h${index + 1}", channel.id, channel.name, key, fixes.guideChannelOf(channel.id) in withGuide)
            }
    }

    private fun groupsJson(tv: AssistantTvContext, arrangement: IptvTvArrangement): JSONArray {
        val hidden = arrangement.hiddenGroups.toSet()
        val favorites = arrangement.favoriteGroups.toSet()
        val playlistRefs = tv.playlists.associate { it.id to it.ref }
        // On a huge playlist the hidden categories go first; "show only" still covers them (see AssistantTvChanges).
        val sent = tv.groups.sortedBy { it.key in hidden }.take(MAX_GROUPS).toSet()
        return JSONArray(tv.groups.filter { it in sent }.map { group ->
            JSONObject()
                .put("ref", group.ref)
                .put("playlist", playlistRefs[group.playlistId])
                .put("name", group.label)
                .put("count", group.count)
                .put("hidden", group.key in hidden)
                .put("favorite", group.name in favorites || group.key in favorites)
        })
    }

    private fun channelsJson(tv: AssistantTvContext, arrangement: IptvTvArrangement): JSONArray {
        val favorites = arrangement.favoriteChannels.toSet()
        return JSONArray(tv.channels.orEmpty().map { channel ->
            JSONObject()
                .put("ref", channel.ref)
                .put("name", channel.name)
                .put("group", arrangement.groupNames[channel.groupKey] ?: PlaylistGroupKey(channel.groupKey).groupName)
                .put("favorite", channel.id in favorites)
                .put("guide", channel.hasGuide)
        })
    }

    companion object {
        private const val PATH = "/ai/assistant"
        private const val OWN_KEY_PATH = "/ai/assistant/own"
        private val OWN_KEY_USAGE = AssistantUsage(used = 0, limit = 0, ownKey = true)
        private val OWN_KEY_INSTEAD =
            setOf(PremiumAiError.SIGNED_OUT, PremiumAiError.NO_PREMIUM, PremiumAiError.MONTHLY_LIMIT, PremiumAiError.UNAVAILABLE)
        // The server's limits (resolver-worker/src/assistant.ts).
        const val MAX_MESSAGE_CHARS = 600
        private const val MAX_TURNS = 4
        private const val MAX_CATALOGS = 200
        private const val MAX_PLAYLISTS = 30
        private const val MAX_GROUPS = 600
        private const val MAX_CHANNELS = 500
        private const val MIN_CHANNELS_PER_SEARCH = 20
        private const val GUIDE_WINDOW_MS = 6 * 60 * 60 * 1000L

        /** Where a row's titles come from, in words the server knows; a list's name, never its address or maker. */
        internal fun sourceOf(catalog: CatalogConfig): String {
            val ref = catalog.sourceRef.orEmpty()
            val list = catalog.sourceUrl.orEmpty().substringBefore('?').substringBefore('#').trimEnd('/').substringAfterLast('/')
            return when {
                ref.startsWith("tmdb:titles:") -> "fixed list"
                ref.startsWith("tmdb:discover:") -> "live TMDB list ${ref.removePrefix("tmdb:discover:")}"
                catalog.kind == CatalogKind.COLLECTION_RAIL -> "folder of collections"
                catalog.id == "favorite_tv" -> "the member's favourite Live TV channels"
                catalog.id == MediaRepository.BASED_ON_WATCHED_CATALOG_ID -> "picked by ARVIO from what the member watched"
                else -> when (catalog.sourceType) {
                    CatalogSourceType.MDBLIST -> "MDBList list $list"
                    CatalogSourceType.TRAKT -> "Trakt list $list"
                    CatalogSourceType.SIMKL -> "Simkl list"
                    CatalogSourceType.TMDB -> "TMDB page"
                    CatalogSourceType.ADDON -> "add-on ${catalog.addonName.orEmpty()}".trim()
                    CatalogSourceType.HOME_SERVER -> "the member's home server"
                    CatalogSourceType.YOUTUBE -> "YouTube videos the member added"
                    CatalogSourceType.PREINSTALLED -> "built into ARVIO"
                }
            }
        }

        internal fun usageOf(json: JSONObject) = AssistantUsage(json.optInt("used"), json.optInt("limit"))

        private fun errorOf(error: PremiumAiError) = when (error) {
            PremiumAiError.SIGNED_OUT -> AssistantError.SIGNED_OUT
            PremiumAiError.NO_PREMIUM -> AssistantError.NO_PREMIUM
            PremiumAiError.MONTHLY_LIMIT -> AssistantError.MONTHLY_LIMIT
            PremiumAiError.UNAVAILABLE -> AssistantError.UNAVAILABLE
            PremiumAiError.OFFLINE -> AssistantError.OFFLINE
            PremiumAiError.TOO_LARGE, PremiumAiError.TRANSIENT -> AssistantError.FAILED
        }

        /** Without Premium the server only limits the pace: "used up this month" does not exist there. */
        private fun ownKeyErrorOf(error: PremiumAiError) =
            if (error == PremiumAiError.MONTHLY_LIMIT) AssistantError.FAILED else errorOf(error)

        internal fun catalogOf(json: JSONObject) = AssistantCatalog(
            title = json.optString("title"),
            sourceRef = json.optString("sourceRef"),
            count = json.optInt("count"),
            live = json.optBoolean("live"),
            preview = json.objects("preview").map {
                AssistantCatalog.Title(it.optString("title"), it.optInt("year"), it.optString("poster"), it.optString("rating"))
            },
            notFound = json.strings("notFound"),
        )

        internal fun changeOf(json: JSONObject) = AssistantChange(
            type = json.optString("type"),
            targets = json.strings("targets"),
            name = json.optString("name"),
            position = json.optInt("position"),
            minutes = json.optInt("minutes"),
            source = json.optString("source"),
        )

        private fun JSONObject.objects(key: String): List<JSONObject> =
            optJSONArray(key)?.let { array -> (0 until array.length()).mapNotNull(array::optJSONObject) }.orEmpty()

        private fun JSONObject.strings(key: String): List<String> =
            optJSONArray(key)?.let { array -> (0 until array.length()).map(array::optString).filter { it.isNotBlank() } }.orEmpty()
    }
}
