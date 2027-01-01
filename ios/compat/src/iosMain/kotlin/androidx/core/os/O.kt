package androidx.core.os
import java.util.Locale
class LocaleListCompat internal constructor(private val l: List<Locale>) { fun get(i: Int): Locale? = l.getOrNull(i); operator fun invoke(i: Int) = get(i); fun size() = l.size; val isEmpty get() = l.isEmpty(); fun isEmpty() = l.isEmpty(); fun toLanguageTags() = l.joinToString(",") { it.toLanguageTag() }; companion object { fun create(vararg x: Locale) = LocaleListCompat(x.toList()); fun getDefault() = LocaleListCompat(arvio.compat.systemLocales()); fun getEmptyLocaleList() = LocaleListCompat(emptyList()) } }
object ConfigurationCompat { fun getLocales(c: android.content.res.Configuration) = LocaleListCompat((0 until c.locales.size()).map { c.locales.get(it)!! }) }
fun bundleOf(vararg p: Pair<String, Any?>) = android.os.Bundle().apply { for ((k, v) in p) put(k, v) }
