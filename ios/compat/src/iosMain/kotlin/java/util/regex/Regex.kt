@file:Suppress("unused")
package java.util.regex

open class PatternSyntaxException(message: String?) : IllegalArgumentException(message)

class Pattern private constructor(private val p: String, private val flags: Int) {
    internal val regex: Regex = try { Regex(p, buildSet { if (flags and CASE_INSENSITIVE != 0) add(RegexOption.IGNORE_CASE); if (flags and MULTILINE != 0) add(RegexOption.MULTILINE); if (flags and DOTALL != 0) add(RegexOption.DOT_MATCHES_ALL) }) } catch (e: IllegalArgumentException) { throw PatternSyntaxException(e.message) }
    fun matcher(s: CharSequence) = Matcher(this, s)
    fun pattern() = p
    fun flags() = flags
    fun split(s: CharSequence): Array<String> = regex.split(s).dropLastWhile { it.isEmpty() }.toTypedArray()
    fun toRegex() = regex
    override fun toString() = p
    companion object {
        const val CASE_INSENSITIVE = 2
        const val MULTILINE = 8
        const val DOTALL = 32
        const val UNICODE_CASE = 64
        const val LITERAL = 16
        const val COMMENTS = 4
        fun compile(p: String, flags: Int = 0) = Pattern(if (flags and LITERAL != 0) Regex.escape(p) else p, flags)
        fun quote(s: String) = Regex.escape(s)
        fun matches(p: String, s: CharSequence) = Regex(p).matches(s)
    }
}
class Matcher internal constructor(private val p: Pattern, private var s: CharSequence) {
    private var m: MatchResult? = null
    private var at = 0
    fun find(): Boolean { m = if (at > s.length) null else p.regex.find(s, at); m?.let { at = if (it.range.isEmpty()) it.range.first + 1 else it.range.last + 1 }; if (m == null) at = s.length + 1; return m != null }
    fun find(i: Int): Boolean { at = i; return find() }
    fun matches(): Boolean { m = p.regex.matchEntire(s); return m != null }
    fun lookingAt(): Boolean { m = p.regex.matchAt(s, 0); return m != null }
    fun group(): String = m!!.value
    fun group(i: Int): String? = m!!.groups[i]?.value
    fun group(n: String): String? = m!!.groups[n]?.value
    fun groupCount() = m?.groups?.size?.minus(1) ?: 0
    fun start() = m!!.range.first
    fun end() = m!!.range.last + 1
    fun start(i: Int) = m!!.groups[i]?.range?.first ?: -1
    fun end(i: Int) = m!!.groups[i]?.range?.last?.plus(1) ?: -1
    fun reset(): Matcher { at = 0; m = null; return this }
    fun replaceAll(r: String) = p.regex.replace(s, r)
    fun replaceFirst(r: String) = p.regex.replaceFirst(s, r)
}
