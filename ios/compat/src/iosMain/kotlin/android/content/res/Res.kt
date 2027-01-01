@file:Suppress("unused")
package android.content.res

import java.io.File
import java.io.InputStream
import java.util.Locale
import kotlinx.cinterop.toKString
import kotlinx.cinterop.useContents
import platform.Foundation.NSBundle
import platform.UIKit.*

class Configuration() {
    var orientation = ORIENTATION_PORTRAIT; var screenWidthDp = 0; var screenHeightDp = 0; var smallestScreenWidthDp = 0; var uiMode = UI_MODE_TYPE_NORMAL or UI_MODE_NIGHT_YES; var fontScale = 1f; var densityDpi = 320; var touchscreen = TOUCHSCREEN_FINGER; var keyboard = 1; var navigation = 1; var screenLayout = 0
    private var l: Locale = Locale.getDefault()
    var locale: Locale
        get() = l
        set(v) { l = v }
    constructor(c: Configuration) : this() { setTo(c) }
    fun setTo(c: Configuration) { orientation = c.orientation; screenWidthDp = c.screenWidthDp; screenHeightDp = c.screenHeightDp; smallestScreenWidthDp = c.smallestScreenWidthDp; uiMode = c.uiMode; fontScale = c.fontScale; densityDpi = c.densityDpi; touchscreen = c.touchscreen; l = c.l }
    fun setLocale(x: Locale?) { if (x != null) l = x }
    fun setLocales(x: android.os.LocaleList) { l = x.get(0) ?: l }
    fun setLayoutDirection(x: Locale?) {}
    val locales get() = android.os.LocaleList(l)
    val layoutDirection get() = if (android.text.TextUtils.getLayoutDirectionFromLocale(l) == 1) 1 else 0
    override fun equals(other: Any?) = other is Configuration && other.orientation == orientation && other.screenWidthDp == screenWidthDp && other.screenHeightDp == screenHeightDp && other.uiMode == uiMode && other.fontScale == fontScale && other.densityDpi == densityDpi && other.l == l
    override fun hashCode() = (screenWidthDp * 31 + screenHeightDp) * 31 + l.hashCode()
    companion object { const val ORIENTATION_UNDEFINED = 0; const val ORIENTATION_PORTRAIT = 1; const val ORIENTATION_LANDSCAPE = 2; const val UI_MODE_TYPE_MASK = 15; const val UI_MODE_TYPE_NORMAL = 1; const val UI_MODE_TYPE_TELEVISION = 4; const val UI_MODE_NIGHT_MASK = 48; const val UI_MODE_NIGHT_YES = 32; const val UI_MODE_NIGHT_NO = 16; const val TOUCHSCREEN_FINGER = 3; const val TOUCHSCREEN_NOTOUCH = 1; const val SCREENLAYOUT_SIZE_MASK = 15 }
}
/** Files of the app that Android keeps in res/ and assets/; here they are in the app bundle. */
object AppFiles {
    /** A test has no bundle and says where the files are. */
    val root: File by lazy { File(platform.posix.getenv("ARVIO_FILES")?.toKString() ?: (NSBundle.mainBundle.resourcePath + "/android")) }
    class Entry(val type: String, val name: String, val file: String)
    val ids: Map<Int, Entry> by lazy { HashMap<Int, Entry>(8192).also { m -> val f = File(root, "res/ids.tsv"); if (f.exists()) f.forEachLine { l -> val p = l.split('\t'); if (p.size > 2) m[p[0].toInt()] = Entry(p[1], p[2], p.getOrElse(3) { "" }) } } }
    private val texts = HashMap<String, Map<String, String>?>()
    fun table(q: String): Map<String, String>? = synchronized(texts) { texts.getOrPut(q) { val f = File(root, "res/text/$q.tsv"); if (!f.exists()) null else HashMap<String, String>(5000).also { m -> f.forEachLine { l -> val i = l.indexOf('\t'); if (i > 0) { if (l[0] == 'p') { val j = l.indexOf('\t', i + 1); m[l.substring(0, j)] = un(l.substring(j + 1)) } else m[l.substring(0, i)] = un(l.substring(i + 1)) } } } } }
    private fun un(s: String): String { if ('\\' !in s) return s; val o = StringBuilder(s.length); var i = 0; while (i < s.length) { if (s[i] == '\\' && i + 1 < s.length) { i++; o.append(when (s[i]) { 'n' -> '\n'; 't' -> '\t'; else -> s[i] }) } else o.append(s[i]); i++ }; return o.toString() }
    /** The folders Android would look in for a language, best one first. */
    fun tables(l: Locale): List<Map<String, String>> {
        val lang = when (l.language) { "he" -> "iw"; "id" -> "in"; "yi" -> "ji"; else -> l.language }
        val r = ArrayList<String>()
        if (l.script.isNotEmpty()) { if (l.country.isNotEmpty()) r.add("b+$lang+${l.script}+${l.country}"); r.add("b+$lang+${l.script}") }
        if (l.country.isNotEmpty()) r.add("$lang-r${l.country}")
        if (lang == "zh" && l.script == "Hant" && l.country.isEmpty()) r.add("zh-rTW")
        if (lang == "nb" || lang == "nn") { r.add(lang); r.add("no") }
        if (lang == "no") r.add("nb")
        r.add(lang); if (lang == "iw") r.add("he"); if (lang == "in") r.add("id")
        if (lang == "pt" && l.country != "BR") r.add("pt-rPT"); if (lang == "pt") r.add("pt-rBR"); if (lang == "zh" && l.script != "Hant") r.add("zh-rCN")
        return (r.distinct() + "default").mapNotNull { table(it) }
    }
}
class Resources internal constructor(private val c: Configuration) {
    private val own = c; private val tables by lazy { AppFiles.tables(c.locale) }
    fun getConfiguration(): Configuration = if (this === system) Screen.configuration() else own
    val configuration: Configuration get() = getConfiguration()
    val displayMetrics: android.util.DisplayMetrics get() = Screen.metrics()
    val assets get() = AssetManager
    open class NotFoundException(m: String? = null) : RuntimeException(m)
    object Theme
    fun getString(id: Int): String { if (id ushr 24 == 1) return SystemText.of(id); val k = (id and 0xffff).toString(); for (t in tables) t[k]?.let { return it }; throw NotFoundException("String resource ID #0x${id.toString(16)}") }
    fun getText(id: Int): CharSequence = getString(id)
    fun getString(id: Int, vararg a: Any?): String = getString(id).let { s -> java.util.Formatter.format(c.locale, s, a) }
    fun getQuantityString(id: Int, n: Int): String { val k = "p" + (id and 0xffff); val q = Plurals.of(c.locale.language, n); for (t in tables) (t["$k\t$q"] ?: t["$k\tother"])?.let { return it }; throw NotFoundException("Plural resource ID #0x${id.toString(16)}") }
    fun getQuantityString(id: Int, n: Int, vararg a: Any?): String = java.util.Formatter.format(c.locale, getQuantityString(id, n), a)
    fun getIdentifier(n: String, t: String?, p: String?): Int = AppFiles.ids.entries.firstOrNull { it.value.name == n && (t == null || it.value.type == t) }?.key ?: 0
    fun getResourceEntryName(id: Int): String = AppFiles.ids[id]?.name ?: throw NotFoundException("Resource ID #0x${id.toString(16)}")
    fun openRawResource(id: Int): InputStream = java.io.FileInputStream(file(id))
    internal fun file(id: Int) = File(AppFiles.root, "res/" + (AppFiles.ids[id]?.file ?: throw NotFoundException("Resource ID #0x${id.toString(16)}")))
    fun getColor(id: Int, t: Theme?): Int = if (id ushr 24 == 1) 0 else android.graphics.Color.parseColor(AppFiles.ids[id]?.file ?: throw NotFoundException("Color #$id"))
    fun getColor(id: Int) = getColor(id, null)
    private val fonts = HashMap<Int, android.graphics.Typeface>()
    fun getFont(id: Int): android.graphics.Typeface = synchronized(fonts) { fonts.getOrPut(id) { android.graphics.Typeface.createFromFile(file(id)) } }
    fun getDimensionPixelSize(id: Int): Int = 0
    fun updateConfiguration(c: Configuration, m: Any?) {}
    companion object { val system: Resources by lazy { Resources(Configuration()) }; fun getSystem() = system }
}
internal object Plurals {
    fun of(l: String, n: Int): String { val m10 = n % 10; val m100 = n % 100; return when (l) {
        "ja", "zh", "ko", "vi", "th", "id", "in", "ms", "lo", "my", "km" -> "other"
        "fr", "pt", "hy", "hi", "bn", "fa", "gu", "kn", "am", "zu", "as" -> if (n == 0 || n == 1) "one" else "other"
        "ru", "uk", "be" -> if (m10 == 1 && m100 != 11) "one" else if (m10 in 2..4 && m100 !in 12..14) "few" else "many"
        "sr", "hr", "bs" -> if (m10 == 1 && m100 != 11) "one" else if (m10 in 2..4 && m100 !in 12..14) "few" else "other"
        "pl" -> if (n == 1) "one" else if (m10 in 2..4 && m100 !in 12..14) "few" else "many"
        "cs", "sk" -> if (n == 1) "one" else if (n in 2..4) "few" else "other"
        "ar" -> if (n == 0) "zero" else if (n == 1) "one" else if (n == 2) "two" else if (m100 in 3..10) "few" else if (m100 in 11..99) "many" else "other"
        "ro", "mo" -> if (n == 1) "one" else if (n == 0 || m100 in 1..19) "few" else "other"
        "lt" -> if (m10 == 1 && m100 !in 11..19) "one" else if (m10 in 2..9 && m100 !in 11..19) "few" else "other"
        "lv" -> if (m10 == 0 || m100 in 11..19) "zero" else if (m10 == 1 && m100 != 11) "one" else "other"
        "sl" -> if (m100 == 1) "one" else if (m100 == 2) "two" else if (m100 in 3..4) "few" else "other"
        "he", "iw" -> if (n == 1) "one" else if (n == 2) "two" else "other"
        else -> if (n == 1) "one" else "other"
    } }
}
/** The size of the app's window, as Android's Configuration gives it. Kept up to date by the app shell. */
object Screen {
    var widthPt = 0.0; var heightPt = 0.0
    fun configuration(): Configuration {
        val s = UIScreen.mainScreen; var w = widthPt; var h = heightPt
        if (w <= 0) s.bounds.useContents { w = size.width; h = size.height }
        return Configuration().also { it.screenWidthDp = w.toInt(); it.screenHeightDp = h.toInt(); it.smallestScreenWidthDp = minOf(w, h).toInt(); it.orientation = if (w > h) 2 else 1; it.densityDpi = (s.scale * 160).toInt(); it.fontScale = fontScale() }
    }
    private fun fontScale(): Float = (UIFont.preferredFontForTextStyle(UIFontTextStyleBody).pointSize / 17.0).toFloat().coerceIn(0.85f, 1.3f)
    fun metrics(): android.util.DisplayMetrics { val c = configuration(); val d = UIScreen.mainScreen.scale.toFloat(); return android.util.DisplayMetrics().also { it.density = d; it.scaledDensity = d * c.fontScale; it.densityDpi = c.densityDpi; it.widthPixels = (c.screenWidthDp * d).toInt(); it.heightPixels = (c.screenHeightDp * d).toInt() } }
}
object AssetManager { fun open(n: String): InputStream = java.io.FileInputStream(File(AppFiles.root, "assets/$n")); fun list(p: String): Array<String>? = File(AppFiles.root, "assets/$p").list(); class Fd }
/** Words that iOS already has in every language, for Android's own texts. */
internal object SystemText { fun of(id: Int): String = platform.Foundation.NSBundle.bundleForClass(platform.UIKit.UIApplication.`class`()!!).localizedStringForKey(when (id) { android.R.string.cancel -> "Cancel"; android.R.string.ok -> "OK"; else -> "Done" }, null, null) }
