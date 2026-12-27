package com.arflix.tv.data.repository

import com.arflix.tv.R
import com.arflix.tv.data.model.IptvChannel
import com.arflix.tv.data.model.IptvNowNext
import com.arflix.tv.data.model.IptvProgram
import com.arflix.tv.util.appString
import java.io.FilterInputStream
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.util.Locale
import javax.xml.XMLConstants
import javax.xml.parsers.SAXParserFactory
import kotlinx.coroutines.CancellationException
import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler
import org.xmlpull.v1.XmlPullParser

internal const val epgUpcomingProgramLimit = 96
internal const val xmlTvFutureWindowMs = 72L * 60L * 60_000L
private val XMLTV_LOCAL_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMddHHmmss")
private val XMLTV_OFFSET_FORMATTER: DateTimeFormatter = DateTimeFormatterBuilder()
.appendPattern("yyyyMMddHHmmss")
.optionalStart()
.appendLiteral(' ')
.appendPattern("XX")
.optionalEnd()
.toFormatter(Locale.US)

/**
 * Some providers return malformed XML text that includes JSON-style backslash escapes
 * (for example: \" or \n) inside element values. KXmlParser can fail hard on this.
 * This filter normalizes the most common escapes into plain text so XML parsing can continue.
 */
internal class BackslashEscapeSanitizingInputStream(
    input: InputStream
) : FilterInputStream(input) {
    override fun read(): Int {
        val buf = ByteArray(1)
        val read = read(buf, 0, 1)
        return if (read <= 0) -1 else buf[0].toInt() and 0xFF
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0

        // Read from the underlying stream
        val rawRead = super.read(b, off, len)
        if (rawRead == -1) return -1

        var writeIdx = off
        var readIdx = off
        val endIdx = off + rawRead

        while (readIdx < endIdx) {
            val current = b[readIdx++].toInt() and 0xFF
            if (current == '\\'.code) {
                val next = if (readIdx < endIdx) {
                    b[readIdx++].toInt() and 0xFF
                } else {
                    // The backslash is at the very end of the read chunk.
                    // Fetch the next byte from the underlying stream.
                    val n = super.read()
                    if (n == -1) -1 else n
                }

                if (next == -1) {
                    b[writeIdx++] = '\\'.toByte()
                } else {
                    val mapped = when (next.toChar()) {
                        '\\' -> '\\'.code
                        '"' -> '"'.code
                        '\'' -> '\''.code
                        '/' -> '/'.code
                        'n' -> '\n'.code
                        'r' -> '\r'.code
                        't' -> '\t'.code
                        'b' -> '\b'.code
                        'f' -> 0x0C
                        else -> next
                    }

                    val finalChar = if (mapped in 0x00..0x1F && mapped != '\n'.code && mapped != '\r'.code && mapped != '\t'.code) {
                        ' '.code
                    } else {
                        mapped
                    }
                    b[writeIdx++] = finalChar.toByte()
                }
            } else {
                val finalChar = if (current in 0x00..0x1F && current != '\n'.code && current != '\r'.code && current != '\t'.code) {
                    ' '.code
                } else {
                    current
                }
                b[writeIdx++] = finalChar.toByte()
            }
        }

        return writeIdx - off
    }
}

internal fun IptvRepository.parseXmlTvToIndex(
    input: InputStream,
    channels: List<IptvChannel>,
    checkActive: () -> Unit,
    feedUrl: String,
    keepPartial: Boolean = false,
): Map<String, IptvNowNext> {
    if (channels.size <= LargeIptvListChannelCount || currentEpgIndexKey.isBlank()) {
        return parseXmlTvNowNext(input, channels, checkActive, keepPartial = keepPartial)
    }
    val key = currentEpgIndexKey
    val updatedAt = System.currentTimeMillis()
    val startedAt = android.os.SystemClock.elapsedRealtime()
    val pending = LinkedHashMap<String, MutableList<IptvProgram>>()
    val pendingAliases = LinkedHashMap<String, List<String>>()
    val registered = HashSet<String>()
    val feedPrefix = "@xml:" + MessageDigest.getInstance("SHA-256")
        .digest(feedUrl.toByteArray(StandardCharsets.UTF_8)).take(16).joinToString("") { "%02x".format(it) } + ":"
    val sampleIds = LinkedHashSet<String>()
    var pendingCount = 0
    var indexedCount = 0
    fun flush() {
        checkActive()
        if (pendingCount == 0) return
        epgIndex.replaceChannels(key, pending.mapValues { IptvNowNext(upcoming = it.value) }, updatedAt, pendingAliases)
        indexedCount += pendingCount
        pending.clear()
        pendingAliases.clear()
        pendingCount = 0
    }
    val threadId = android.os.Process.myTid()
    val priority = android.os.Process.getThreadPriority(threadId)
    try {
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
        parseXmlTvNowNext(input, channels, checkActive, keepPartial) { xmlId, matches, program ->
            val guideId = feedPrefix + xmlId
            if (registered.add(guideId)) {
                pendingAliases[guideId] = matches.map { it.id }
                matches.forEach { if (sampleIds.size < 16) sampleIds.add(it.id) }
            }
            pending.getOrPut(guideId) { ArrayList() }.add(program)
            if (++pendingCount >= 4_096) flush()
        }
        flush()
        checkActive()
        epgIndex.finishStreamingRefresh(key, updatedAt)
        scheduleStorageMaintenance()
        System.err.println("[EPG-Timing] streamed XMLTV rows=$indexedCount channels=${channels.size} elapsed_ms=${android.os.SystemClock.elapsedRealtime() - startedAt}")
        return epgIndex.loadNowNext(key, sampleIds)
    } finally {
        android.os.Process.setThreadPriority(priority)
    }
}

/**
 * Reads the programmes of [channels] from an XMLTV guide. With [keepPartial], a guide that is
 * damaged or cut off gives the programmes up to that point instead of nothing.
 */
internal fun IptvRepository.parseXmlTvNowNext(
    input: InputStream,
    channels: List<IptvChannel>,
    checkActive: () -> Unit = {},
    keepPartial: Boolean = false,
    onProgram: ((String, List<IptvChannel>, IptvProgram) -> Unit)? = null,
): Map<String, IptvNowNext> {
    if (channels.isEmpty()) return emptyMap()

    val nowUtc = System.currentTimeMillis()
    val recentCutoff = xmlTvRecentCutoff(channels, nowUtc)
    val futureCutoff = nowUtc + xmlTvFutureWindowMs
    val recentCutoffByChannelId = if (onProgram == null) buildRecentCutoffByChannelId(channels, nowUtc) else emptyMap()
    val recentLimitByChannelId = if (onProgram == null) buildRecentLimitByChannelId(channels) else emptyMap()

    val keyLookup = buildChannelKeyLookup(channels)
    val xmlChannelNameMap = mutableMapOf<String, MutableSet<String>>()
    val xmlChannelResolveCache = mutableMapOf<String, List<IptvChannel>>()
    val nowCandidates = mutableMapOf<String, IptvProgram?>()
    val upcomingCandidates = mutableMapOf<String, MutableList<IptvProgram>>()
    val recentCandidates = mutableMapOf<String, MutableList<IptvProgram>>()

    var currentXmlChannelId: String? = null
    var currentChannelKey: String? = null
    var currentStart = 0L
    var currentStop = 0L
    val currentTitle = GuideLanguageText()
    val currentDesc = GuideLanguageText()
    val currentEpisode = GuideEpisode()

    fun emit(key: String, resolvedChannels: List<IptvChannel>, program: IptvProgram) {
        if (onProgram != null) {
            onProgram(key, resolvedChannels, program)
        } else resolvedChannels.forEach { channel ->
            val nowProgram = pickNow(nowCandidates[channel.id], program, nowUtc)
            nowCandidates[channel.id] = nowProgram
            if (program.startUtcMillis > nowUtc) {
                val future = upcomingCandidates.getOrPut(channel.id) { mutableListOf() }
                addUpcomingCandidate(future, program, limit = epgUpcomingProgramLimit)
            } else if (program.endUtcMillis <= nowUtc && program.endUtcMillis > recentCutoffByChannelId.getValue(channel.id)) {
                val recent = recentCandidates.getOrPut(channel.id) { mutableListOf() }
                val limit = recentLimitByChannelId.getValue(channel.id)
                addRecentCandidate(recent, program, limit)
            }
        }
    }
    val openEnded = OpenEndedPrograms { key, program ->
        val resolved = xmlChannelResolveCache[key].orEmpty()
        if (resolved.isNotEmpty() && program.endUtcMillis > recentCutoff) emit(key, resolved, program)
    }

    val parser = android.util.Xml.newPullParser()
    if (keepPartial) runCatching { parser.setFeature("http://xmlpull.org/v1/doc/features.html#relaxed", true) }
    var currentArtwork: String? = null
    var currentCategory: String? = null
    parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
    parser.setInput(input, null)
    var eventType = parser.eventType
    var parsedEvents = 0

    var programmesRead = 0

    try {
        while (eventType != XmlPullParser.END_DOCUMENT) {
            if ((parsedEvents++ and 0xFF) == 0) {
                checkActive()
                if (onProgram == null) abortLargeEpgWorkIfInteractive(channels.size)
            }
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    when (parser.name.lowercase(Locale.US)) {
                        "channel" -> {
                            currentXmlChannelId = normalizeChannelKey(parser.getAttributeValue(null, "id") ?: "")
                        }
                        "display-name" -> {
                            val xmlId = currentXmlChannelId
                            val displayText = parser.readGuideText()
                            if (!xmlId.isNullOrBlank()) {
                                val display = normalizeChannelKey(displayText)
                                if (display.isNotBlank()) {
                                    val isUseful = guideKeyCandidates(display).any { it in keyLookup } ||
                                        "guide-fallback:${normalizeLooseKey(stripQualitySuffixes(display))}" in keyLookup
                                    if (isUseful) {
                                        xmlChannelNameMap.getOrPut(xmlId) { mutableSetOf() }.add(display)
                                    }
                                }
                            }
                        }
                        "programme" -> {
                            val rawKey = normalizeChannelKey(parser.getAttributeValue(null, "channel") ?: "")
                            // Most entries in a large XMLTV file are not in this
                            // viewport. Do not parse their dates/titles/descriptions.
                            val resolved = xmlChannelResolveCache.getOrPut(rawKey) {
                                resolveXmlTvChannels(rawKey, xmlChannelNameMap, keyLookup)
                            }
                            val start = if (resolved.isNotEmpty()) parseXmlTvDate(parser.getAttributeValue(null, "start")) else 0L
                            val stop = if (resolved.isNotEmpty()) parseXmlTvDate(parser.getAttributeValue(null, "stop")) else 0L
                            if (resolved.isNotEmpty()) openEnded.nextStarts(rawKey, start)
                            // Skip programmes that ended before the recent cutoff
                            if (resolved.isEmpty() || (stop > 0L && stop <= recentCutoff) || (start > 0L && start >= futureCutoff)) {
                                currentChannelKey = null
                            } else {
                                currentChannelKey = rawKey
                                currentStart = start
                                currentStop = stop
                                currentTitle.clear()
                                currentDesc.clear()
                                currentEpisode.clear()
                                currentArtwork = null
                                currentCategory = null
                            }
                        }
                        "title" -> {
                            if (currentChannelKey != null) {
                                val lang = parser.getAttributeValue(null, "lang")
                                currentTitle.offer(parser.readGuideText(), lang)
                            }
                        }
                        "desc" -> {
                            if (currentChannelKey != null) {
                                val lang = parser.getAttributeValue(null, "lang")
                                currentDesc.offer(parser.readGuideText(), lang)
                            }
                        }
                        "sub-title" -> if (currentChannelKey != null) {
                            val lang = parser.getAttributeValue(null, "lang")
                            currentEpisode.offerTitle(parser.readGuideText(), lang)
                        }
                        "episode-num" -> if (currentChannelKey != null) {
                            val system = parser.getAttributeValue(null, "system")
                            currentEpisode.offerNumber(parser.readGuideText(), system)
                        }
                        "icon" -> if (currentChannelKey != null) {
                            currentArtwork = com.arflix.tv.data.model.safeSportsImage(parser.getAttributeValue(null, "src"))
                        }
                        "category" -> if (currentChannelKey != null) {
                            val value = parser.readGuideText().trim()
                            currentCategory = listOfNotNull(currentCategory, value).joinToString(" ").take(200)
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    when {
                        parser.name.equals("channel", ignoreCase = true) -> {
                            currentXmlChannelId = null
                        }
                        parser.name.equals("programme", ignoreCase = true) -> {
                        val key = currentChannelKey
                        val resolvedChannels = key?.let {
                            xmlChannelResolveCache[it] ?: resolveXmlTvChannels(it, xmlChannelNameMap, keyLookup)
                                .also { resolved -> xmlChannelResolveCache[it] = resolved }
                        }.orEmpty()
                        val openEnd = currentStop <= 0L && currentStart > 0L
                        if (resolvedChannels.isNotEmpty() && (currentStop > currentStart || openEnd)) {
                            programmesRead++
                            val program = IptvProgram(
                                title = currentTitle.value ?: context.appString(R.string.program_unknown),
                                description = currentEpisode.inFrontOf(currentDesc.value),
                                startUtcMillis = currentStart,
                                endUtcMillis = currentStop,
                                artworkUrl = currentArtwork,
                                category = currentCategory,
                            )
                            if (openEnd) openEnded.add(key!!, program) else emit(key!!, resolvedChannels, program)
                        }
                        currentChannelKey = null
                    }
                    }
                }
            }
            eventType = if (parser.eventType == XmlPullParser.END_DOCUMENT) XmlPullParser.END_DOCUMENT else parser.next()
        }
    } catch (error: Exception) {
        val damaged = error is org.xmlpull.v1.XmlPullParserException || error is java.io.EOFException
        if (!damaged || !keepPartial || programmesRead == 0) throw error
        System.err.println("[EPG] Guide is damaged or cut off; keeping the $programmesRead programmes before that")
    }
    openEnded.finish()

    return if (onProgram != null) emptyMap()
    else buildParsedNowNextResult(channels, nowCandidates, upcomingCandidates, recentCandidates)
}

internal fun IptvRepository.parseXmlTvNowNextWithSax(
    input: InputStream,
    channels: List<IptvChannel>,
    checkActive: () -> Unit = {},
): Map<String, IptvNowNext> {
    if (channels.isEmpty()) return emptyMap()

    val nowUtc = System.currentTimeMillis()
    val recentCutoff = xmlTvRecentCutoff(channels, nowUtc)
    val futureCutoff = nowUtc + xmlTvFutureWindowMs
    val recentCutoffByChannelId = buildRecentCutoffByChannelId(channels, nowUtc)
    val recentLimitByChannelId = buildRecentLimitByChannelId(channels)

    val keyLookup = buildChannelKeyLookup(channels)
    val xmlChannelNameMap = mutableMapOf<String, MutableSet<String>>()
    val xmlChannelResolveCache = mutableMapOf<String, List<IptvChannel>>()
    val nowCandidates = mutableMapOf<String, IptvProgram?>()
    val upcomingCandidates = mutableMapOf<String, MutableList<IptvProgram>>()
    val recentCandidates = mutableMapOf<String, MutableList<IptvProgram>>()

    val factory = SAXParserFactory.newInstance().apply {
        isNamespaceAware = false
        isValidating = false
        runCatching { setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true) }
        runCatching { setFeature("http://xml.org/sax/features/validation", false) }
        runCatching { setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
    }
    val parser = factory.newSAXParser()

    fun emit(resolvedChannels: List<IptvChannel>, program: IptvProgram) {
        resolvedChannels.forEach { channel ->
            val nowProgram = pickNow(nowCandidates[channel.id], program, nowUtc)
            nowCandidates[channel.id] = nowProgram
            if (program.startUtcMillis > nowUtc) {
                val future = upcomingCandidates.getOrPut(channel.id) { mutableListOf() }
                addUpcomingCandidate(future, program, limit = epgUpcomingProgramLimit)
            } else if (program.endUtcMillis <= nowUtc && program.endUtcMillis > recentCutoffByChannelId.getValue(channel.id)) {
                // Recently ended program – keep for the past-window in the EPG guide
                val recent = recentCandidates.getOrPut(channel.id) { mutableListOf() }
                val limit = recentLimitByChannelId.getValue(channel.id)
                addRecentCandidate(recent, program, limit)
            }
        }
    }
    val openEnded = OpenEndedPrograms { key, program ->
        if (program.endUtcMillis > recentCutoff) emit(xmlChannelResolveCache[key].orEmpty(), program)
    }
    var currentTextLanguage: String? = null

    var currentXmlChannelId: String? = null
    var currentChannelKey: String? = null
    var currentStart = 0L
    var currentStop = 0L
    val currentTitle = GuideLanguageText()
    val currentDesc = GuideLanguageText()
    val currentEpisode = GuideEpisode()
    var readingDisplayName = false
    var readingTitle = false
    var readingDesc = false
    var readingCategory = false
    var readingEpisode = false
    var currentEpisodeSystem: String? = null
    var currentArtwork: String? = null
    var currentCategory: String? = null
    val textBuffer = StringBuilder(128)

    val handler = object : DefaultHandler() {
        private var parsedElements = 0

        override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes?) {
            if ((parsedElements++ and 0xFF) == 0) {
                checkActive()
                abortLargeEpgWorkIfInteractive(channels.size)
            }
            val name = (localName?.takeIf { it.isNotEmpty() } ?: qName ?: "").lowercase(Locale.US)
            when (name) {
                "channel" -> {
                    currentXmlChannelId = normalizeChannelKey(attributes?.getValue("id").orEmpty())
                }
                "display-name" -> {
                    readingDisplayName = currentXmlChannelId
                        ?.let { xmlId -> keyLookup[xmlId].isNullOrEmpty() }
                        ?: false
                    textBuffer.setLength(0)
                }
                "programme" -> {
                    val start = parseXmlTvDate(attributes?.getValue("start"))
                    val stop = parseXmlTvDate(attributes?.getValue("stop"))
                    openEnded.nextStarts(normalizeChannelKey(attributes?.getValue("channel").orEmpty()), start)
                    if ((stop > 0L && stop <= recentCutoff) || (start > 0L && start >= futureCutoff)) {
                        currentChannelKey = null
                        currentStart = 0L
                        currentStop = 0L
                    } else {
                        currentChannelKey = normalizeChannelKey(attributes?.getValue("channel").orEmpty())
                        currentStart = start
                        currentStop = stop
                    }
                    currentTitle.clear()
                    currentDesc.clear()
                    currentEpisode.clear()
                    currentArtwork = null
                    currentCategory = null
                }
                "title" -> {
                    if (!currentChannelKey.isNullOrBlank()) {
                        readingTitle = true
                        currentTextLanguage = attributes?.getValue("lang")
                        textBuffer.setLength(0)
                    }
                }
                "desc" -> {
                    if (!currentChannelKey.isNullOrBlank()) {
                        readingDesc = true
                        currentTextLanguage = attributes?.getValue("lang")
                        textBuffer.setLength(0)
                    }
                }
                "icon" -> if (!currentChannelKey.isNullOrBlank()) {
                    currentArtwork = com.arflix.tv.data.model.safeSportsImage(attributes?.getValue("src"))
                }
                "sub-title", "episode-num" -> if (!currentChannelKey.isNullOrBlank()) {
                    readingEpisode = true
                    currentTextLanguage = attributes?.getValue("lang")
                    currentEpisodeSystem = attributes?.getValue("system")
                    textBuffer.setLength(0)
                }
                "category" -> if (!currentChannelKey.isNullOrBlank()) {
                    readingCategory = true
                    textBuffer.setLength(0)
                }
            }
        }

        override fun characters(ch: CharArray?, start: Int, length: Int) {
            if (ch == null || length <= 0) return
            if (readingDisplayName || readingTitle || readingDesc || readingCategory || readingEpisode) {
                textBuffer.append(ch, start, length)
            }
        }

        override fun endElement(uri: String?, localName: String?, qName: String?) {
            val name = (localName?.takeIf { it.isNotEmpty() } ?: qName ?: "").lowercase(Locale.US)
            when (name) {
                "display-name" -> {
                    if (readingDisplayName) {
                        val xmlId = currentXmlChannelId
                        if (!xmlId.isNullOrBlank()) {
                            val display = normalizeChannelKey(textBuffer.toString())
                            if (display.isNotBlank()) {
                                val isUseful = guideKeyCandidates(display).any { it in keyLookup } ||
                                    "guide-fallback:${normalizeLooseKey(stripQualitySuffixes(display))}" in keyLookup
                                if (isUseful) {
                                    xmlChannelNameMap.getOrPut(xmlId) { mutableSetOf() }.add(display)
                                }
                            }
                        }
                        readingDisplayName = false
                        textBuffer.setLength(0)
                    }
                }
                "channel" -> {
                    currentXmlChannelId = null
                }
                "title" -> {
                    if (readingTitle) {
                        currentTitle.offer(textBuffer.toString(), currentTextLanguage)
                        readingTitle = false
                        textBuffer.setLength(0)
                    }
                }
                "desc" -> {
                    if (readingDesc) {
                        currentDesc.offer(textBuffer.toString(), currentTextLanguage)
                        readingDesc = false
                        textBuffer.setLength(0)
                    }
                }
                "sub-title", "episode-num" -> if (readingEpisode) {
                    if (name == "sub-title") currentEpisode.offerTitle(textBuffer.toString(), currentTextLanguage)
                    else currentEpisode.offerNumber(textBuffer.toString(), currentEpisodeSystem)
                    readingEpisode = false
                    textBuffer.setLength(0)
                }
                "category" -> if (readingCategory) {
                    currentCategory = listOfNotNull(currentCategory, textBuffer.toString().trim()).joinToString(" ").take(200)
                    readingCategory = false
                    textBuffer.setLength(0)
                }
                "programme" -> {
                    val key = currentChannelKey
                    val resolvedChannels = key?.let {
                        xmlChannelResolveCache[it] ?: resolveXmlTvChannels(it, xmlChannelNameMap, keyLookup)
                            .also { resolved -> xmlChannelResolveCache[it] = resolved }
                    }.orEmpty()
                    val openEnd = currentStop <= 0L && currentStart > 0L
                    if (resolvedChannels.isNotEmpty() && (currentStop > currentStart || openEnd)) {
                        val program = IptvProgram(
                            title = currentTitle.value ?: context.appString(R.string.program_unknown),
                            description = currentEpisode.inFrontOf(currentDesc.value),
                            startUtcMillis = currentStart,
                            endUtcMillis = currentStop,
                            artworkUrl = currentArtwork,
                            category = currentCategory,
                        )
                        if (openEnd) openEnded.add(key!!, program) else emit(resolvedChannels, program)
                    }
                    currentChannelKey = null
                    currentStart = 0L
                    currentStop = 0L
                    currentTitle.clear()
                    currentDesc.clear()
                    currentEpisode.clear()
                }
            }
        }
    }

    parser.parse(input, handler)
    openEnded.finish()

    return buildParsedNowNextResult(channels, nowCandidates, upcomingCandidates, recentCandidates)
}

private fun parseXmlTvDate(rawValue: String?): Long {
    if (rawValue.isNullOrBlank()) return 0L
    val value = rawValue.trim()

    parseFixedXmlTvDate(value)?.let { return it }

    // Dispatch on shape so the common offset-less case never throws: the
    // old runCatching/recoverCatching chain allocated two Results and
    // filled a stack trace for every such value (2x per programme).
    val hasOffset = value.endsWith("Z", ignoreCase = true) ||
        value.contains("+") ||
        value.lastIndexOf('-') > 7
    if (hasOffset) {
        try {
            return OffsetDateTime.parse(value, XMLTV_OFFSET_FORMATTER).toInstant().toEpochMilli()
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            // Fall through to the local attempt below, as before.
        }
    }
    return try {
        val local = LocalDateTime.parse(value.take(14), XMLTV_LOCAL_FORMATTER)
        local.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        0L
    }
}

/**
 * XMLTV timestamps are overwhelmingly `yyyyMMddHHmmss +HHmm`. Parsing that
 * fixed representation directly avoids two DateTimeFormatter parses (and an
 * exception on offset-less values) for every programme. A 100 MB guide can
 * contain hundreds of thousands of these values, so the generic fallback is
 * intentionally reserved for uncommon provider-specific formats.
 */
internal fun parseFixedXmlTvDate(value: String): Long? {
    if (value.length < 12) return null
    for (index in 0 until 12) {
        if (!value[index].isDigit()) return null
    }
    // XMLTV allows leaving out the seconds.
    val hasSeconds = value.length >= 14 && value[12].isDigit() && value[13].isDigit()

    fun number(start: Int, length: Int): Int {
        var result = 0
        for (index in start until start + length) {
            result = result * 10 + (value[index] - '0')
        }
        return result
    }

    // Plain try/catch: unlike runCatching this allocates nothing on the
    // hot path (hundreds of thousands of programmes per guide). Only
    // invalid dates (e.g. month 13) take the throw branch.
    return try {
        val local = LocalDateTime.of(
            number(0, 4),
            number(4, 2),
            number(6, 2),
            number(8, 2),
            number(10, 2),
            if (hasSeconds) number(12, 2) else 0,
        )

        var offsetStart = if (hasSeconds) 14 else 12
        while (offsetStart < value.length && value[offsetStart].isWhitespace()) {
            offsetStart++
        }
        if (offsetStart >= value.length) {
            local.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        } else if (value[offsetStart] == 'Z' || value[offsetStart] == 'z') {
            local.toInstant(ZoneOffset.UTC).toEpochMilli()
        } else {
            val sign = when (value[offsetStart]) {
                '+' -> 1
                '-' -> -1
                else -> return null
            }
            val hourStart = offsetStart + 1
            if (hourStart + 1 >= value.length ||
                !value[hourStart].isDigit() ||
                !value[hourStart + 1].isDigit()
            ) {
                return null
            }
            val offsetHours = (value[hourStart] - '0') * 10 + (value[hourStart + 1] - '0')
            val minuteStart = if (value.getOrNull(hourStart + 2) == ':') hourStart + 3 else hourStart + 2
            val offsetMinutes = if (
                minuteStart + 1 < value.length &&
                value[minuteStart].isDigit() &&
                value[minuteStart + 1].isDigit()
            ) {
                (value[minuteStart] - '0') * 10 + (value[minuteStart + 1] - '0')
            } else {
                0
            }
            val offset = ZoneOffset.ofTotalSeconds(sign * (offsetHours * 60 + offsetMinutes) * 60)
            local.toInstant(offset).toEpochMilli()
        }
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        null
    }
}
