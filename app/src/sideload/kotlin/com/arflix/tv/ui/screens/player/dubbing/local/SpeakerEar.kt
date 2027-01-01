package com.arflix.tv.ui.screens.player.dubbing.local

import com.arflix.tv.ui.screens.player.dubbing.DubAudioStore
import com.arflix.tv.ui.screens.player.dubbing.DubScene
import com.arflix.tv.ui.screens.player.dubbing.DubVoice
import com.arflix.tv.ui.screens.player.dubbing.ScriptLine
import com.arflix.tv.ui.screens.player.dubbing.SubtitleScript
import kotlin.math.abs
import kotlin.math.sqrt

/** Who speaks: somebody heard before or somebody new. */
internal class Person(val name: String) {
    var voice = DubVoice.MAN
        private set
    private var isVoiceKnown = false
    /** How the voice sounds, summed over what was heard of it. */
    private var print: FloatArray? = null
    private val pitches = ArrayList<Float>()
    /** Above 0 for a man, below for a woman: the sum of all that says so. */
    var manliness = 0f
        private set
    private var seconds = 0f

    val pitch: Float? get() = if (pitches.size < FEWEST_PITCHES) null else pitches.sorted()[pitches.size / 2]

    fun likeness(other: FloatArray): Float = print?.let { cosine(it, other) } ?: 0f

    fun add(new: SpeakerEar.Sound) {
        new.print?.let { heard ->
            val sum = print ?: FloatArray(heard.size)
            for (i in heard.indices) sum[i] += heard[i] * new.seconds
            print = sum
        }
        if (pitches.size < MOST_PITCHES) pitches += new.pitches
        manliness += new.manliness
        seconds += minOf(new.seconds, SpeakerEar.LONG)
        val pitch = pitch
        if (pitch == null && manliness == 0f) return
        // A change of voice in the middle of a talk is worse than one that does not fit perfectly.
        val byPitch = pitch?.let { SpeakerEar.voiceOf(it, before = voice.takeIf { isVoiceKnown }, isShort = pitches.size < SHORT_PITCHES) }
        voice = when {
            manliness == 0f -> byPitch ?: voice
            // A man may be as high as a child too, while he shouts.
            byPitch == DubVoice.GIRL && manliness <= seconds -> DubVoice.GIRL
            manliness > 0f -> DubVoice.MAN
            else -> DubVoice.WOMAN
        }
        isVoiceKnown = true
    }

    companion object {
        private const val FEWEST_PITCHES = 10
        /** Below this, a voice may only have been high for a question. */
        private const val SHORT_PITCHES = 60
        /** A minute and a half of voice. */
        private const val MOST_PITCHES = 4_500

        fun cosine(a: FloatArray, b: FloatArray): Float {
            var product = 0f
            var aa = 0f
            var bb = 0f
            for (i in a.indices) {
                product += a[i] * b[i]
                aa += a[i] * a[i]
                bb += b[i] * b[i]
            }
            return if (aa == 0f || bb == 0f) 0f else product / sqrt(aa * bb)
        }
    }
}

/**
 * Tells the people in the film apart by their voices, so that each has one voice in the dub.
 * [manOrWoman]: above 0 for a man and below 0 for a woman, the further the surer. From 16 kHz sound.
 * [fingerprint]: numbers that are alike for two pieces of the same voice, from the same sound.
 */
internal class SpeakerEar(
    private val manOrWoman: (FloatArray) -> Float? = { null },
    private val fingerprint: (FloatArray) -> FloatArray?,
) {
    /** What was heard of one line. [manliness]: how sure it is that a man says it, or a woman when it is below 0. */
    class Sound(val seconds: Float, val pitches: List<Float>, val print: FloatArray?, val manliness: Float)

    private val people = ArrayList<Person>()
    private var last: Person? = null
    private var beforeLast: Person? = null
    private var lastText = ""

    /** Who says [line] in [scene]. */
    fun whoSays(line: ScriptLine, scene: DubScene): Person {
        val sound = listen(line, scene)
        val pitch = sound.pitches.takeIf { it.size >= FEWEST_PITCHES }?.let { it.sorted()[it.size / 2] }
        fun likeness(person: Person) = sound.print?.let(person::likeness) ?: 0f
        val possible = people.filter { person ->
            val isOther = person.manliness * sound.manliness < 0 && minOf(abs(person.manliness), abs(sound.manliness)) >= CLEARLY
            val isNear = pitch == null || person.pitch.let { it == null || pitch / it in 1 / MOST_CHANGE..MOST_CHANGE }
            (isNear && !isOther) || likeness(person) >= SURELY
        }
        val nearest = if (sound.print == null) null else possible.maxByOrNull(::likeness)
        val likeness = nearest?.let(::likeness) ?: 0f
        val known = when {
            nearest != null && likeness >= SAME -> nearest
            sound.print != null && sound.seconds >= ENOUGH_FOR_NEW -> null
            // Too little to go by. A dash says it is not whoever spoke just now.
            line.isNewTurn -> listOfNotNull(beforeLast, nearest).firstOrNull { it !== last && it in possible }
            nearest != null && likeness >= PERHAPS -> nearest
            // One of the two who are talking. After a whole sentence, a word or two are most often the answer to it.
            else -> listOfNotNull(last, beforeLast).maxByOrNull { person ->
                val fits = if (person.manliness > 0) sound.manliness else -sound.manliness
                val answers = if (person !== last && SubtitleScript.endsSentence(lastText)) ANSWER else 0f
                likeness(person) * LIKENESS + fits + answers
            }
        }
        val person = known ?: Person("${people.size + 1}").also(people::add)
        // A guess says nothing about how somebody sounds.
        if (known == null || likeness >= SAME) person.add(sound)
        if (person !== last) {
            beforeLast = last
            last = person
        }
        lastText = line.text
        onHeard(
            "${line.startUs / 1_000}ms %.1fs pitch %.0f man %.1f like %s %.2f: %s %s"
                .format(sound.seconds, pitch ?: 0f, sound.manliness, nearest?.name, likeness, person.name, person.voice),
        )
        return person
    }

    /** For the log. */
    var onHeard: (String) -> Unit = {}

    private fun listen(line: ScriptLine, scene: DubScene): Sound {
        val first = ((line.startUs - scene.soundFromUs) / DubAudioStore.FRAME_US).toInt().coerceAtLeast(0)
        val until = ((line.endUs - scene.soundFromUs) / DubAudioStore.FRAME_US).toInt().coerceAtMost(scene.sound.size / DubAudioStore.FRAME_BYTES)
        val frames = (first until until).filter { scene.voices.isEmpty() || scene.voices.getOrElse(it) { false } }
        val samples = FloatArray(frames.size * DubAudioStore.FRAME_SAMPLES)
        for ((index, frame) in frames.withIndex()) {
            for (i in 0 until DubAudioStore.FRAME_SAMPLES) {
                val at = frame * DubAudioStore.FRAME_BYTES + i * 2
                val value = (scene.sound[at + 1].toInt() shl 8) or (scene.sound[at].toInt() and 0xFF)
                samples[index * DubAudioStore.FRAME_SAMPLES + i] = value / 32_768f
            }
        }
        val seconds = samples.size / RATE.toFloat()
        val isEnough = seconds >= ENOUGH_FOR_PRINT
        val print = if (isEnough) fingerprint(samples)?.let(::normalized) else null
        val heard = (if (isEnough) manOrWoman(samples) else null) ?: 0f
        val said = when (HebrewSpeaker.isMan(line.text)) {
            true -> HE_SAYS
            false -> -SHE_SAYS
            null -> 0f
        }
        return Sound(seconds, pitchesOf(samples), print, heard.coerceIn(-MOST_SURE, MOST_SURE) * minOf(seconds, LONG) + said)
    }

    private fun normalized(print: FloatArray): FloatArray {
        val length = sqrt(print.sumOf { (it * it).toDouble() }).toFloat()
        return if (length == 0f) print else FloatArray(print.size) { print[it] / length }
    }

    companion object {
        private const val RATE = 16_000
        private const val FEWEST_PITCHES = 8
        /**
         * Likeness of a line to what was heard of somebody. Measured in a film: the same voice has 0.4 to 0.9,
         * and 0.2 to 0.5 in lines below a second; another voice hardly ever has more than 0.2.
         */
        private const val SAME = 0.25f
        private const val SURELY = 0.5f
        private const val PERHAPS = 0.1f
        private const val ENOUGH_FOR_PRINT = 0.3f
        private const val ENOUGH_FOR_NEW = 0.8f
        /** One voice hardly goes further from where it usually is. */
        private const val MOST_CHANGE = 1.6f

        /** [Sound.manliness] is what the model says of the voice, for each second of it up to [LONG]. */
        private const val MOST_SURE = 6f
        const val LONG = 3f
        /** So much it takes, of a line and of somebody, to say that they are not the same. */
        private const val CLEARLY = 2f
        /** Translations have a man speak where the translator did not know who does. */
        private const val HE_SAYS = 2f
        private const val SHE_SAYS = 6f
        /** What counts how much for a word or two. */
        private const val LIKENESS = 10f
        private const val ANSWER = 1f

        private const val WOMAN = 165f
        private const val CHILD = 300f
        /** So much beyond the limit, in Hz, it takes to change what somebody was taken for [before]. */
        private const val DOUBT = 20f
        private const val SURPRISE = 80f

        /**
         * A man's voice is about an octave below a woman's. [isShort]: only a moment of it was heard, and a man
         * who raises his voice comes close to hers.
         */
        fun voiceOf(pitch: Float, before: DubVoice? = null, isShort: Boolean = false): DubVoice {
            val woman = when (before) {
                DubVoice.MAN -> WOMAN + DOUBT
                null -> if (isShort) WOMAN + DOUBT else WOMAN
                else -> WOMAN - DOUBT
            }
            val child = when {
                before == DubVoice.GIRL -> CHILD - DOUBT
                // Many a woman's voice goes as high in a short question.
                isShort -> CHILD + SURPRISE
                before == null -> CHILD
                else -> CHILD + DOUBT
            }
            return when {
                pitch < woman -> DubVoice.MAN
                pitch < child -> DubVoice.WOMAN
                else -> DubVoice.GIRL
            }
        }

        private const val WINDOW = 640 // 40 ms
        private const val STEP = 320
        private const val SHORTEST_WAVE = RATE / 450
        private const val LONGEST_WAVE = RATE / 70
        private const val CLEAR = 0.6f
        private const val QUIET = 0.004f

        /** The pitch in Hz every 20 ms, where there is a clear one. */
        fun pitchesOf(samples: FloatArray): List<Float> {
            val pitches = ArrayList<Float>()
            val match = FloatArray(LONGEST_WAVE + 1)
            var start = 0
            while (start + WINDOW + LONGEST_WAVE <= samples.size) {
                var own = 0f
                for (i in start until start + WINDOW) own += samples[i] * samples[i]
                if (own > QUIET * QUIET * WINDOW) {
                    var best = 0f
                    for (wave in SHORTEST_WAVE..LONGEST_WAVE) {
                        var product = 0f
                        var other = 0f
                        for (i in start until start + WINDOW) {
                            product += samples[i] * samples[i + wave]
                            other += samples[i + wave] * samples[i + wave]
                        }
                        match[wave] = if (other == 0f) 0f else product / sqrt(own * other)
                        best = maxOf(best, match[wave])
                    }
                    // Two waves are as much alike as one: the shortest that matches about as well is the real one.
                    val wave = (SHORTEST_WAVE + 1 until LONGEST_WAVE).firstOrNull {
                        match[it] >= best * 0.9f && match[it] >= match[it - 1] && match[it] >= match[it + 1]
                    }
                    if (best > CLEAR && wave != null) pitches += RATE.toFloat() / wave
                }
                start += STEP
            }
            return pitches
        }
    }
}
