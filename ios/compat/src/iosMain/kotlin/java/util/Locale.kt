@file:Suppress("unused")
package java.util

import platform.Foundation.*

class Locale private constructor(private val lang: String, private val reg: String, private val scr: String, private val u: Unit) {
    constructor(language: String, country: String = "", variant: String = "") : this(modern(language.lowercase()), country.uppercase(), "", Unit)
    val language: String get() = when (lang) { "he" -> "he"; else -> lang }
    val country: String get() = reg
    val script: String get() = scr
    val variant: String get() = ""
    internal val ns: NSLocale by lazy { NSLocale(localeIdentifier = (if (lang.isEmpty()) "en_US_POSIX" else listOf(lang, scr, reg).filter { it.isNotEmpty() }.joinToString("_"))) }
    class Symbols(val decimal: String, val group: String, val zero: Char)
    internal val symbols: Symbols by lazy {
        if (lang.isEmpty() || lang == "en") Symbols(".", ",", '0') else {
            val f = NSNumberFormatter().also { it.locale = ns; it.numberStyle = NSNumberFormatterDecimalStyle }
            // Android writes Western digits in %d for most languages; only these use their own.
            val zero = when (lang) { "ar" -> if (reg in setOf("", "EG", "SA", "IQ", "SY", "JO", "KW", "LB", "OM", "QA", "SD", "YE", "BH")) '\u0660' else '0'; "fa" -> '\u06F0'; "bn" -> '\u09E6'; "ne", "mr" -> '\u0966'; "my" -> '\u1040'; else -> '0' }
            Symbols(f.decimalSeparator ?: ".", f.groupingSeparator ?: ",", zero)
        }
    }
    internal val isPlainCase: Boolean get() = lang != "tr" && lang != "az" && lang != "lt"
    internal fun lower(s: String): String = (s as NSString).lowercaseStringWithLocale(ns)
    internal fun upper(s: String): String = (s as NSString).uppercaseStringWithLocale(ns)
    fun toLanguageTag(): String = if (lang.isEmpty()) "und" else listOf(lang, scr, reg).filter { it.isNotEmpty() }.joinToString("-")
    fun getDisplayLanguage(l: Locale): String = if (lang.isEmpty()) "" else l.ns.localizedStringForLanguageCode(lang) ?: lang
    fun getDisplayLanguage(): String = getDisplayLanguage(getDefault())
    fun getDisplayCountry(l: Locale): String = if (reg.isEmpty()) "" else l.ns.localizedStringForCountryCode(reg) ?: reg
    fun getDisplayCountry(): String = getDisplayCountry(getDefault())
    fun getDisplayScript(l: Locale): String = if (scr.isEmpty()) "" else l.ns.localizedStringForScriptCode(scr) ?: scr
    fun getDisplayName(l: Locale): String { val x = listOf(getDisplayScript(l), getDisplayCountry(l)).filter { it.isNotEmpty() }; return getDisplayLanguage(l) + if (x.isEmpty()) "" else x.joinToString(", ", " (", ")") }
    fun getDisplayName(): String = getDisplayName(getDefault())
    val displayLanguage: String get() = getDisplayLanguage()
    val displayCountry: String get() = getDisplayCountry()
    val displayName: String get() = getDisplayName()
    val isO3Language: String get() = ISO3[lang] ?: lang
    val iso3Language: String get() = ISO3[lang] ?: lang
    val isO3Country: String get() = reg
    fun getISO3Language(): String = ISO3[lang] ?: lang
    override fun toString() = listOf(lang, reg).filter { it.isNotEmpty() }.joinToString("_") + if (scr.isEmpty()) "" else "_#$scr"
    override fun equals(other: Any?) = other is Locale && other.lang == lang && other.reg == reg && other.scr == scr
    override fun hashCode() = toString().hashCode()

    class Builder {
        private var l = ""; private var r = ""; private var s = ""
        fun setLanguage(x: String?) = apply { l = x.orEmpty() }
        fun setRegion(x: String?) = apply { r = x.orEmpty() }
        fun setScript(x: String?) = apply { s = x.orEmpty() }
        fun setLanguageTag(x: String) = apply { forLanguageTag(x).let { l = it.lang; r = it.reg; s = it.scr } }
        fun build() = make(l, r, s)
    }

    companion object {
        private fun modern(l: String) = when (l) { "iw" -> "he"; "in" -> "id"; "ji" -> "yi"; else -> l }
        private fun make(l: String, r: String, s: String) = Locale(modern(l.lowercase()), r.uppercase(), s.lowercase().replaceFirstChar { it.uppercaseChar() }, Unit)
        val ROOT = make("", "", "")
        val ENGLISH = make("en", "", "")
        val US = make("en", "US", "")
        val UK = make("en", "GB", "")
        val FRENCH = make("fr", "", "")
        val FRANCE = make("fr", "FR", "")
        val GERMAN = make("de", "", "")
        val GERMANY = make("de", "DE", "")
        val ITALIAN = make("it", "", "")
        val JAPANESE = make("ja", "", "")
        val KOREAN = make("ko", "", "")
        val CHINESE = make("zh", "", "")
        val SIMPLIFIED_CHINESE = make("zh", "CN", "")
        val TRADITIONAL_CHINESE = make("zh", "TW", "")
        private var chosen: Locale? = null
        private val system: Locale by lazy { forLanguageTag((NSLocale.preferredLanguages.firstOrNull() as? String ?: "en-US")).let { if (it.reg.isEmpty()) make(it.lang, NSLocale.currentLocale.countryCode ?: "", it.scr) else it } }
        fun getDefault(): Locale = chosen ?: system
        fun getDefault(c: Category): Locale = getDefault()
        fun setDefault(l: Locale) { chosen = l }
        fun setDefault(c: Category, l: Locale) { chosen = l }
        fun forLanguageTag(tag: String): Locale {
            val p = tag.replace('_', '-').split('-')
            var l = p[0]; var r = ""; var s = ""
            if (l.length !in 2..8 || l == "und") l = ""
            for (x in p.drop(1)) { if (x.length == 1) break; if (x.length == 4 && s.isEmpty() && x.all { it.isLetter() }) s = x else if ((x.length == 2 || (x.length == 3 && x.all { it.isDigit() })) && r.isEmpty()) r = x }
            return make(l, r, s)
        }
        fun getISOLanguages(): Array<String> = NSLocale.ISOLanguageCodes.map { it as String }.filter { it.length == 2 }.toTypedArray()
        fun getISOCountries(): Array<String> = NSLocale.ISOCountryCodes.map { it as String }.filter { it.length == 2 }.toTypedArray()
        val iSOLanguages: Array<String> get() = getISOLanguages()
        val iSOCountries: Array<String> get() = getISOCountries()
        fun getAvailableLocales(): Array<Locale> = NSLocale.availableLocaleIdentifiers.map { forLanguageTag(it as String) }.distinct().toTypedArray()
        val availableLocales: Array<Locale> get() = getAvailableLocales()
        private val ISO3 = ("aa aar,ab abk,af afr,am amh,ar ara,as asm,az aze,ba bak,be bel,bg bul,bn ben,bo bod,br bre,bs bos,ca cat,co cos,cs ces,cy cym,da dan,de deu,dz dzo,el ell,en eng,eo epo,es spa,et est,eu eus,fa fas,fi fin,fj fij,fo fao,fr fra,fy fry,ga gle,gd gla,gl glg,gu guj,ha hau,he heb,hi hin,hr hrv,ht hat,hu hun,hy hye,id ind,ig ibo,is isl,it ita,ja jpn,jv jav,ka kat,kk kaz,km khm,kn kan,ko kor,ku kur,ky kir,la lat,lb ltz,lo lao,lt lit,lv lav,mg mlg,mi mri,mk mkd,ml mal,mn mon,mr mar,ms msa,mt mlt,my mya,nb nob,ne nep,nl nld,nn nno,no nor,ny nya,or ori,pa pan,pl pol,ps pus,pt por,ro ron,ru rus,rw kin,sa san,sd snd,si sin,sk slk,sl slv,sm smo,sn sna,so som,sq sqi,sr srp,st sot,su sun,sv swe,sw swa,ta tam,te tel,tg tgk,th tha,ti tir,tk tuk,tl tgl,tr tur,tt tat,ug uig,uk ukr,ur urd,uz uzb,vi vie,wo wol,xh xho,yi yid,yo yor,zh zho,zu zul")
            .split(',').associate { it.substringBefore(' ') to it.substringAfter(' ') }
    }
    enum class Category { DISPLAY, FORMAT }
}

class Currency(val currencyCode: String) {
    val symbol: String get() = getSymbol(Locale.getDefault())
    fun getSymbol(l: Locale): String = l.ns.displayNameForKey(NSLocaleCurrencySymbol, currencyCode) ?: currencyCode
    companion object { fun getInstance(c: String): Currency { require(c.length == 3); return Currency(c) } }
}
