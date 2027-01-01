package org.jsoup
import arvio.compat.text.Regex
import com.fleeksoft.ksoup.Ksoup
import org.jsoup.nodes.Document
object Jsoup {
    fun parse(h: String): Document = Ksoup.parse(h); fun parse(h: String, base: String): Document = Ksoup.parse(h, base); fun parse(h: String, base: String, p: org.jsoup.parser.Parser): Document = Ksoup.parse(h, p, base)
    fun parse(i: java.io.InputStream, cs: String?, base: String): Document { val b = i.readBytes(); val c = cs ?: Regex("""<meta[^>]+charset\s*=\s*["']?([A-Za-z0-9_-]+)""", RegexOption.IGNORE_CASE).find(b.decodeToString(0, minOf(b.size, 4096)))?.groupValues?.get(1); return Ksoup.parse(kotlin.text.String(b, try { java.nio.charset.Charset.forName(c ?: "UTF-8") } catch (_: Exception) { Charsets.UTF_8 }), base) }
    fun parseBodyFragment(h: String): Document = Ksoup.parseBodyFragment(h); fun parseBodyFragment(h: String, base: String): Document = Ksoup.parseBodyFragment(h, base)
}
