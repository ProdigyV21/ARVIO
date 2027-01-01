package arvio.compat.host

import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSData
import platform.Foundation.dataWithBytes
import platform.posix.memcpy

/** Ready-made engines that the app shell brings along (they are C libraries, reached from Swift). Null: that part is off. */
object Hosts { var telegram: TelegramHost? = null; var onnx: OnnxHost? = null; var speech: SpeechHost? = null }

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

internal fun FloatArray.bytes(): NSData = if (isEmpty()) NSData() else usePinned { NSData.dataWithBytes(it.addressOf(0), (size * 4).toULong()) }
internal fun LongArray.bytes(): NSData = if (isEmpty()) NSData() else usePinned { NSData.dataWithBytes(it.addressOf(0), (size * 8).toULong()) }
internal fun NSData.floats(): FloatArray { val n = (length / 4u).toInt(); val a = FloatArray(n); if (n > 0) a.usePinned { memcpy(it.addressOf(0), bytes, (n * 4).toULong()) }; return a }
internal fun NSData.longs(): LongArray { val n = (length / 8u).toInt(); val a = LongArray(n); if (n > 0) a.usePinned { memcpy(it.addressOf(0), bytes, (n * 8).toULong()) }; return a }
