package com.arflix.tv.data.repository

import com.arflix.tv.data.model.IptvProgram
import java.io.InputStream
import java.util.Locale
import org.xmlpull.v1.XmlPullParser

/** Longest programme assumed when a guide gives no end time and the next one starts much later. */
private const val OPEN_PROGRAM_MAX_MS = 6 * 60 * 60_000L

/** Length of the last programme of a channel when the guide gives no end time. */
private const val OPEN_PROGRAM_LAST_MS = 60 * 60_000L

/**
 * Makes the usual mistakes in guide files harmless, so one bad title does not cost the whole
 * guide: a loose `&` ("Tom & Jerry"), a loose `<` ("5 < 6") and HTML names such as `&eacute;`
 * that XML does not know. Everything else, CDATA included, passes through as it is.
 */
internal class GuideTextRepairInputStream(private val source: InputStream) : InputStream() {
    private val buffer = ByteArray(BUFFER_BYTES)
    private var position = 0
    private var end = 0
    private var finished = false
    private var inCdata = false

    /** Replacement text that did not fit the caller's array yet. */
    private var pending = EMPTY
    private var pendingAt = 0

    override fun read(): Int {
        val one = ByteArray(1)
        return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xFF
    }

    override fun read(target: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        var written = off
        val limit = off + len
        while (written < limit) {
            if (pendingAt < pending.size) {
                target[written++] = pending[pendingAt++]
                continue
            }
            if (position >= end) {
                // Hand over what there is before waiting for the network again.
                if (written > off || !fill(1)) break
            }
            val current = buffer[position]
            if (inCdata) {
                if (current == ']'.code.toByte() && startsWith(CDATA_END)) {
                    inCdata = false
                    replaceNext(CDATA_END.size, CDATA_END)
                } else {
                    target[written++] = current
                    position++
                }
            } else if (current == '&'.code.toByte()) {
                repairAmpersand()
            } else if (current == '<'.code.toByte()) {
                repairLessThan()
            } else {
                target[written++] = current
                position++
            }
        }
        return if (written == off) -1 else written - off
    }

    override fun close() = source.close()

    /** `&name;`, `&#12;` and `&#x1F;` stay; anything else was meant as a plain ampersand. */
    private fun repairAmpersand() {
        fill(LONGEST_ENTITY)
        var index = position + 1
        val last = minOf(end, position + LONGEST_ENTITY)
        while (index < last && buffer[index] != ';'.code.toByte()) {
            val ch = (buffer[index].toInt() and 0xFF).toChar()
            if (!(ch in 'a'..'z' || ch in 'A'..'Z' || ch in '0'..'9' || ch == '#')) break
            index++
        }
        val name = if (index < last && buffer[index] == ';'.code.toByte()) {
            String(buffer, position + 1, index - position - 1, Charsets.US_ASCII)
        } else {
            ""
        }
        val htmlCode = HTML_ENTITIES[name]
        when {
            name in XML_ENTITIES || isCharacterReference(name) ->
                replaceNext(name.length + 2, "&$name;".toByteArray(Charsets.US_ASCII))
            htmlCode != null -> replaceNext(name.length + 2, "&#$htmlCode;".toByteArray(Charsets.US_ASCII))
            else -> replaceNext(1, AMPERSAND)
        }
    }

    private fun repairLessThan() {
        fill(CDATA_START.size)
        if (startsWith(CDATA_START)) {
            inCdata = true
            replaceNext(CDATA_START.size, CDATA_START)
            return
        }
        val next = if (position + 1 < end) (buffer[position + 1].toInt() and 0xFF).toChar() else ' '
        val opensTag = next in 'a'..'z' || next in 'A'..'Z' || next == '/' || next == '!' || next == '?' || next == '_'
        replaceNext(1, if (opensTag) LESS_THAN_TAG else LESS_THAN_TEXT)
    }

    private fun replaceNext(length: Int, text: ByteArray) {
        position += length
        pending = text
        pendingAt = 0
    }

    private fun startsWith(text: ByteArray): Boolean {
        if (!fill(text.size)) return false
        return text.indices.all { buffer[position + it] == text[it] }
    }

    /** Makes [count] bytes available from [position]; false when the file ends before that. */
    private fun fill(count: Int): Boolean {
        if (end - position >= count) return true
        if (position > 0) {
            System.arraycopy(buffer, position, buffer, 0, end - position)
            end -= position
            position = 0
        }
        while (end < count && !finished) {
            val read = source.read(buffer, end, buffer.size - end)
            if (read < 0) finished = true else end += read
        }
        return end >= count
    }

    private companion object {
        const val BUFFER_BYTES = 64 * 1024
        const val LONGEST_ENTITY = 12
        val EMPTY = ByteArray(0)
        val AMPERSAND = "&amp;".toByteArray(Charsets.US_ASCII)
        val LESS_THAN_TEXT = "&lt;".toByteArray(Charsets.US_ASCII)
        val LESS_THAN_TAG = "<".toByteArray(Charsets.US_ASCII)
        val CDATA_START = "<![CDATA[".toByteArray(Charsets.US_ASCII)
        val CDATA_END = "]]>".toByteArray(Charsets.US_ASCII)
        val XML_ENTITIES = setOf("amp", "lt", "gt", "quot", "apos")

        /** HTML names of the characters 160 to 255, in that order, and the punctuation guides use. */
        val HTML_ENTITIES: Map<String, Int> = buildMap {
            ("nbsp iexcl cent pound curren yen brvbar sect uml copy ordf laquo not shy reg macr deg plusmn sup2 sup3 " +
                "acute micro para middot cedil sup1 ordm raquo frac14 frac12 frac34 iquest Agrave Aacute Acirc Atilde " +
                "Auml Aring AElig Ccedil Egrave Eacute Ecirc Euml Igrave Iacute Icirc Iuml ETH Ntilde Ograve Oacute " +
                "Ocirc Otilde Ouml times Oslash Ugrave Uacute Ucirc Uuml Yacute THORN szlig agrave aacute acirc atilde " +
                "auml aring aelig ccedil egrave eacute ecirc euml igrave iacute icirc iuml eth ntilde ograve oacute " +
                "ocirc otilde ouml divide oslash ugrave uacute ucirc uuml yacute thorn yuml")
                .split(' ').forEachIndexed { index, name -> put(name, 160 + index) }
            putAll(
                mapOf(
                    "ndash" to 8211, "mdash" to 8212, "lsquo" to 8216, "rsquo" to 8217, "ldquo" to 8220,
                    "rdquo" to 8221, "bdquo" to 8222, "bull" to 8226, "hellip" to 8230, "euro" to 8364,
                    "trade" to 8482, "OElig" to 338, "oelig" to 339, "Scaron" to 352, "scaron" to 353,
                )
            )
        }

        fun isCharacterReference(name: String): Boolean = when {
            name.startsWith("#x") || name.startsWith("#X") ->
                name.length > 2 && name.drop(2).all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
            name.startsWith("#") -> name.length > 1 && name.drop(1).all { it in '0'..'9' }
            else -> false
        }
    }
}

/**
 * The text of the current element, up to its end tag. Unlike `nextText()` it does not give up
 * on markup inside the text, or on a file that ends here.
 */
internal fun XmlPullParser.readGuideText(): String {
    var text: String? = null
    var builder: StringBuilder? = null
    var depth = 1
    while (true) {
        when (next()) {
            XmlPullParser.TEXT -> {
                val part = getText().orEmpty()
                if (text == null) text = part else (builder ?: StringBuilder(text).also { builder = it }).append(part)
            }
            XmlPullParser.START_TAG -> depth++
            XmlPullParser.END_TAG -> if (--depth == 0) return builder?.toString() ?: text.orEmpty()
            XmlPullParser.END_DOCUMENT -> return builder?.toString() ?: text.orEmpty()
        }
    }
}

/** One text of a programme that a guide can give in several languages: the app's own, else the first. */
internal class GuideLanguageText(private val language: String = Locale.getDefault().language) {
    var value: String? = null
        private set
    private var isPreferred = false

    fun clear() {
        value = null
        isPreferred = false
    }

    fun offer(text: String, lang: String?) {
        val cleaned = text.trim().ifBlank { return }
        val preferred = lang != null && language.isNotEmpty() &&
            lang.trim().substringBefore('-').substringBefore('_').equals(language, ignoreCase = true)
        if (value == null || (preferred && !isPreferred)) {
            value = cleaned
            isPreferred = preferred
        }
    }
}

/**
 * Programmes without an end time last until the next one on the same channel. Each waits here
 * until that one comes by; [emit] then gets it with its end filled in.
 */
internal class OpenEndedPrograms(private val emit: (channelKey: String, IptvProgram) -> Unit) {
    private val waiting = HashMap<String, IptvProgram>()

    fun add(channelKey: String, program: IptvProgram) {
        waiting[channelKey] = program
    }

    /** The next programme on [channelKey] starts at [startMs]. */
    fun nextStarts(channelKey: String, startMs: Long) {
        if (waiting.isEmpty() || startMs <= 0L) return
        val program = waiting.remove(channelKey) ?: return
        val end = if (startMs > program.startUtcMillis) {
            minOf(startMs, program.startUtcMillis + OPEN_PROGRAM_MAX_MS)
        } else {
            program.startUtcMillis + OPEN_PROGRAM_LAST_MS
        }
        emit(channelKey, program.copy(endUtcMillis = end))
    }

    fun finish() {
        val rest = waiting.toMap()
        waiting.clear()
        rest.forEach { (key, program) -> emit(key, program.copy(endUtcMillis = program.startUtcMillis + OPEN_PROGRAM_LAST_MS)) }
    }
}
