@file:Suppress("unused")
package java.util.regex

import arvio.compat.text.Regex
import arvio.compat.text.Scan

open class PatternSyntaxException(message: String?) : IllegalArgumentException(message)

class Pattern internal constructor(internal val regex: Regex, private val flags: Int) {
    fun matcher(s: CharSequence) = Matcher(this, s)
    fun pattern() = regex.pattern
    fun flags() = flags
    fun split(s: CharSequence): Array<String> = regex.split(s).dropLastWhile { it.isEmpty() }.toTypedArray()
    fun toRegex() = regex
    override fun toString() = regex.pattern
    companion object {
        const val UNIX_LINES = 1
        const val CASE_INSENSITIVE = 2
        const val COMMENTS = 4
        const val MULTILINE = 8
        const val LITERAL = 16
        const val DOTALL = 32
        const val UNICODE_CASE = 64
        fun compile(p: String, flags: Int = 0) = Pattern(Regex(p, flags), flags)
        fun quote(s: String) = Regex.escape(s)
        fun matches(p: String, s: CharSequence) = Regex(p).matches(s)
    }
}
class Matcher internal constructor(private val p: Pattern, private val s: CharSequence) {
    private var scan: Scan? = null
    private var m: IntArray? = null
    private var at = 0
    private fun scan(): Scan = scan?.takeIf { it.isOpen } ?: Scan(p.regex.engine, s).also { scan = it }
    private fun set(x: IntArray?): Boolean { m = x; if (x == null) { scan?.close(); scan = null }; return x != null }
    private fun have() = m ?: throw IllegalStateException("No match found")
    fun find(): Boolean { if (at > s.length) return set(null); return set(scan().find(at)).also { at = m?.let(Scan::after) ?: (s.length + 1) } }
    fun find(i: Int): Boolean { at = i; return find() }
    fun matches(): Boolean = set(scan().whole()).also { at = m?.let(Scan::after) ?: 0 }
    fun lookingAt(): Boolean = set(scan().at(0)).also { at = m?.let(Scan::after) ?: 0 }
    fun group(): String = group(0)!!
    fun group(i: Int): String? { val m = have(); if (i < 0 || i * 2 >= m.size) throw IndexOutOfBoundsException("No group $i"); return if (m[i * 2] < 0) null else s.substring(m[i * 2], m[i * 2 + 1]) }
    fun group(n: String): String? { val i = p.regex.engine.group(n); if (i < 0) throw IllegalArgumentException("No group with name <$n>"); return group(i) }
    fun groupCount() = p.regex.engine.groupCount
    fun start() = have()[0]
    fun end() = have()[1]
    fun start(i: Int) = have()[i * 2]
    fun end(i: Int) = have()[i * 2 + 1]
    fun reset(): Matcher { at = 0; m = null; return this }
    fun replaceAll(r: String) = p.regex.replace(s, r)
    fun replaceFirst(r: String) = p.regex.replaceFirst(s, r)
}
