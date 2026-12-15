package com.arflix.tv.data.repository

import java.util.Locale

/**
 * A free public TV guide for add-on channels.
 *
 * Add-ons such as 24/7 channel add-ons bring channels but no programme guide. The user's
 * own XMLTV guides may match them by name; when none does, a public per-country XMLTV
 * file fills the guide. The country comes from the channel's name or group
 * ("NL| NPO 1 HD", "UK: BBC One", group "Netherlands"), else from the device's country.
 * Only the countries with the most add-on channels are fetched, to keep downloads small
 * on TV boxes.
 */
internal object AddonGuideRegions {
    const val MAX_GUIDES = 3
    private const val BASE_URL = "https://epgshare01.online/epgshare01/epg_ripper_"

    /** Guide file key per two- or three-letter prefix used in channel names. */
    private val codeGuides: Map<String, String> = mapOf(
        "NL" to "NL1", "BE" to "BE2", "VL" to "BE2", "UK" to "UK1", "GB" to "UK1", "US" to "US2",
        "USA" to "US2", "CA" to "CA2", "DE" to "DE1", "GER" to "DE1", "FR" to "FR1", "ES" to "ES1",
        "IT" to "IT1", "PT" to "PT1", "PL" to "PL1", "TR" to "TR1", "IE" to "IE1", "AU" to "AU1",
        "NZ" to "NZ1", "IN" to "IN1", "ZA" to "ZA1", "AR" to "AE1", "AE" to "AE1", "ARB" to "AE1",
        "AT" to "AT1", "CH" to "CH1", "DK" to "DK1", "SE" to "SE1", "NO" to "NO1", "FI" to "FI1",
        "GR" to "GR1", "RO" to "RO1", "HU" to "HU1", "CZ" to "CZ1", "SK" to "SK1", "HR" to "HR1",
        "RS" to "RS1", "BA" to "BA1", "AL" to "AL1", "BG" to "BG1", "BR" to "BR1", "MX" to "MX1",
        "CL" to "CL1", "CO" to "CO1", "PE" to "PE1", "LU" to "LU1", "LT" to "LT1", "LV" to "LV1",
        "MT" to "MT1", "CY" to "CY1", "UA" to "UA1", "IL" to "IL1", "JP" to "JP1", "KR" to "KR1",
        "HK" to "HK1", "SG" to "SG1", "MY" to "MY1", "PH" to "PH2", "ID" to "ID1", "VN" to "VN1",
        "KE" to "KE1", "NG" to "NG1", "EXYU" to "RS1", "YU" to "RS1",
    )

    /** Device country (ISO 3166) to guide file; "AR" here is Argentina, not Arabic. */
    private val isoGuides: Map<String, String> = codeGuides + mapOf(
        "AR" to "AR1", "SA" to "AE1", "QA" to "AE1", "KW" to "AE1", "EG" to "AE1",
    )

    /** Country words in group names, lowercase. */
    private val wordGuides: List<Pair<Regex, String>> = listOf(
        "netherlands|nederland|holland|dutch" to "NL1",
        "belgi[eëu]m?|vlaanderen|flemish|vlaams" to "BE2",
        "united kingdom|england|british|scotland" to "UK1",
        "united states|usa|america" to "US2",
        "canada|canadian" to "CA2",
        "germany|deutschland|german|deutsch" to "DE1",
        "france|french|français" to "FR1",
        "spain|españa|espana|spanish" to "ES1",
        "italy|italia|italian" to "IT1",
        "portugal|portuguese" to "PT1",
        "poland|polska|polish" to "PL1",
        "turkey|türkiye|turkiye|turkish|türk" to "TR1",
        "ireland|irish" to "IE1",
        "australia|australian" to "AU1",
        "new zealand" to "NZ1",
        "india|hindi" to "IN1",
        "south africa" to "ZA1",
        "arabic|arab" to "AE1",
        "austria|österreich" to "AT1",
        "switzerland|schweiz|suisse" to "CH1",
        "denmark|danish|danmark" to "DK1",
        "sweden|swedish|sverige" to "SE1",
        "norway|norwegian|norge" to "NO1",
        "finland|finnish|suomi" to "FI1",
        "greece|greek" to "GR1",
        "romania|romanian" to "RO1",
        "hungary|hungarian" to "HU1",
        "czech" to "CZ1",
        "slovakia|slovak" to "SK1",
        "croatia|hrvatska" to "HR1",
        "serbia|srbija|ex-?yu" to "RS1",
        "bosnia" to "BA1",
        "albania|shqip" to "AL1",
        "bulgaria" to "BG1",
        "brazil|brasil" to "BR1",
        "mexico|méxico" to "MX1",
        "argentina" to "AR1",
        "ukraine" to "UA1",
        "israel" to "IL1",
        "japan" to "JP1",
        "korea" to "KR1",
    ).map { (words, guide) -> Regex("(^|[^\\p{L}])($words)([^\\p{L}]|$)") to guide }

    // "NL| NPO 1", "UK: BBC One", "[DE] ZDF", "NL┃ RTL 4", "NL - SBS6"
    private val codePrefix = Regex("^\\s*[\\[(]?([A-Za-z]{2,4})[\\])]?\\s*(?:[|:┃│｜]|\\s-\\s|[\\])]\\s)")

    fun url(guide: String): String = "$BASE_URL$guide.xml.gz"

    fun isAddonGuideUrl(url: String): Boolean = url.startsWith(BASE_URL)

    /** The device country's guide, if there is one. */
    fun deviceGuide(locale: Locale = Locale.getDefault()): String? =
        locale.country.uppercase(Locale.ROOT).takeIf { it.isNotBlank() }?.let { isoGuides[it] }

    private fun fromCodePrefix(text: String): String? =
        codePrefix.find(text)?.groupValues?.get(1)?.uppercase(Locale.ROOT)?.let { codeGuides[it] }

    private fun fromWords(text: String): String? {
        val lower = text.lowercase(Locale.ROOT)
        return wordGuides.firstOrNull { (regex, _) -> regex.containsMatchIn(lower) }?.second
    }

    /** The guide file for one channel, or [fallback] when nothing in it names a country. */
    fun guideFor(name: String, group: String, fallback: String?): String? =
        fromCodePrefix(name) ?: fromCodePrefix(group) ?: fromWords(group) ?: fallback

    /** The guide files worth fetching: the [MAX_GUIDES] with the most channels, the device's first. */
    fun guidesFor(channels: Sequence<Pair<String, String>>, fallback: String?): List<String> {
        val counts = HashMap<String, Int>()
        channels.forEach { (name, group) ->
            guideFor(name, group, fallback)?.let { counts[it] = (counts[it] ?: 0) + 1 }
        }
        return counts.entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.key == fallback }.thenByDescending { it.value })
            .take(MAX_GUIDES)
            .map { it.key }
    }
}
