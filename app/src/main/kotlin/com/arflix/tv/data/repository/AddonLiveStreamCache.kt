package com.arflix.tv.data.repository

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.net.URI
import java.net.URLDecoder
import java.util.Base64

/**
 * Stream answers of add-on live channels, kept per channel so tuning a channel that was
 * tuned (or prefetched) before starts at once instead of waiting seconds on the add-on.
 *
 * An answer is used until its signed address expires (read from the URL when it says so),
 * else for [DEFAULT_VALID_MS]. A failed stream moves on to the next one of the same answer
 * only while that answer is recent; an older answer is asked again, because its other
 * addresses have likely gone stale too. Not thread safe: callers synchronise.
 */
internal class AddonLiveStreamCache(
    private val maxEntries: Int = 150,
) {
    internal companion object {
        /** Used when the address carries no expiry. */
        const val DEFAULT_VALID_MS = 60 * 60_000L
        /** Upper bound even when the address claims to live longer. */
        const val MAX_VALID_MS = 6 * 60 * 60_000L
        /** Kept clear of the expiry, so a stream does not die right after it starts. */
        const val EXPIRY_MARGIN_MS = 10 * 60_000L
        /** A failed stream rotates within an answer only while the answer is this young. */
        const val ROTATE_WITHIN_MS = 10 * 60_000L

        private val expiryParams = listOf("exp", "expires", "expiry", "expire", "e", "validto", "valid_to", "deadline", "until")

        /** When the address stops working, if its query says so; null if unknown. */
        fun expiryOf(url: String): Long? {
            val query = runCatching { URI(url.trim()).rawQuery }.getOrNull() ?: return null
            val params = query.split('&').mapNotNull { part ->
                val name = part.substringBefore('=').lowercase()
                val value = part.substringAfter('=', "")
                if (name.isBlank() || value.isBlank()) null
                else name to runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)
            }
            params.firstOrNull { it.first in expiryParams }?.second?.let(::epochMs)?.let { return it }
            // Signed proxies ("psig=1.<payload>:<sig>") may carry the expiry in the payload.
            params.firstOrNull { it.first == "psig" || it.first == "sig" || it.first == "token" }?.second?.let { sig ->
                payloadExpiry(sig)?.let { return it }
            }
            return null
        }

        private fun epochMs(raw: String): Long? {
            val number = raw.trim().toLongOrNull() ?: return null
            return when (raw.trim().length) {
                10 -> number * 1000L
                13 -> number
                else -> null
            }
        }

        private val jsonExp = Regex("\"exp(?:ires|iry)?\"\\s*:\\s*(\\d{10,13})")

        private fun payloadExpiry(sig: String): Long? {
            val parts = sig.substringBefore(':').split('.')
            for (part in parts) {
                epochMs(part)?.let { return it }
                val decoded = runCatching {
                    String(Base64.getUrlDecoder().decode(part.trimEnd('=')), Charsets.UTF_8)
                }.getOrNull() ?: continue
                jsonExp.find(decoded)?.groupValues?.get(1)?.let(::epochMs)?.let { return it }
            }
            return null
        }

        fun validUntil(streams: List<AddonLiveStream>, at: Long): Long {
            val expiry = streams.firstOrNull()?.url?.let(::expiryOf)
            val limit = at + MAX_VALID_MS
            return if (expiry == null) at + DEFAULT_VALID_MS
            else (expiry - EXPIRY_MARGIN_MS).coerceAtMost(limit)
        }
    }

    internal data class Entry(
        val at: Long,
        val validUntil: Long,
        val streams: List<AddonLiveStream>,
        var index: Int = 0,
    )

    private val entries = LinkedHashMap<String, Entry>(16, 0.75f, true)

    fun current(channelId: String, now: Long): AddonLiveStream? {
        val entry = entries[channelId] ?: return null
        if (now < entry.at || now >= entry.validUntil || entry.streams.isEmpty()) {
            entries.remove(channelId)
            return null
        }
        return entry.streams[entry.index.coerceIn(0, entry.streams.lastIndex)]
    }

    fun isFresh(channelId: String, now: Long): Boolean = current(channelId, now) != null

    /** The next stream after the current one failed, or null when the add-on must be asked again. */
    fun next(channelId: String, now: Long): AddonLiveStream? {
        val entry = entries[channelId] ?: return null
        if (current(channelId, now) == null) return null
        if (now - entry.at > ROTATE_WITHIN_MS || entry.index + 1 >= entry.streams.size) return null
        entry.index += 1
        return entry.streams[entry.index]
    }

    /** The address that is playing now, so a new answer can move it to the back. */
    fun currentUrl(channelId: String): String? =
        entries[channelId]?.let { it.streams.getOrNull(it.index)?.url }

    fun put(channelId: String, streams: List<AddonLiveStream>, now: Long, avoidUrl: String? = null) {
        if (streams.isEmpty()) {
            entries.remove(channelId)
            return
        }
        val ordered = if (avoidUrl != null && streams.size > 1 && streams.first().url == avoidUrl) {
            streams.drop(1) + streams.first()
        } else streams
        entries[channelId] = Entry(now, validUntil(ordered, now), ordered)
        while (entries.size > maxEntries) entries.remove(entries.keys.first())
    }

    fun remove(channelId: String) {
        entries.remove(channelId)
    }

    // ---- persistence (survives app restarts; signed answers stay good for hours) ----

    private data class Stored(val id: String, val at: Long, val until: Long, val index: Int, val streams: List<AddonLiveStream>)

    fun toJson(now: Long, gson: Gson = Gson()): String =
        gson.toJson(entries.entries.filter { now < it.value.validUntil }.map { (id, e) ->
            Stored(id, e.at, e.validUntil, e.index, e.streams)
        })

    fun restore(json: String?, now: Long, gson: Gson = Gson()) {
        if (json.isNullOrBlank()) return
        val stored: List<Stored> = runCatching {
            gson.fromJson<List<Stored>>(json, object : TypeToken<List<Stored>>() {}.type)
        }.getOrNull().orEmpty()
        stored.forEach { s ->
            // Gson leaves non-null Kotlin fields null when the JSON lacks them.
            @Suppress("SENSELESS_COMPARISON")
            val streams = s.streams?.filter { it != null && it.url != null }.orEmpty().map {
                @Suppress("SENSELESS_COMPARISON")
                AddonLiveStream(it.name ?: "", it.url, if (it.headers == null) emptyMap() else it.headers)
            }
            @Suppress("SENSELESS_COMPARISON")
            if (s.id == null || streams.isEmpty() || now >= s.until || now < s.at) return@forEach
            if (entries.containsKey(s.id)) return@forEach
            entries[s.id] = Entry(s.at, s.until, streams, s.index.coerceIn(0, streams.lastIndex))
        }
        while (entries.size > maxEntries) entries.remove(entries.keys.first())
    }
}
