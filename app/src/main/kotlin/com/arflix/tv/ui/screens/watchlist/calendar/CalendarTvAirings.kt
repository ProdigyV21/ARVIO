package com.arflix.tv.ui.screens.watchlist.calendar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arflix.tv.data.model.CalendarRelease
import com.arflix.tv.data.model.CalendarReleaseKind
import com.arflix.tv.data.model.IptvChannel
import com.arflix.tv.data.model.IptvProgram
import com.arflix.tv.data.model.MediaType
import com.arflix.tv.data.repository.IptvRepository
import com.arflix.tv.data.repository.ProfileManager
import com.arflix.tv.data.repository.SportsPreferencesRepository
import com.arflix.tv.data.repository.SportsSwitchRequest
import com.arflix.tv.ui.screens.tv.live.isAdultGroup
import com.arflix.tv.ui.screens.tv.live.programmeReminder
import com.arflix.tv.ui.screens.tv.live.programmeReminderId
import com.arflix.tv.ui.screens.tv.live.remindedProgrammeIds
import com.arflix.tv.ui.screens.tv.live.withProgrammeReminder
import dagger.hilt.android.lifecycle.HiltViewModel
import java.text.Normalizer
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * One showing of a calendar title in the user's Live TV guide. [channelIds] holds the
 * channel and its copies (HD/SD, other playlists) that show the same programme at the
 * same time, best first, so a reminder can fall back to the next one.
 */
data class CalendarTvAiring(
    val channelIds: List<String>,
    val channelName: String,
    val channelLogo: String?,
    val program: IptvProgram,
    /** The guide names this exact episode (SxxEyy or the episode title). */
    val sameEpisode: Boolean,
) {
    val reminderId: String get() = programmeReminderId(channelIds.first(), program)
    fun isLive(now: Long): Boolean = program.isLive(now)
}

// ── Title matching ─────────────────────────────────────────────────────────

private val diacritics = Regex("\\p{Mn}+")
private val guidePrefix = Regex("^(?:new|premiere|nieuw|neu|live|new episode)\\s*[:\\-–—|]\\s*", RegexOption.IGNORE_CASE)
private val trailingYear = Regex("\\s*\\((?:19|20)\\d{2}\\)\\s*$")
private val episodeWord = Regex("^(?:s\\d{1,2}(?:e\\d{1,3})?|e\\d{1,3}|ep\\d*|episode|season|series|seizoen|staffel|part|pt|\\d{1,4}|new|premiere|finale|special|live)$")

private val innerDot = Regex("(?<=[\\p{L}\\p{N}])\\.(?=[\\p{L}\\p{N}])")

private fun fold(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFD).replace(diacritics, "").lowercase(Locale.ROOT).replace("&", " and ")

/** Words of a title plus, per word, whether punctuation (":", "-", "(") follows it. */
private class TitleWords(val words: List<String>, val separatorAfter: List<Boolean>)

private fun titleWords(text: String): TitleWords {
    val words = ArrayList<String>()
    val separators = ArrayList<Boolean>()
    val current = StringBuilder()
    fun flush() {
        if (current.isNotEmpty()) { words += current.toString(); separators += false; current.clear() }
    }
    val folded = fold(text)
    for ((index, char) in folded.withIndex()) {
        when {
            char.isLetterOrDigit() -> current.append(char)
            // "Grey's" and "S.W.A.T." stay one word.
            char == '\'' || char == '’' -> Unit
            char == '.' && current.isNotEmpty() && folded.getOrNull(index + 1)?.isLetterOrDigit() == true -> Unit
            char.isWhitespace() -> flush()
            else -> { flush(); if (separators.isNotEmpty()) separators[separators.lastIndex] = true }
        }
    }
    flush()
    // A leading article is often dropped or moved ("Office, The").
    if (words.size > 1 && words.first() == "the") return TitleWords(words.drop(1), separators.drop(1))
    if (words.size > 1 && words.last() == "the" && separators.getOrNull(words.lastIndex - 1) == true) {
        return TitleWords(words.dropLast(1), separators.dropLast(1))
    }
    return TitleWords(words, separators)
}

/** Distinct word lists a guide title is compared with: the localized and the original title. */
internal fun calendarShowKeys(titles: List<String?>): List<List<String>> =
    titles.asSequence().filterNotNull().map { it.replace(trailingYear, "") }.filter { it.isNotBlank() }
        .map { titleWords(it).words }
        .filter { it.isNotEmpty() && it.joinToString("").length >= 2 }
        .distinct().toList()

/**
 * True when a guide programme is a showing of the show: the same title, or the title
 * followed by punctuation or an episode marker ("Show: Pilot", "Show S2 E3", "Show (New)").
 * "Show Confidential" or "The Show After Show" are other programmes.
 */
internal fun calendarProgrammeMatches(programmeTitle: String, keys: List<List<String>>): Boolean {
    val programme = titleWords(programmeTitle.replace(guidePrefix, ""))
    if (programme.words.isEmpty()) return false
    return keys.any { key ->
        if (programme.words.size < key.size || programme.words.subList(0, key.size) != key) return@any false
        programme.words.size == key.size || programme.separatorAfter[key.size - 1] ||
            episodeWord.matches(programme.words[key.size])
    }
}

/**
 * SQL LIKE patterns that narrow the guide down before [calendarProgrammeMatches] decides.
 * SQLite folds case for ASCII only, so other letters become "_" (any one character):
 * "Pokémon" finds "Pokemon" and "POKÉMON" alike.
 */
internal fun calendarGuidePatterns(titles: List<String?>): List<String> =
    titles.asSequence().filterNotNull().map { it.replace(trailingYear, "").lowercase(Locale.ROOT).replace("'", "").replace("’", "").replace(innerDot, "") }
        .map { title -> title.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotBlank() } }
        .map { words -> if (words.size > 1 && words.first() == "the") words.drop(1) else words }
        .filter { it.isNotEmpty() }
        .map { words ->
            val usable = words.filter { it.length >= 2 }.take(4).ifEmpty { words.take(1) }
            "%" + usable.joinToString("%") { word -> word.map { if (it.code < 128) it else '_' }.joinToString("") } + "%"
        }
        .distinct().toList()

/** True when the programme text names season [season] episode [episode], or [episodeTitle]. */
internal fun calendarIsSameEpisode(program: IptvProgram, season: Int?, episode: Int?, episodeTitle: String?): Boolean {
    val text = fold(program.title + " " + program.description.orEmpty())
    if (season != null && episode != null) {
        val patterns = listOf(
            Regex("\\bs0*${season}\\s*[ .-]?\\s*e(?:p)?0*${episode}\\b"),
            Regex("\\b0*${season}x0*${episode}\\b"),
            Regex("\\b(?:season|series|seizoen|staffel|saison|temporada)\\s*0*${season}\\W+(?:episode|ep|aflevering|folge|episodio|épisode)\\s*0*${episode}\\b"),
        )
        if (patterns.any { it.containsMatchIn(text) }) return true
    }
    val title = episodeTitle?.let { fold(it).trim() }?.takeIf { it.length >= 4 && !Regex("^(?:episode|aflevering|folge)\\s*\\d+$").matches(it) }
    return title != null && text.contains(title)
}

/**
 * Turns guide rows into showings: one per programme time, with every channel that shows it.
 * This episode first, then showings on the release day, then by start; at most [limit].
 */
internal fun calendarTvAirings(
    release: CalendarRelease,
    rows: List<Pair<IptvChannel, IptvProgram>>,
    now: Long,
    zone: ZoneId,
    limit: Int = 12,
): List<CalendarTvAiring> {
    val keys = calendarShowKeys(listOf(release.media.title, release.media.originalTitle))
    if (keys.isEmpty()) return emptyList()
    val matching = rows.filter { (channel, program) ->
        program.endUtcMillis > now && !isAdultGroup(channel.group, channel.name) && calendarProgrammeMatches(program.title, keys)
    }
    return matching.groupBy { (_, program) -> program.startUtcMillis to fold(program.title).trim() }
        .map { (_, group) ->
            val program = group.first().second
            val channels = group.map { it.first }.distinctBy { it.id }
            CalendarTvAiring(
                channelIds = channels.map { it.id }.take(8),
                channelName = channels.first().name,
                channelLogo = channels.firstNotNullOfOrNull { it.logo?.takeIf(String::isNotBlank) },
                program = program,
                sameEpisode = group.any { calendarIsSameEpisode(it.second, release.seasonNumber, release.episodeNumber, release.episodeTitle) },
            )
        }
        .sortedWith(compareByDescending<CalendarTvAiring> { it.sameEpisode }
            .thenByDescending { java.time.Instant.ofEpochMilli(it.program.startUtcMillis).atZone(zone).toLocalDate() == release.date }
            .thenBy { it.program.startUtcMillis })
        .take(limit)
}

/** Episodes and TV releases from today on: the guide only knows the coming days. */
internal fun CalendarRelease.canAirOnTv(today: LocalDate): Boolean =
    (kind == CalendarReleaseKind.EPISODE || kind == CalendarReleaseKind.TV || media.mediaType == MediaType.TV) &&
        !date.isBefore(today) && !date.isAfter(today.plusDays(CALENDAR_TV_LOOKAHEAD_DAYS))

internal const val CALENDAR_TV_LOOKAHEAD_DAYS = 14L

// ── ViewModel ──────────────────────────────────────────────────────────────

/**
 * Looks up calendar releases in the Live TV guide on this device (issue #1207) and sets
 * reminders that switch Live TV to the channel at air time. Reminders are the same ones
 * the guide sets, so the guide shows their bell too.
 */
@HiltViewModel
class CalendarTvViewModel @Inject constructor(
    private val iptvRepository: IptvRepository,
    private val sportsPreferences: SportsPreferencesRepository,
    private val profileManager: ProfileManager,
) : ViewModel() {
    private val _airings = MutableStateFlow<Map<String, List<CalendarTvAiring>>>(emptyMap())
    /** Release id -> its showings. A release that was looked up and not found maps to an empty list. */
    val airings: StateFlow<Map<String, List<CalendarTvAiring>>> = _airings.asStateFlow()

    val remindedIds: StateFlow<Set<String>> = sportsPreferences.reminders.map { it.remindedProgrammeIds() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    private val lookupLock = Mutex()
    private var lookedUpAt = 0L
    private var profileId: String? = null

    @OptIn(ExperimentalCoroutinesApi::class)
    private val guideDispatcher = Dispatchers.IO.limitedParallelism(1)

    /** Finds the showings of [releases] that were not looked up yet. Cheap to call on every day change. */
    fun lookup(releases: List<CalendarRelease>) {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        viewModelScope.launch(guideDispatcher) {
            lookupLock.withLock {
                val now = System.currentTimeMillis()
                val profile = runCatching { profileManager.getProfileIdSync() }.getOrNull()
                // The guide refreshes in the background; look again after a while, and per profile.
                if (now - lookedUpAt > LOOKUP_TTL_MS || profile != profileId) {
                    _airings.value = emptyMap()
                    lookedUpAt = now
                    profileId = profile
                }
                val pending = releases.filter { it.id !in _airings.value && it.canAirOnTv(today) }
                if (pending.isEmpty()) return@withLock
                if (runCatching { profileManager.getActiveProfile()?.isKidsProfile == true }.getOrDefault(false)) {
                    _airings.update { map -> map + pending.associate { it.id to emptyList() } }
                    return@withLock
                }
                val zoneNow = now - 3 * 60 * 60_000L
                val until = now + (CALENDAR_TV_LOOKAHEAD_DAYS + 1) * 24 * 60 * 60_000L
                // One query per show, so a common title cannot crowd the others out of the row limit.
                val rowsByShow = pending.groupBy { it.media.mediaType to it.media.id }.mapValues { (_, group) ->
                    val patterns = calendarGuidePatterns(listOf(group.first().media.title, group.first().media.originalTitle))
                    try {
                        iptvRepository.findCachedGuideProgramsByTitle(patterns, zoneNow, until)
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        System.err.println("[CalendarTV] guide lookup failed: ${error.message}")
                        emptyList()
                    }
                }
                val rows = rowsByShow.values.flatten()
                val found = pending.associate { release -> release.id to calendarTvAirings(release, rowsByShow[release.media.mediaType to release.media.id].orEmpty(), now, zone) }
                System.err.println("[CalendarTV] looked up ${pending.size} releases, ${rows.size} guide rows, " +
                    "${found.count { it.value.isNotEmpty() }} on TV")
                _airings.update { it + found }
            }
        }
    }

    fun toggleReminder(release: CalendarRelease, airing: CalendarTvAiring) {
        val reminder = programmeReminder(airing.channelIds, airing.program)?.copy(title = reminderTitle(release, airing))
            ?: return
        val on = airing.reminderId !in remindedIds.value
        viewModelScope.launch { sportsPreferences.updateReminders { it.withProgrammeReminder(reminder, on) } }
    }

    /** Asks Live TV to play the showing's channel; the caller then opens Live TV. */
    fun watch(release: CalendarRelease, airing: CalendarTvAiring) {
        sportsPreferences.requestSwitch(SportsSwitchRequest(airing.reminderId, reminderTitle(release, airing), airing.channelIds))
    }

    private fun reminderTitle(release: CalendarRelease, airing: CalendarTvAiring): String {
        val episode = if (release.seasonNumber != null && release.episodeNumber != null) {
            String.format(Locale.ROOT, " · S%02d E%02d", release.seasonNumber, release.episodeNumber)
        } else ""
        return release.media.title.ifBlank { airing.program.title } + episode
    }

    private companion object {
        const val LOOKUP_TTL_MS = 10 * 60_000L
    }
}
