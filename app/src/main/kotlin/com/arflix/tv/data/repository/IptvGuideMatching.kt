package com.arflix.tv.data.repository

import com.arflix.tv.data.model.IptvChannel
import com.arflix.tv.util.replaceLiteral
import java.util.Locale

private val PAREN_CONTENT_REGEX = IptvTitleNormalizer.PAREN_CONTENT_REGEX
private val QUALITY_SUFFIX_REGEX = Regex("\\b(hd|fhd|uhd|sd|lq|hq|4k|8k|2160p|1080p|720p|hevc|x265|x264|h264|h265)\\b")
private val GUIDE_PREFIX_REGEX = Regex("""^\s*[a-z]{2,4}\s*[\|:：/\-]+\s*""", RegexOption.IGNORE_CASE)

internal fun normalizeChannelKey(value: String): String = value.trim().lowercase(Locale.US)

/**
 * Lowercase letters and digits only. Accents are dropped from the letter they stand on ("Télé" and
 * "Tele" are the same name), and letters of other scripts stay: without them every Arabic or
 * Russian name would come down to the same empty key.
 */
internal fun normalizeLooseKey(value: String): String {
    val lower = normalizeChannelKey(value)
    val plain = if (lower.all { it.code < 128 }) lower else {
        java.text.Normalizer.normalize(lower, java.text.Normalizer.Form.NFD)
    }
    val out = StringBuilder(plain.length)
    for (c in plain) if (c in 'a'..'z' || c in '0'..'9' || (c.code >= 128 && isOtherScriptLetter(c))) out.append(c)
    return out.toString()
}

/** Decorative Latin such as the raised "HD" some providers add stays out, as it always did. */
private fun isOtherScriptLetter(c: Char): Boolean {
    if (!c.isLetter()) return false
    return when (Character.UnicodeBlock.of(c)) {
        Character.UnicodeBlock.LATIN_1_SUPPLEMENT,
        Character.UnicodeBlock.LATIN_EXTENDED_A,
        Character.UnicodeBlock.LATIN_EXTENDED_B,
        Character.UnicodeBlock.LATIN_EXTENDED_ADDITIONAL,
        Character.UnicodeBlock.IPA_EXTENSIONS,
        Character.UnicodeBlock.PHONETIC_EXTENSIONS,
        Character.UnicodeBlock.PHONETIC_EXTENSIONS_SUPPLEMENT,
        Character.UnicodeBlock.SPACING_MODIFIER_LETTERS,
        Character.UnicodeBlock.SUPERSCRIPTS_AND_SUBSCRIPTS,
        Character.UnicodeBlock.LETTERLIKE_SYMBOLS,
        Character.UnicodeBlock.HALFWIDTH_AND_FULLWIDTH_FORMS -> false
        else -> true
    }
}

internal fun IptvRepository.buildChannelKeyLookup(channels: List<IptvChannel>): Map<String, List<IptvChannel>> {
    if (channels.size > LargeIptvListChannelCount) {
        largeChannelKeyLookupCache?.let { (listRef, mapRef) ->
            if (listRef.get() === channels) mapRef.get()?.let { return it }
        }
        return buildLargeChannelKeyLookup(channels).also {
            largeChannelKeyLookupCache = java.lang.ref.WeakReference(channels) to java.lang.ref.SoftReference(it)
        }
    }
    val map = LinkedHashMap<String, MutableList<IptvChannel>>(channels.size * 8)
    channels.forEach { channel ->
        val candidates = mutableSetOf<String>()
        candidates += guideKeyCandidates(channel.name)

        channel.epgId?.takeIf { it.isNotBlank() }?.let { epgId ->
            candidates += guideKeyCandidates(epgId)
        }

        channel.tvgName?.takeIf { it.isNotBlank() }?.let { tvgName ->
            candidates += guideKeyCandidates(tvgName)
        }
        listOf(channel.epgId, channel.name, channel.tvgName).forEach { raw ->
            GuideChannelIdentity.key(raw)?.let(candidates::add)
        }
        extractAttr(channel.rawTitle, "tvg-name")?.takeIf { it.isNotBlank() }?.let { tvgName ->
            candidates += guideKeyCandidates(tvgName)
        }

        candidates.filter { it.isNotBlank() }.forEach { key ->
            val bucket = map.getOrPut(key) { mutableListOf() }
            if (bucket.none { it.id == channel.id }) {
                bucket += channel
            }
        }
    }
    return map
}

/**
 * Large provider lists almost always expose stable tvg-id values. Building
 * every fuzzy alias for 50k+ rows creates millions of temporary strings and
 * continuously churns the bounded alias cache. Keep exact provider keys and
 * a compact loose fallback; fuzzy matching remains available for smaller or
 * poorly identified playlists.
 */
internal fun buildLargeChannelKeyLookup(channels: List<IptvChannel>): Map<String, List<IptvChannel>> {
    val map = LinkedHashMap<String, MutableList<IptvChannel>>(channels.size * 3)
    val aliases = LinkedHashMap<String, MutableList<IptvChannel>>()
    val aliasOwners = HashMap<String, String>()
    val ambiguousAliases = HashSet<String>()

    channels.forEach { channel ->
        fun addNormalized(key: String) {
            if (key.isBlank()) return
            val bucket = map.getOrPut(key) { mutableListOf() }
            if (bucket.lastOrNull()?.id != channel.id) {
                bucket += channel
            }
        }

        val epgId = channel.epgId?.trim().orEmpty()
        val tvgName = channel.tvgName?.trim().orEmpty()
        val name = channel.name.trim()

        listOf(epgId, tvgName, name)
            .asSequence()
            .filter { it.isNotBlank() }
            .forEach { raw ->
                addNormalized(normalizeChannelKey(raw))
                addNormalized(normalizeLooseKey(raw))
                GuideChannelIdentity.key(raw)?.let(::addNormalized)
            }

        // Numeric API EPG IDs often differ from the XMLTV IDs. Keep the
        // country prefix, but let HD/FHD/SD/LQ variants share its schedule.
        val nameOwner = normalizeLooseKey(stripQualitySuffixes(name))
        val tvgOwner = if (tvgName.isNotBlank()) normalizeLooseKey(stripQualitySuffixes(tvgName)) else ""
        addNormalized(nameOwner)
        if (tvgName.isNotBlank()) addNormalized(tvgOwner)
        listOf(name, tvgName).filter { it.isNotBlank() }.forEach { raw ->
            val owner = if (raw === name) nameOwner else tvgOwner
            val alias = normalizeLooseKey(stripQualitySuffixes(stripGuidePrefix(raw)))
            if (alias.isNotBlank() && alias != owner) {
                val previous = aliasOwners.putIfAbsent(alias, owner)
                if (previous != null && previous != owner) ambiguousAliases += alias
                aliases.getOrPut(alias) { mutableListOf() }.add(channel)
            }
        }
    }
    // Separate fallback namespace: never overwrite exact IDs or merge regional feeds.
    aliases.forEach { (alias, matches) ->
        if (alias !in ambiguousAliases && alias !in map) {
            map["guide-fallback:$alias"] = matches.distinctBy { it.id }.toMutableList()
        }
    }
    return map
}

internal fun IptvRepository.resolveXmlTvChannels(
    xmlChannelKey: String,
    xmlChannelNameMap: Map<String, Set<String>>,
    keyLookup: Map<String, List<IptvChannel>>
): List<IptvChannel> {
    val normalized = normalizeChannelKey(xmlChannelKey)

    // Match the country-qualified identity before lossy prefix/domain aliases.
    // Include quality variants even when only one variant has the provider's XMLTV ID.
    val regionalKeys = GuideChannelIdentity.key(xmlChannelKey)?.let(::listOf)
        ?: xmlChannelNameMap[normalized].orEmpty().mapNotNull(GuideChannelIdentity::key)
    val regional = regionalKeys.flatMap { keyLookup[it].orEmpty() }
    if (regional.isNotEmpty()) {
        return (keyLookup[normalized].orEmpty() + regional).distinctBy { it.id }
    }
    val regions = regionalKeys.map { it.substringBeforeLast(':') }.toSet()
    fun compatible(matches: List<IptvChannel>): List<IptvChannel> {
        if (regions.isEmpty()) return matches
        return matches.filter { channel ->
            val identities = listOf(channel.epgId, channel.name, channel.tvgName)
                .mapNotNull(GuideChannelIdentity::key)
            identities.isEmpty() || identities.any { it.substringBeforeLast(':') in regions }
        }
    }

    val exact = keyLookup[normalized].orEmpty()
    val names = xmlChannelNameMap[normalized].orEmpty()
    val named = compatible(names.flatMap { display ->
        keyLookup[normalizeLooseKey(stripQualitySuffixes(display))].orEmpty()
    })
    if (exact.isNotEmpty() || named.isNotEmpty()) return (exact + named).distinctBy { it.id }

    guideKeyCandidates(xmlChannelKey).forEach { key ->
        keyLookup[key]?.let(::compatible)?.takeIf { it.isNotEmpty() }?.let { return it }
    }

    names.forEach { display ->
        guideKeyCandidates(display).forEach { key ->
            keyLookup[key]?.let(::compatible)?.takeIf { it.isNotEmpty() }?.let { return it }
        }
    }
    names.forEach { display ->
        // Only unprefixed XMLTV names may use an unambiguous region-stripped alias.
        if (stripGuidePrefix(display) == display.trim()) {
            val alias = normalizeLooseKey(stripQualitySuffixes(display))
            keyLookup["guide-fallback:$alias"]?.let(::compatible)?.takeIf { it.isNotEmpty() }?.let { return it }
        }
    }
    return emptyList()
}

internal fun IptvRepository.scopedProviderGuideLookupChannels(
    requestedChannels: List<IptvChannel>,
    allProviderChannels: List<IptvChannel>
): List<IptvChannel> {
    if (requestedChannels.isEmpty()) return emptyList()
    if (requestedChannels.size > 256 || allProviderChannels.size <= requestedChannels.size) {
        return allProviderChannels
    }

    val requestedGuideKeys = requestedChannels
        .asSequence()
        .flatMap { channel -> channel.guideLookupKeys().asSequence() }
        .toSet()
    if (requestedGuideKeys.isEmpty()) return requestedChannels

    val scoped = LinkedHashMap<String, IptvChannel>(requestedChannels.size * 4)
    requestedChannels.forEach { channel -> scoped[channel.id] = channel }

    allProviderChannels.forEach { channel ->
        if (channel.id in scoped) return@forEach
        val matchesRequestedGuide = channel.guideLookupKeys().any { it in requestedGuideKeys }
        if (matchesRequestedGuide) {
            scoped[channel.id] = channel
        }
    }

    return scoped.values.toList()
}

internal fun IptvRepository.guideKeyCandidates(value: String?): Set<String> {
    val raw = value?.trim().orEmpty()
    if (raw.isBlank()) return emptySet()
    val cached = guideKeyCandidatesCache[raw]
    if (cached != null) return cached

    val withoutBrackets = raw
        .replaceLiteral(BRACKET_CONTENT_REGEX, " ")
        .replaceLiteral(PAREN_CONTENT_REGEX, " ")
        .replaceLiteral(MULTI_SPACE_REGEX, " ")
        .trim()
    val withoutPrefix = stripGuidePrefix(withoutBrackets)
    val afterPipe = withoutBrackets.substringAfterLast('|').trim()
    val beforeDomain = withoutBrackets
        .takeIf { '.' in it && !it.any(Char::isWhitespace) }
        ?.substringBefore('.')
        ?.trim()

    val rawAliases = buildList {
        add(raw)
        add(withoutBrackets)
        add(stripQualitySuffixes(withoutBrackets))
        add(withoutPrefix)
        add(stripQualitySuffixes(withoutPrefix))
        add(afterPipe)
        add(stripQualitySuffixes(afterPipe))
        beforeDomain?.let {
            add(it)
            add(stripQualitySuffixes(it))
        }
    }

    val result = rawAliases
        .asSequence()
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .flatMap { alias ->
            sequenceOf(
                normalizeChannelKey(alias),
                normalizeLooseKey(alias),
                normalizeLooseKey(stripQualitySuffixes(alias))
            )
        }
        .filter { it.isNotBlank() }
        .toSet()
        .let { keys -> GuideChannelIdentity.key(raw)?.let { keys + it } ?: keys }

    guideKeyCandidatesCache[raw] = result
    return result
}

private fun stripGuidePrefix(value: String): String {
    return value.replaceLiteral(GUIDE_PREFIX_REGEX, "").trim()
}

internal fun stripQualitySuffixes(value: String): String {
    return value
        .lowercase(Locale.US)
        .replaceLiteral(QUALITY_SUFFIX_REGEX, "")
        .replaceLiteral(MULTI_SPACE_REGEX, " ")
        .trim()
}

// Title-cleanup regexes live in IptvTitleNormalizer so the whole
// normalization stays testable without an Android Context.
private val BRACKET_CONTENT_REGEX = IptvTitleNormalizer.BRACKET_CONTENT_REGEX
