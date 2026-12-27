package com.arflix.tv.data.news

import androidx.datastore.preferences.core.stringPreferencesKey

/** Which stories a profile has opened, newest last, as short marks in one text value. */
object NewsReadStories {
    private const val MAX = 400

    fun key(profileId: String) = stringPreferencesKey("profile_${profileId}_news_read")

    fun markOf(link: String): String = Integer.toHexString(link.hashCode())

    fun decode(raw: String?): Set<String> = raw.orEmpty().split(',').filterTo(LinkedHashSet()) { it.isNotBlank() }

    /** [raw] with [links] added; the oldest marks drop off once there are many. */
    fun add(raw: String?, links: List<String>): String {
        val marks = links.map(::markOf)
        return (decode(raw) - marks.toSet() + marks).toList().takeLast(MAX).joinToString(",")
    }
}
