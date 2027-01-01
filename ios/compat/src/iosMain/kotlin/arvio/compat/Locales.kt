package arvio.compat
import java.util.Locale
import platform.Foundation.NSLocale
import platform.Foundation.preferredLanguages
/** The languages the user set in iOS, in order. */
fun systemLocales(): List<Locale> = NSLocale.preferredLanguages.map { Locale.forLanguageTag(it as String) }
