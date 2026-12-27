package com.arflix.tv.data.usenet

import com.arflix.tv.R
import com.arflix.tv.util.uiText
import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.util.Locale
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory

/** One article of a posted file. [bytes] is the encoded article size the NZB states. */
data class NzbSegment(val number: Int, val bytes: Long, val messageId: String)

/** One posted file: its segments in order, and the name taken from the subject line. */
data class NzbFile(
    val subject: String,
    val poster: String,
    val groups: List<String>,
    val segments: List<NzbSegment>
) {
    /** The quoted file name in the subject ("... "name.mkv" yEnc (1/50)"), else the subject. */
    val fileName: String = fileNameFromSubject(subject)

    /** What the articles hold encoded; the decoded file is about 2% smaller. */
    val encodedBytes: Long = segments.sumOf { it.bytes }

    val extension: String get() = fileName.substringAfterLast('.', "").lowercase(Locale.US)

    companion object {
        private val QUOTED = Regex("\"([^\"]+)\"")
        private val YENC_TAIL = Regex("""\s*yEnc\s*(\(\d+/\d+\))?.*$""", RegexOption.IGNORE_CASE)
        private val COUNTER = Regex("""^\s*\[\d+/\d+]\s*-?\s*""")

        fun fileNameFromSubject(subject: String): String {
            QUOTED.find(subject)?.let { return it.groupValues[1].trim() }
            // No quotes: "name.mkv yEnc (1/50)" or "[01/10] - name.mkv (1/50)".
            return subject.replace(YENC_TAIL, "")
                .replace(Regex("""\s*\(\d+/\d+\)\s*$"""), "")
                .replace(COUNTER, "")
                .trim()
        }
    }
}

data class Nzb(val files: List<NzbFile>, val meta: Map<String, String> = emptyMap())

class NzbParseException(message: String) : Exception(message)

object NzbParser {
    fun parse(bytes: ByteArray): Nzb {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            isExpandEntityReferences = false
            // An NZB comes from the internet: no external entities, no DTD fetches.
            trySet { setFeature("http://apache.org/xml/features/disallow-doctype-decl", false) }
            trySet { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            trySet { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            trySet { setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
            trySet { setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true) }
        }
        val doc = try {
            val builder = factory.newDocumentBuilder()
            builder.setEntityResolver { _, _ -> org.xml.sax.InputSource(ByteArrayInputStream(ByteArray(0))) }
            builder.parse(ByteArrayInputStream(bytes))
        } catch (e: Exception) {
            throw NzbParseException(uiText("This NZB file is not valid", R.string.usenet_err_nzb))
        }
        val root = doc.documentElement ?: throw NzbParseException(uiText("This NZB file is not valid", R.string.usenet_err_nzb))
        if (!root.tagName.equals("nzb", ignoreCase = true) && !root.tagName.endsWith(":nzb")) {
            throw NzbParseException(uiText("This NZB file is not valid", R.string.usenet_err_nzb))
        }
        val meta = LinkedHashMap<String, String>()
        root.children("head").firstOrNull()?.children("meta")?.forEach { m ->
            val type = m.getAttribute("type").trim()
            if (type.isNotEmpty()) meta[type.lowercase(Locale.US)] = m.textContent.trim()
        }
        val files = root.children("file").mapNotNull { f ->
            val groups = f.children("groups").firstOrNull()?.children("group")?.map { it.textContent.trim() }.orEmpty()
            val segments = f.children("segments").firstOrNull()?.children("segment")?.mapNotNull { s ->
                val id = s.textContent.trim().removePrefix("<").removeSuffix(">")
                if (id.isEmpty()) return@mapNotNull null
                NzbSegment(
                    number = s.getAttribute("number").toIntOrNull() ?: 0,
                    bytes = s.getAttribute("bytes").toLongOrNull() ?: 0L,
                    messageId = id
                )
            }.orEmpty().sortedBy { it.number }.distinctBy { it.number }
            if (segments.isEmpty()) null
            else NzbFile(
                subject = f.getAttribute("subject"),
                poster = f.getAttribute("poster"),
                groups = groups,
                segments = segments
            )
        }
        if (files.isEmpty()) throw NzbParseException(uiText("This NZB file is not valid", R.string.usenet_err_nzb))
        return Nzb(files, meta)
    }

    private fun Element.children(name: String): List<Element> {
        val out = ArrayList<Element>()
        val nodes = childNodes
        for (i in 0 until nodes.length) {
            val n = nodes.item(i)
            if (n is Element) {
                val tag = n.tagName.substringAfter(':')
                if (tag.equals(name, ignoreCase = true)) out += n
            }
        }
        return out
    }

    private inline fun trySet(block: () -> Unit) {
        try { block() } catch (_: Exception) { }
    }
}
