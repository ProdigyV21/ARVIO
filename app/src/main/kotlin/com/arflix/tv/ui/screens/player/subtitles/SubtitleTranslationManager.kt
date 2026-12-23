package com.arflix.tv.ui.screens.player.subtitles

import com.arflix.tv.ui.screens.player.subtitles.ai.PremiumAiError
import com.arflix.tv.ui.screens.player.subtitles.ai.PremiumAiSubtitles
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException

class SubtitleTranslationManager(
    private var service: SubtitleTranslationService,
    internal var targetLanguage: String,
    private val scope: CoroutineScope
) {
    companion object {
        const val MOCK_MODE = false
        // Groq free tier: 30 RPM. Subtitles change every 2-4s naturally (~15-20 RPM).
        // No artificial rate limit needed — just don't fire concurrent requests.
        // If we get a 429, we back off 5s.
        private const val BATCH_WINDOW_MS = 150L  // wait up to 150ms for more items to batch
    }

    var isEnabled: Boolean = false
    var removeHearingImpaired: Boolean = true
    @Volatile var removeSubtitleHearingImpaired: Boolean = false

    // ── Bilingual subtitles ─────────────────────────────────────────────────

    /** Cue bus the renderer publishes primary/secondary lines to; the overlay draws them. */
    val bilingualBus = com.arflix.tv.ui.screens.player.subtitles.bilingual.BilingualCueBus()

    /** How the two languages are shown (original only / translation only / both / off). */
    var displayMode: com.arflix.tv.ui.screens.player.subtitles.bilingual.BilingualDisplayMode =
        com.arflix.tv.ui.screens.player.subtitles.bilingual.BilingualDisplayMode.BILINGUAL

    /** Where the second language comes from while the bilingual layer is active. */
    enum class BilingualSource { AI_TRANSLATION, EMBEDDED_TRACK }

    var bilingualSource: BilingualSource = BilingualSource.AI_TRANSLATION
        set(value) {
            if (field !== value) bilingualBus.resetSecondary()
            field = value
        }

    /** Path A's secondary-line provider (null = primary only). */
    var secondarySource: com.arflix.tv.ui.screens.player.subtitles.bilingual.DualTrackSecondarySource? = null
        set(value) {
            if (field !== value) bilingualBus.resetSecondary()
            field = value
        }

    /** Short user-facing notice about the smart bilingual mode (shown briefly by the overlay). */
    val bilingualNotice =
        kotlinx.coroutines.flow.MutableStateFlow<com.arflix.tv.ui.screens.player.subtitles.bilingual.BilingualNotice?>(null)

    var onSecondaryLookup:
        ((com.arflix.tv.ui.screens.player.subtitles.bilingual.DualTrackSecondarySource.Lookup) -> Unit)? = null

    /** True only while smart bilingual mode owns the subtitle layer (isolates displayMode from regular AI). */
    @Volatile var bilingualActive: Boolean = false
        set(value) {
            if (field && !value) bilingualBus.clear()
            field = value
        }

    /** Translation requests are made only when enabled, path B is selected, and bilingual mode needs translation. */
    val translationNeeded: Boolean
        get() = isEnabled &&
            bilingualSource == BilingualSource.AI_TRANSLATION &&
            (!bilingualActive || displayMode.needsTranslation)

    var onTranslatingChanged: ((Boolean) -> Unit)? = null
    var onBatchResult: ((success: Boolean, error: String?) -> Unit)? = null
    /**
     * Fired when translation is active but the cues carry no extractable text — i.e. the chosen
     * AI source is an image track (PGS/VOBSUB). Metadata alone can't be trusted to catch this
     * (containers report null/generic MIME), so this is the runtime backstop that stops AI from
     * silently rendering the untranslated source language.
     */
    var onUntranslatableSource: (() -> Unit)? = null

    val translatedCount: Int get() = cache.size

    @Volatile var isTranslating: Boolean = false
        private set

    private val cache = ConcurrentHashMap<String, String>()
    // Tracks texts currently queued but not yet translated, to avoid double-queuing the same text
    // from both the real-time path and preTranslateWindow racing on the same cue.
    private val inFlight = ConcurrentHashMap<String, CompletableDeferred<String>>()
    private val pendingCount = AtomicInteger(0)
    private var hideTranslatingJob: Job? = null
    /** ARVIO Premium said no and that answer stands for a while: lines pass through untranslated. */
    @Volatile private var premiumRefused = false

    private data class PendingItem(val text: String, val deferred: CompletableDeferred<String>)
    private val queue = Channel<PendingItem>(Channel.UNLIMITED)

    init {
        if (!MOCK_MODE) {
            scope.launch { processBatches() }
        }
    }

    fun updateService(
        apiKey: String,
        model: SubtitleAiModel,
        customConfigProvider: () -> com.arflix.tv.ui.screens.player.subtitles.ai.CustomAiConfig? = { null },
        premiumProvider: () -> com.arflix.tv.ui.screens.player.subtitles.ai.PremiumAi? = { null },
    ) {
        service = SubtitleTranslationService(
            apiKeyProvider = { apiKey },
            modelProvider = { model },
            customConfigProvider = customConfigProvider,
            premiumProvider = premiumProvider,
        )
    }

    private fun reportBatch(result: TranslationResult) {
        premiumRefused = !result.success && PremiumAiSubtitles.isRemembered(PremiumAiError.of(result.errorMessage))
        if (premiumRefused && isTranslating) {
            isTranslating = false
            onTranslatingChanged?.invoke(false)
        }
        onBatchResult?.invoke(result.success, result.errorMessage.takeUnless { result.success })
    }

    private suspend fun processBatches() {
        val batch = mutableListOf<PendingItem>()
        while (true) {
            // Block until the first item is available
            val first = queue.receive()
            batch.add(first)

            // Collect any additional items that arrive within BATCH_WINDOW_MS.
            // This handles burst cache misses (e.g., right after a seek) efficiently.
            val deadline = System.currentTimeMillis() + BATCH_WINDOW_MS
            while (batch.size < 40) {
                val remaining = deadline - System.currentTimeMillis()
                if (remaining <= 0L) break
                val next = withTimeoutOrNull(remaining) { queue.receive() } ?: break
                batch.add(next)
            }

            val texts = batch.map { it.text }
            val result = try {
                service.translateBatch(texts, targetLanguage)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                TranslationResult(
                    lines = emptyList(),
                    success = false,
                    errorMessage = e.message ?: "Translation error"
                )
            }
            if (!result.success) {
                reportBatch(result)
                // On error: complete deferreds with original text so the caller doesn't hang,
                // but do NOT cache — the next render will retry rather than permanently show English.
                batch.forEachIndexed { i, item ->
                    inFlight.remove(item.text)
                    item.deferred.complete(item.text)
                }
                batch.clear()
                // Lines stay hidden while they wait here. A remembered refusal costs no request, so
                // there is nothing to back off from and the original lines must keep coming.
                if (!premiumRefused) delay(5_000L)
                continue
            }
            reportBatch(result)
            batch.forEachIndexed { i, item ->
                val translated = result.lines.getOrElse(i) { item.text }
                cache[item.text] = translated
                inFlight.remove(item.text)
                item.deferred.complete(translated)
            }
            batch.clear()
        }
    }

    fun getCached(text: String): String? = cache[text]

    /**
     * Like [translate] but reports whether the line really was translated. A cue already on screen
     * uses it to attach the second line only when a real translation arrived, so a failed request
     * never replaces the original text with a duplicate.
     */
    suspend fun translateDetailed(text: String): Pair<String, Boolean> {
        if (!translationNeeded) return text to false
        return try {
            translate(text) to true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            text to false
        }
    }

    fun isInFlight(text: String): Boolean = inFlight.containsKey(text)

    suspend fun translate(text: String): String {
        if (!translationNeeded) return text
        cache[text]?.let { return it }
        // If the same text is already queued (e.g. preTranslateWindow raced us), join it.
        inFlight[text]?.let { return it.await() }

        val deferred = CompletableDeferred<String>()
        inFlight[text] = deferred
        val depth = pendingCount.getAndIncrement()
        if (depth == 0 && !premiumRefused) {
            isTranslating = true
            onTranslatingChanged?.invoke(true)
        }
        queue.send(PendingItem(text, deferred))
        return try {
            deferred.await()
        } finally {
            if (pendingCount.decrementAndGet() == 0) {
                hideTranslatingJob?.cancel()
                hideTranslatingJob = scope.launch {
                    delay(1500)
                    if (pendingCount.get() == 0) {
                        isTranslating = false
                        onTranslatingChanged?.invoke(false)
                    }
                }
            }
        }
    }

    fun reset() {
        cache.clear()
        inFlight.clear()
        bilingualBus.clear()
        if (pendingCount.get() == 0) {
            isTranslating = false
            onTranslatingChanged?.invoke(false)
        }
    }

    suspend fun preTranslateWindow(texts: List<String>) {
        // The lookahead triggers fire whenever a text track renders cues — including tracks
        // selected under the hood by "find best match" with AI translation off. Never spend
        // API requests unless translation is actually active.
        if (!translationNeeded) return
        val uncached = texts.filter { !cache.containsKey(it) && !inFlight.containsKey(it) }
        if (uncached.isEmpty()) return
        uncached.chunked(40).forEach { chunk ->
            // Register the chunk as in flight so a cue reaching the screen meanwhile joins this
            // request instead of the real-time queue sending the same line again.
            val owned = chunk.mapNotNull { text ->
                val deferred = CompletableDeferred<String>()
                if (inFlight.putIfAbsent(text, deferred) == null) text to deferred else null
            }.toMap()
            var first: TranslationResult? = null
            try {
                val r = service.translateBatch(chunk, targetLanguage)
                first = r
                reportBatch(r)
                if (r.success) {
                    chunk.forEachIndexed { i, text ->
                        cache[text] = r.lines.getOrElse(i) { text }
                    }
                }
            } finally {
                // Waiters get the first-pass translation, or on failure/cancellation the original
                // text (not cached, so the next render tries again), exactly like processBatches.
                owned.forEach { (text, deferred) ->
                    inFlight.remove(text, deferred)
                    deferred.complete(cache[text] ?: text)
                }
            }
            val firstPass = first?.takeIf { it.success } ?: run {
                delay(5_000L)
                return
            }
            // The repair request runs only after every waiter has its line, so it never delays a
            // cue on screen (after play or seek, the first cue is in this chunk). A cue already
            // shown keeps the first version; later renders of that line get the repaired one.
            val repaired = try {
                service.repairSuspectLines(chunk, firstPass, targetLanguage)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                firstPass
            }
            if (repaired !== firstPass) {
                chunk.forEachIndexed { i, text ->
                    val line = repaired.lines.getOrNull(i) ?: return@forEachIndexed
                    if (line != firstPass.lines.getOrNull(i)) cache[text] = line
                }
            }
        }
    }
}
