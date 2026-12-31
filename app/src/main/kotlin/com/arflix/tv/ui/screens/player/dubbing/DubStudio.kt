package com.arflix.tv.ui.screens.player.dubbing

import java.io.Closeable

/** Whose voice a line needs, by how the original sounds. */
internal enum class DubVoice { MAN, WOMAN, BOY, GIRL }

/** Who a line is said to, in a language that says it differently to him and to her. */
internal enum class DubListener { MAN, WOMAN }

/** One line of the dub, at its place in the film. */
internal data class DubLine(
    val startUs: Long,
    val endUs: Long,
    val speaker: String,
    val voice: DubVoice,
    /** How it is said, in a few English words. */
    val delivery: String,
    val text: String,
    /** Null when it is said to several people or to nobody, or when that is not known or makes no difference. */
    val listener: DubListener? = null,
)

/** A stretch of the film to write the lines for. */
internal class DubScene(
    /** The film's sound from [soundFromUs] on, 16 kHz mono, little-endian. */
    val sound: ByteArray,
    val soundFromUs: Long,
    /** What comes before this was written already ([before]) and is there to recognise the voices by. */
    val fromUs: Long,
    val before: List<DubLine>,
    /** Everybody heard so far. */
    val cast: List<DubCast.Role>,
    /** For every 32 ms of [sound]: whether somebody speaks. Empty when that is not known. */
    val voices: BooleanArray = BooleanArray(0),
) {
    val untilUs: Long get() = soundFromUs + sound.size * 1_000_000L / (2 * 16_000)
}

/** Why something could not be made. [isFinal]: asking again is of no use. */
internal enum class DubFailure(val isFinal: Boolean) {
    /** The key is wrong or may not use this model. */
    KEY(true),
    /** The account has nothing left to pay with. */
    CREDIT(true),
    /** The key's quota is used up. */
    QUOTA(false),
    /** The model will not write what is said in this scene. Ends a scene, never the whole dub. */
    REFUSED(false),
    /** There is nothing to read out. */
    NO_SUBTITLES(true),
    /** This device cannot make a dub itself. */
    DEVICE(true),
    /** The film overtakes its dub all the time. */
    PACE(true),
    /** Anything another try may solve. */
    CONNECTION(false),
}

/** A subtitle as it is shown. [text]: null while it is being translated. */
internal data class DubCue(val startMs: Long, val endMs: Long, val text: String?)

/** What the local dub needs on this device, and how far its download is. */
internal sealed interface DubModelState {
    data object Absent : DubModelState
    data class Loading(val percent: Int) : DubModelState
    data object Ready : DubModelState
    data object Failed : DubModelState
    data class NoRoom(val neededMb: Int, val freeMb: Int) : DubModelState
}

/** How a [DubStudio] wants to be asked, and how long it may take. */
internal class DubTerms(
    val linesAtOnce: Int = 6,
    val lineTimeoutMs: Long = 5_000L,
    val sceneTimeoutMs: Long = 12_000L,
    /** A scene that has no answer after this long is asked for once more. */
    val repeatAfterMs: Long = 5_000L,
    /** How long the film may wait for its dub. */
    val maxWaitMs: Long = 25_000L,
    /** How long the film may then play on without its dub before that is given up. A service may come back. */
    val longestLateMs: Long = Long.MAX_VALUE,
    /** A line that is written but not spoken yet should be this far ahead of the film. */
    val lineLeadMs: Long = 3_000L,
    /** It never says anything else than it was given. */
    val saysWhatIsWritten: Boolean = false,
    /** Its voices. */
    val actors: Map<DubVoice, List<String>> = GeminiDubStudio.ACTORS,
)

/** Makes the dub in two steps: the lines of a scene are written down, and then each is spoken. */
internal interface DubStudio : Closeable {
    val terms: DubTerms get() = DubTerms()

    interface Writer {
        /** The next line of the scene, in the order they start. */
        fun onLine(line: DubLine)

        /** The scene has no more lines. */
        fun onWritten()

        /** No more lines will come, though the scene may have some. [retryMs]: when to try again, 0 if not told. */
        fun onLost(failure: DubFailure, retryMs: Long)
    }

    /** Answers come from another thread, until the request is closed. */
    fun write(scene: DubScene, writer: Writer): Closeable

    /** Has [actor] say [line]. The answer is 24 kHz mono. */
    fun speak(line: DubLine, actor: String, onSpoken: (ShortArray) -> Unit, onLost: (DubFailure) -> Unit): Closeable

    /** Nothing more will be asked. */
    override fun close() = Unit
}
