package arvio.compat
import java.util.Locale
/** The languages the user set in iOS, in order. */
fun systemLocales(): List<Locale> = platform.Foundation.NSLocale.preferredLanguages.map { Locale.forLanguageTag(it as String) }
