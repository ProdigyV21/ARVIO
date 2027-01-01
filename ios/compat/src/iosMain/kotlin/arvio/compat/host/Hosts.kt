package arvio.compat.host

import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import android.graphics.Bitmap
import platform.Foundation.NSData
import platform.Foundation.dataWithBytes
import platform.posix.memcpy

/** Ready-made engines that the app shell brings along (they are C libraries, reached from Swift). Null: that part is off. */
object Hosts { var telegram: TelegramHost? = null; var onnx: OnnxHost? = null; var speech: SpeechHost? = null; var frames: FrameHost? = null; var sound: SoundTapHost? = null; var words: WordsHost? = null }

interface TelegramHost { fun create(): Int; fun send(client: Int, request: String); fun receive(seconds: Double): String?; fun execute(request: String): String? }

/** Numbers travel as raw little-endian bytes: floats of 4 bytes or whole numbers of 8. */
class OnnxValue(val name: String, val shape: List<Long>, val whole: Boolean, val data: NSData)
interface OnnxHost { fun open(path: String, threads: Int): OnnxModelHandle? }
interface OnnxModelHandle { val metadata: Map<String, String>; /** Null when it failed; see [error]. */ fun run(inputs: List<OnnxValue>, outputs: List<String>): List<OnnxValue>?; val error: String?; fun close() }

class HeardText(val tokens: List<String>, val times: NSData)
class HeardSound(val name: String, val index: Int, val probability: Float)
interface SpeechHost { fun text(encoder: String, decoder: String, joiner: String, tokens: String, threads: Int): TextHandle?; fun voice(model: String): VoiceHandle?; fun sounds(model: String, labels: String, count: Int): SoundHandle? }
interface TextHandle { fun hear(samples: NSData, rate: Int): HeardText; fun close() }
interface VoiceHandle { fun print(samples: NSData, rate: Int): NSData?; fun close() }
interface SoundHandle { fun hear(samples: NSData, rate: Int, count: Int): List<HeardSound>; fun close() }

/** Writes words in phonetic letters (polyg2p). [directory]: where the word lists are. */
interface WordsHost { fun open(directory: String): WordsHandle? }
interface WordsHandle { fun say(text: String, language: String): String?; fun close() }

/** One picture of a film: red, green, blue and alpha of every dot, one byte each. */
class FilmPicture(val rgba: NSData, val width: Int, val height: Int, val positionMs: Long)
interface FrameHost { fun open(url: String): FrameReader? }
/** Called from one thread at a time; [stop] from any, to end a picture that is being read. */
interface FrameReader { fun picture(positionMs: Long, maxWidth: Int, maxHeight: Int): FilmPicture?; fun stop(); fun close() }

/** Reads the sound (and lines) of a film or channel by itself, ahead of the player. */
interface SoundTapHost { /** [stream]: which stream of the file, or -1 for its best sound. [startUs]: where its clock starts, or -1 to find out. */
    fun open(url: String, headers: Map<String, String>, agent: String?, stream: Int, startUs: Long): SoundReader? }
/** [read]: the next piece, one channel at 16,000 a second; null at the end. */
interface SoundReader { /** Its text subtitles. */ val tracks: List<LineTrack>; fun seek(positionMs: Long); fun read(): SoundPiece?; val failure: String?; fun stop(); fun close() }
/** [lines]: the subtitle lines that came by while this was read. */
class SoundPiece(val samples: NSData, val positionUs: Long, val lines: List<FilmLine>)
class LineTrack(val stream: Int, val language: String?, val title: String?, val codec: String, val forced: Boolean)
class FilmLine(val stream: Int, val startUs: Long, val endUs: Long, val text: String)

internal fun FloatArray.bytes(): NSData = if (isEmpty()) NSData() else usePinned { NSData.dataWithBytes(it.addressOf(0), (size * 4).toULong()) }
internal fun LongArray.bytes(): NSData = if (isEmpty()) NSData() else usePinned { NSData.dataWithBytes(it.addressOf(0), (size * 8).toULong()) }
internal fun NSData.floats(): FloatArray { val n = (length / 4u).toInt(); val a = FloatArray(n); if (n > 0) a.usePinned { memcpy(it.addressOf(0), bytes, (n * 4).toULong()) }; return a }
internal fun NSData.longs(): LongArray { val n = (length / 8u).toInt(); val a = LongArray(n); if (n > 0) a.usePinned { memcpy(it.addressOf(0), bytes, (n * 8).toULong()) }; return a }

fun FilmPicture.bitmap(): Bitmap {
    val b = ByteArray(width * height * 4)
    if (b.isNotEmpty()) b.usePinned { memcpy(it.addressOf(0), rgba.bytes, b.size.toULong()) }
    return Bitmap.fromRgba(b, width, height)
}
fun SoundPiece.samplesOf(): FloatArray = samples.floats()
