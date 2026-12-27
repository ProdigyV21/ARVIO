package com.arflix.tv.data.repository

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import kotlin.math.abs

/**
 * The time changes are stamped with: the server's, as far as this device has seen it. A TV box
 * with a wrong clock would otherwise lose every edit it makes, or win every later one.
 */
internal object AccountClock {
    private const val TOLERANCE_MS = 60_000L

    @Volatile private var offsetMs = 0L

    fun now(): Long = System.currentTimeMillis() + offsetMs

    /** [serverMs] is the time in a response of the account server. */
    fun observe(serverMs: Long?, localMs: Long = System.currentTimeMillis()) {
        if (serverMs == null || serverMs <= 0L) return
        val offset = serverMs - localMs
        offsetMs = if (abs(offset) > TOLERANCE_MS) offset else 0L
    }
}

/**
 * Per-item merges for the lists in the account document that used to be "last writer wins as a
 * whole": watched marks, music likes, playlists, pins and addons, followed teams and plugins.
 *
 * `itemChangesByProfile: { "<profileId>": { "<item key>": <epoch ms> } }` holds one stamp per item
 * that was added, edited or removed; a negative stamp is a removal. Plugins belong to the account,
 * so theirs are under [ACCOUNT]. The newest stamp per item wins, so a device that is behind cannot
 * erase what another one added, and removing the last item of a list reaches the other devices.
 *
 * Same rules on the server (_item-changes.js) and on the web (lib/itemChanges.ts).
 */
internal object ItemChangeMerge {
    const val FIELD = "itemChangesByProfile"
    const val ACCOUNT = "*"
    private const val DAY_MS = 24L * 60 * 60 * 1000
    private const val KEEP_ADDED_MS = 180 * DAY_MS
    private const val KEEP_REMOVED_MS = 365 * DAY_MS
    private const val MAX_STAMPS = 3_000

    /** More additions at once are a tracker or file import, not something the user just did. */
    private const val MAX_STAMPED_ADDITIONS = 300

    private const val MUSIC = "musicCollectionsJson"

    /** One list in the document. [field] is the map, setting or root array; [inner] the list within a music setting. */
    private enum class Section(val prefix: String, val field: String, val inner: String? = null, val newestFirst: Boolean = false) {
        WATCHED_MOVIES("wm", "localWatchedMoviesByProfile"),
        WATCHED_EPISODES("we", "localWatchedEpisodesByProfile"),
        LIKED_TRACKS("mt", MUSIC, "favoriteTracks", newestFirst = true),
        LIKED_ALBUMS("ma", MUSIC, "favoriteAlbums", newestFirst = true),
        PLAYLISTS("mp", MUSIC, "playlists"),
        PINS("mn", MUSIC, "pins", newestFirst = true),
        MUSIC_ADDONS("md", "musicAddonsJson"),
        SPORTS_FOLLOWS("sf", "sportsFollowsJson"),
        PLUGIN_REPOSITORIES("pr", "pluginRepositories"),
        PLUGIN_SCRAPERS("ps", "pluginScrapers");

        val isWatched get() = this == WATCHED_MOVIES || this == WATCHED_EPISODES
        val isPlugin get() = this == PLUGIN_REPOSITORIES || this == PLUGIN_SCRAPERS

        fun keyOf(item: Any?): String? = when (this) {
            WATCHED_MOVIES -> (item as? Number)?.toLong()?.takeIf { it > 0 }?.let { "wm:$it" }
                ?: (item as? String)?.toLongOrNull()?.takeIf { it > 0 }?.let { "wm:$it" }
            WATCHED_EPISODES -> (item as? String)?.takeIf { it.isNotEmpty() }?.let { "we:$it" }
            PINS -> (item as? JSONObject)?.let { pin ->
                val type = pin.text("type")
                val id = pin.text("id")
                if (type != null && id != null) "mn:$type:$id" else null
            }
            MUSIC_ADDONS -> (item as? JSONObject)?.text("baseUrl")?.let { "md:$it" }
            SPORTS_FOLLOWS -> (item as? JSONObject)?.let { follow ->
                val kind = follow.text("kind")
                val name = follow.text("name")?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
                if (kind != null && name != null) "sf:$kind:$name" else null
            }
            else -> (item as? JSONObject)?.text("id")?.let { "$prefix:$it" }
        }

        /** What counts as an edit of an item that stays in the list. */
        fun signatureOf(item: Any): String = when (this) {
            PLAYLISTS -> canonical(item).hashCode().toString()
            PLUGIN_REPOSITORIES -> fields(item, "id", "url", "name", "enabled")
            PLUGIN_SCRAPERS -> fields(item, "id", "version", "enabled", "filename")
            else -> "1"
        }

        private fun fields(item: Any, vararg names: String): String =
            names.joinToString("|") { (item as? JSONObject)?.opt(it)?.toString().orEmpty() }.hashCode().toString()
    }

    private val profileSections = Section.entries.filterNot { it.isPlugin }
    private val pluginSections = Section.entries.filter { it.isPlugin }

    private fun JSONObject.text(name: String): String? = (opt(name) as? String)?.takeIf { it.isNotEmpty() }

    /** The lists of one document by profile and section. A section the document does not hold is absent. */
    class Lists internal constructor(
        internal val byProfile: Map<String, Map<String, LinkedHashMap<String, Any>>>,
        internal val stamps: Map<String, Map<String, Long>>,
        /** The writer knew about stamps; without them an empty plugin list says nothing. */
        internal val knowsStamps: Boolean,
    )

    fun read(root: JSONObject): Lists {
        val changes = root.optJSONObject(FIELD)
        val ids = profileIds(root)
        val lists = LinkedHashMap<String, Map<String, LinkedHashMap<String, Any>>>()
        for (id in ids) {
            val settings = root.optJSONObject("profileSettingsById")?.optJSONObject(id)
            val music = settings?.let { parseObject(it.opt(MUSIC)) }
            lists[id] = buildMap {
                for (section in profileSections) {
                    val array = when {
                        section.isWatched -> root.optJSONObject(section.field)?.optJSONArray(id)
                        section.inner != null -> music?.optJSONArray(section.inner)
                        else -> parseArray(settings?.opt(section.field))
                    } ?: continue
                    put(section.prefix, keyed(section, array))
                }
            }
        }
        lists[ACCOUNT] = buildMap {
            for (section in pluginSections) root.optJSONArray(section.field)?.let { put(section.prefix, keyed(section, it)) }
        }
        return Lists(lists, (ids + ACCOUNT).associateWith { stampMap(changes?.optJSONObject(it)) }, changes != null)
    }

    private fun profileIds(root: JSONObject): Set<String> = buildSet {
        val profiles = root.optJSONArray("profiles")
        if (profiles != null && profiles.length() > 0) {
            for (i in 0 until profiles.length()) profiles.optJSONObject(i)?.text("id")?.let(::add)
        } else {
            root.optJSONObject("profileSettingsById")?.keys()?.forEach(::add)
            profileSections.filter { it.isWatched }.forEach { root.optJSONObject(it.field)?.keys()?.forEach(::add) }
        }
        remove(ACCOUNT)
    }

    private fun keyed(section: Section, array: JSONArray): LinkedHashMap<String, Any> {
        val out = LinkedHashMap<String, Any>()
        for (i in 0 until array.length()) {
            val item = array.opt(i) ?: continue
            section.keyOf(item)?.let { out.putIfAbsent(it, item) }
        }
        return out
    }

    private fun parseObject(value: Any?): JSONObject? = when (value) {
        is JSONObject -> value
        is String -> try { JSONObject(value) } catch (_: JSONException) { null }
        else -> null
    }

    private fun parseArray(value: Any?): JSONArray? = when (value) {
        is JSONArray -> value
        is String -> try { JSONArray(value) } catch (_: JSONException) { null }
        else -> null
    }

    private fun stampMap(value: JSONObject?): Map<String, Long> {
        if (value == null) return emptyMap()
        val out = LinkedHashMap<String, Long>()
        for (key in value.keys()) value.optLong(key, 0L).takeIf { it != 0L }?.let { out[key] = it }
        return out
    }

    /** The newest stamp per item; on a tie the removal wins. Old and surplus stamps are dropped. */
    fun mergeStamps(a: Map<String, Long>, b: Map<String, Long>, now: Long): Map<String, Long> {
        val merged = HashMap<String, Long>(a)
        for ((key, stamp) in b) {
            val current = merged[key]
            if (current == null || abs(stamp) > abs(current) || (abs(stamp) == abs(current) && stamp < current)) merged[key] = stamp
        }
        val kept = merged.entries.filter { (_, stamp) -> now - abs(stamp) <= if (stamp > 0) KEEP_ADDED_MS else KEEP_REMOVED_MS }
        val limited = if (kept.size > MAX_STAMPS) kept.sortedByDescending { abs(it.value) }.take(MAX_STAMPS) else kept
        return limited.sortedBy { it.key }.associate { it.key to it.value }
    }

    /** What this device last knew of each list, to recognise its own additions, edits and removals. */
    class LocalState(val stamps: JSONObject = JSONObject(), val base: JSONObject = JSONObject()) {
        companion object {
            fun parse(stamps: String?, base: String?) = LocalState(parseOrEmpty(stamps), parseOrEmpty(base))
            private fun parseOrEmpty(raw: String?) = parseObject(raw) ?: JSONObject()
        }
    }

    /**
     * Stamps what changed in [root] since [state] and puts the stamps in [root]. Returns true when
     * [state] changed and has to be stored. A list seen for the first time is only remembered: that
     * is what the device already had, not something the user did now.
     */
    fun stampLocalChanges(root: JSONObject, state: LocalState, now: Long): Boolean {
        val lists = read(root)
        var changed = false
        for ((profileId, sections) in lists.byProfile) {
            val stamps = state.stamps.optJSONObject(profileId) ?: JSONObject()
            val base = state.base.optJSONObject(profileId) ?: JSONObject()
            for (section in if (profileId == ACCOUNT) pluginSections else profileSections) {
                val items = sections[section.prefix]
                val known = base.optJSONObject(section.prefix)
                if (items == null) {
                    // Nothing stored here yet. A list that was here and is gone is lost data, not a removal.
                    if (known == null) { base.put(section.prefix, JSONObject()); changed = true }
                    continue
                }
                val current = items.mapValues { (_, item) -> section.signatureOf(item) }
                if (known != null) {
                    fun stamp(key: String, removed: Boolean) {
                        val time = maxOf(now, abs(stamps.optLong(key, 0L)) + 1)
                        stamps.put(key, if (removed) -time else time)
                    }
                    val added = current.filter { (key, signature) -> known.opt(key)?.toString() != signature }
                    val removed = known.keys().asSequence().filter { it !in current }.toList()
                    if (added.isEmpty() && removed.isEmpty()) continue
                    if (added.size <= MAX_STAMPED_ADDITIONS) added.keys.forEach { stamp(it, removed = false) }
                    removed.forEach { stamp(it, removed = true) }
                }
                base.put(section.prefix, JSONObject(current as Map<*, *>))
                changed = true
            }
            state.stamps.put(profileId, stamps)
            state.base.put(profileId, base)
        }
        // A deleted profile takes its history with it.
        for (side in listOf(state.stamps, state.base)) {
            side.keys().asSequence().toList().filter { it !in lists.byProfile }.forEach { side.remove(it); changed = true }
        }
        root.put(FIELD, JSONObject(state.stamps.toString()))
        return changed
    }

    /** After a document was applied: its lists are what this device now knows. */
    fun stateFromApplied(root: JSONObject): LocalState {
        val lists = read(root)
        val state = LocalState()
        for ((profileId, sections) in lists.byProfile) {
            val base = JSONObject()
            for (section in if (profileId == ACCOUNT) pluginSections else profileSections) {
                base.put(section.prefix, JSONObject(sections[section.prefix].orEmpty().mapValues { (_, item) -> section.signatureOf(item) }))
            }
            state.base.put(profileId, base)
            state.stamps.put(profileId, JSONObject(lists.stamps[profileId].orEmpty()))
        }
        return state
    }

    enum class Unstamped {
        /** Before an upload: an item without a stamp that only one side has is kept. */
        KEEP_BOTH,

        /** When applying a download: the account decides over items nobody stamped. */
        ACCOUNT_DECIDES,
    }

    /**
     * Writes the merged lists of [own] and [other] into [output], which already went through the
     * other merges. With [Unstamped.ACCOUNT_DECIDES], [own] is the account's document.
     * Returns true when [other] had a newer change that [own] lacks.
     */
    fun mergeInto(output: JSONObject, own: Lists, other: Lists, unstamped: Unstamped, now: Long): Boolean {
        var otherAhead = false
        val changes = JSONObject()
        val current = read(output)
        for (profileId in profileIds(output) + ACCOUNT) {
            val ownStamps = own.stamps[profileId].orEmpty()
            val otherStamps = other.stamps[profileId].orEmpty()
            val stamps = mergeStamps(ownStamps, otherStamps, now)
            if (stamps.isNotEmpty() || profileId != ACCOUNT) changes.put(profileId, JSONObject(stamps))
            val merged = LinkedHashMap<Section, List<Any>>()
            for (section in if (profileId == ACCOUNT) pluginSections else profileSections) {
                val ownItems = own.byProfile[profileId]?.get(section.prefix)
                val otherItems = other.byProfile[profileId]?.get(section.prefix)
                if (ownItems == null && otherItems == null) continue
                // A document without this list, or an older app's empty plugin list, says nothing about it.
                val ownSilent = ownItems == null || (section.isPlugin && ownItems.isEmpty() && !own.knowsStamps)
                val keepOther = unstamped == Unstamped.KEEP_BOTH || ownSilent
                val result = ArrayList<Pair<String, Any>>()
                for (key in LinkedHashSet<String>().apply { addAll(ownItems.orEmpty().keys); addAll(otherItems.orEmpty().keys) }) {
                    val mine = ownStamps[key] ?: 0L
                    val theirs = otherStamps[key] ?: 0L
                    val ownItem = ownItems?.get(key)
                    val otherItem = otherItems?.get(key)
                    val newest = if (abs(theirs) > abs(mine)) theirs else mine
                    val removed = newest < 0 || (abs(mine) == abs(theirs) && theirs < 0)
                    val item = when {
                        removed -> null
                        abs(theirs) > abs(mine) -> otherItem ?: ownItem
                        mine != 0L -> ownItem ?: otherItem
                        else -> ownItem ?: otherItem?.takeIf { keepOther }
                    }
                    if (abs(theirs) > abs(mine) &&
                        (if (removed) ownItem != null else ownItem == null || section.signatureOf(ownItem) != otherItem?.let(section::signatureOf))
                    ) otherAhead = true
                    if (item != null) result += key to item
                }
                // Stable: items without a stamp keep their order behind the stamped ones.
                if (section.newestFirst) result.sortByDescending { (key, _) -> maxOf(ownStamps[key] ?: 0L, otherStamps[key] ?: 0L, 0L) }
                merged[section] = result.map { it.second }
            }
            // A scraper goes with its repository.
            merged[Section.PLUGIN_SCRAPERS]?.let { scrapers ->
                merged[Section.PLUGIN_SCRAPERS] = scrapers.filter { scraper ->
                    (stamps["pr:${(scraper as? JSONObject)?.opt("repositoryId")}"] ?: 0L) >= 0L
                }
            }
            write(output, profileId, merged, current.byProfile[profileId].orEmpty())
        }
        output.put(FIELD, changes)
        return otherAhead
    }

    /** Replaces only the lists that differ, so an unchanged setting keeps its exact text. */
    private fun write(
        output: JSONObject,
        profileId: String,
        lists: Map<Section, List<Any>>,
        current: Map<String, LinkedHashMap<String, Any>>,
    ) {
        var music: JSONObject? = null
        for ((section, items) in lists) {
            val existing = current[section.prefix]
            if (existing != null && existing.size == items.size &&
                existing.values.zip(items).all { (a, b) -> a === b || canonical(a) == canonical(b) }
            ) continue
            val array = JSONArray(items)
            when {
                section.isPlugin -> output.put(section.field, array)
                section.isWatched -> output.child(section.field).put(profileId, array)
                section.inner != null -> {
                    val target = music ?: (parseObject(output.child("profileSettingsById").child(profileId).opt(section.field)) ?: JSONObject())
                    music = target.put(section.inner, array)
                }
                else -> output.child("profileSettingsById").child(profileId).put(section.field, array.toString())
            }
        }
        music?.let { output.child("profileSettingsById").child(profileId).put(MUSIC, it.toString()) }
    }

    private fun JSONObject.child(name: String): JSONObject = optJSONObject(name) ?: JSONObject().also { put(name, it) }

    /**
     * [merged] with what the user changed on this device between [before] (when the merge started)
     * and [current] (now) done again on top. All three are stored lists.
     */
    fun <T> withLocalEdits(before: Collection<T>, current: Collection<T>, merged: Collection<T>): List<T> {
        if (before.size == current.size && before.toSet() == current.toSet()) return merged.toList()
        val removed = before.toSet() - current.toSet()
        val result = LinkedHashSet(merged)
        result.removeAll(removed)
        result.addAll(current.toSet() - before.toSet())
        return result.toList()
    }

    /** [withLocalEdits] for a setting holding music collections, music addons or followed teams. Null when it is another setting. */
    fun settingWithLocalEdits(field: String, before: String?, current: String?, merged: String): String? {
        val sections = profileSections.filter { it.field == field && !it.isWatched }
        if (sections.isEmpty()) return null
        val result = if (sections.first().inner != null) parseObject(merged) ?: return null else null
        var plain: JSONArray? = null
        for (section in sections) {
            fun items(json: String?): LinkedHashMap<String, Any> = keyed(
                section,
                (if (section.inner != null) parseObject(json)?.optJSONArray(section.inner) else parseArray(json)) ?: JSONArray()
            )
            val old = items(before)
            val now = items(current)
            val target = items(merged)
            val edited = now.filter { (key, item) -> old[key]?.let(section::signatureOf) != section.signatureOf(item) }
            old.keys.filter { it !in now }.forEach(target::remove)
            val values = if (section.newestFirst) edited.values + (target - edited.keys).values
            else (target + edited).values
            val array = JSONArray(values.toList())
            if (section.inner != null) result?.put(section.inner, array) else plain = array
        }
        return (result ?: plain)?.toString()
    }

    /** A text that is the same for the same content, whatever the order of its fields. */
    fun canonical(value: Any?): String = when (value) {
        null, JSONObject.NULL -> "null"
        is JSONObject -> value.keys().asSequence().toList().sorted()
            .filter { !value.isNull(it) }
            .joinToString(",", "{", "}") { "${JSONObject.quote(it)}:${canonical(value.opt(it))}" }
        is JSONArray -> (0 until value.length()).joinToString(",", "[", "]") { canonical(value.opt(it)) }
        is Number -> value.toDouble().let { if (it == Math.rint(it) && abs(it) < 1e15) it.toLong().toString() else it.toString() }
        is String -> JSONObject.quote(value)
        else -> value.toString()
    }
}

/**
 * Whether two values of a document mean the same: the order of fields does not count, a missing
 * field equals null, and a setting that is itself JSON text is compared by what it says.
 */
internal fun sameJson(a: Any?, b: Any?): Boolean {
    val left = a.takeUnless { it == JSONObject.NULL }
    val right = b.takeUnless { it == JSONObject.NULL }
    return when {
        left === right -> true
        left == null || right == null -> false
        left is JSONObject && right is JSONObject ->
            left.keys().asSequence().all { sameJson(left.opt(it), right.opt(it)) } &&
                right.keys().asSequence().all { left.has(it) || right.isNull(it) }
        left is JSONArray && right is JSONArray ->
            left.length() == right.length() && (0 until left.length()).all { sameJson(left.opt(it), right.opt(it)) }
        left is Number && right is Number -> left == right || left.toDouble() == right.toDouble()
        left is String && right is String -> left == right || sameJsonText(left, right)
        else -> left == right
    }
}

/** [sameJson] for two texts; false when either is not JSON. */
internal fun sameJsonText(a: String, b: String): Boolean {
    fun parse(text: String): Any? = try {
        when (text.firstOrNull()) {
            '{' -> JSONObject(text)
            '[' -> JSONArray(text)
            else -> null
        }
    } catch (_: JSONException) {
        null
    }
    val left = parse(a) ?: return false
    return sameJson(left, parse(b) ?: return false)
}
