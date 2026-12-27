package com.arflix.tv.data.assistant

/**
 * One row of Settings as the assistant knows it. Names, values and choices are the ones on the
 * screen, in the app's language. A row without [options] can only be opened: logins, keys, playlists
 * and everything else that takes more than picking a value.
 */
data class AssistantSetting(
    val id: String,
    val name: String,
    /** Where to find it, such as "Playback" or "Home › Catalogs". */
    val where: String,
    val about: String,
    val value: String,
    val options: List<String>,
)

/** Settings as they are on this device right now, and the way to change one. */
interface AssistantSettingsSource {
    /** Waits for the values to be read from storage: the first question may come before that. */
    suspend fun rows(): List<AssistantSetting>

    /** Picks [option] for the setting [id]. Returns what puts the old value back, or null when nothing was changed. */
    fun set(id: String, option: String): (() -> Unit)?
}

/** The proposed change's exact choice: the server hands an option back without markup and double spaces. */
internal fun AssistantSetting.optionNamed(name: String): String? =
    options.firstOrNull { it == name } ?: options.firstOrNull { plain(it) == plain(name) }

private fun plain(text: String) = text.replace(Regex("[<>\\p{Cntrl}]"), " ").replace(Regex("\\s+"), " ").trim().lowercase()
