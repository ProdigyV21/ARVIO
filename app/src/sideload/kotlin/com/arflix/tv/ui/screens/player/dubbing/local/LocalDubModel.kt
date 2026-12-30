package com.arflix.tv.ui.screens.player.dubbing.local

import android.content.Context
import com.arflix.tv.ui.screens.player.dubbing.DubLog
import com.arflix.tv.ui.screens.player.dubbing.DubModelState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * The files of the local dub, about 550 MB, kept in app storage. They are downloaded the first time
 * they are needed, as those of the audio sync are. What was downloaded before a break is not again.
 */
internal object LocalDubModel {
    /** [path]: where it is published, a fixed version of it. */
    private class Part(val name: String, val path: String, val bytes: Long, val sha256: String)

    private const val SOURCE = "https://huggingface.co/"
    /** BlueTTS (MIT). */
    private const val VOICE = "notmax123/BlueV3-onnx/resolve/e9fbcd90b01e0f265c176ce00533bb14fc329944/"
    /** RenikudPlus (Apache-2.0). */
    private const val PRONUNCIATION = "notmax123/RenikudPlus/resolve/679c56ca449d41873fb8ff7711ddf7563d28198f/"
    /** WeSpeaker (Apache-2.0). */
    private const val SPEAKER = "csukuangfj/speaker-embedding-models/resolve/7829dca2f727a909e19d85983779c16db91a8f98/"

    /** CED (Apache-2.0). */
    private const val SOUNDS = "k2-fsa/sherpa-onnx-ced-tiny-audio-tagging-2024-04-19/resolve/efe3a5cfad74e56598d855d055006903adc00e38/"

    private val PARTS = listOf(
        Part(LocalVoice.VOCABULARY, VOICE + "onnx/vocab.json", 3_382L, "9cf96e595f62ea8a36d3be6724b06fb821614c2938d0724852d1a25feff5bad5"),
        Part("daniel.json", VOICE + "voices/daniel.json", 288_934L, "4114b4183caa2f6336f575d380b877ea23015adc92f8d5184c9fef1b031c143a"),
        Part("jonathan.json", VOICE + "voices/jonathan.json", 288_527L, "90f38ae4f18f585419c2705ed5ce0099a4e591258f75d5e872536318ff16bcd9"),
        Part("ethan.json", VOICE + "voices/ethan.json", 288_722L, "441e9ed43f163784d435353fe8baca5fb90a978450542eb993d6e656ceef3ab0"),
        Part("michael.json", VOICE + "voices/michael.json", 288_321L, "6ddf319b702b438cc500bee7b85be47cc42d1259282b91428679636e37b2cd91"),
        Part("david.json", VOICE + "voices/david.json", 288_731L, "07a2f81ac84142602c1c90dcea254af5c8497c4f116f71b2aaa403764c795945"),
        Part("ariel.json", VOICE + "voices/ariel.json", 288_782L, "ac793ec51a7c4cf9fe4980fe254cbdb04f42ac2fbf37007b6e714a9348b9d6f2"),
        Part("adam.json", VOICE + "voices/adam.json", 288_306L, "6b296fe8cb515aca19c5e6accdfc755fe9450867cdd2c4a223414b8e7a734d03"),
        Part("noa.json", VOICE + "voices/noa.json", 287_992L, "34fea6e7746dc16399640604c8de87564bd759659ee91c536c1d30a3e9bab49d"),
        Part("tamar.json", VOICE + "voices/tamar.json", 288_221L, "2ee2bcce78444da3f29417812695ae54d075b95fafaaa05eab40bb1e7ed19766"),
        Part("lily.json", VOICE + "voices/lily.json", 288_400L, "8e3d320955ff8faf9ee5363111f9883ad476dd60d9919137d2851dd8c1ecefc1"),
        Part("shira.json", VOICE + "voices/shira.json", 288_188L, "b42d26f1cb8d6ae58b0df074eba753442b56291aaf8d6e5ad2ac45ab66efcd53"),
        Part("yael.json", VOICE + "voices/yael.json", 288_284L, "d8019210bc57798ae03448ecf71e58538d23a69c0c120f7989fa851fc99d1d5a"),
        Part("emma.json", VOICE + "voices/emma.json", 288_500L, "e547c10547a306d3b81448c56e49a6ab03fababce23f15dc121eee19f4a1e9c4"),
        Part("maya.json", VOICE + "voices/maya.json", 288_319L, "e0e1ab7de876c6097b2c3e378ed4add4aef2744d98a7755c38e684f2d3760c41"),
        Part("sara.json", VOICE + "voices/sara.json", 288_412L, "373ff9b480cc74961c0df98f9c7cfad9feff000b5ab08237d0e22844546c97a4"),
        Part(LocalDubStudio.SPEAKERS, SPEAKER + "wespeaker_en_voxceleb_CAM%2B%2B.onnx", 29_281_675L, "00eddc01af58afef93d870df1138e41711619b4b7c1c505b48106ee003daa833"),
        Part(LocalDubStudio.MAN_OR_WOMAN, SOUNDS + "model.int8.onnx", 6_133_417L, "73aa22e783115f6a4ae169b36089907e07d0fd44795595eddea9c1bfc74cc945"),
        Part(LocalDubStudio.SOUND_NAMES, SOUNDS + "class_labels_indices.csv", 14_675L, "cdd1049833c4b86127c2773ac0d14a2754b6a6d0d1798002ed5c66e699708429"),
        Part(LocalVoice.DURATIONS, VOICE + "onnx/duration_predictor_style.onnx", 1_524_267L, "46197a2c10f06e151adc6dd109082889e6aaf903c46ce25d798eebaa7b07e313"),
        Part(LocalVoice.TEXTS, VOICE + "onnx/text_encoder.onnx", 27_951_369L, "9dd84651a48048dce980d9d54c11fd3c04170602fb4f9e66957c08eeee2e55ba"),
        Part(LocalVoice.SHAPER, VOICE + "onnx/vector_estimator.int8.onnx", 66_080_072L, "0f9ac63e1e501a1b4996d508b2c3b1aeb5d4ff4b4e91aa5e46fdbe9dc967f61e"),
        Part(LocalVoice.VOCODER, VOICE + "onnx/vocoder.onnx", 101_428_551L, "054a700e9ef17d43de203212dca335fa2cd000cd9ca7701df49fcc544b49ccbe"),
        Part(LocalVoice.PRONOUNCER, PRONUNCIATION + "model_int8.onnx", 311_605_741L, "0337468fad56eadf5ecc7becfdf21648a4d668de41de5bc27e860141b5afcadd"),
    )

    private val totalBytes: Long = PARTS.sumOf { it.bytes }

    /** How much is still to be downloaded, as of the last [check]. */
    @Volatile var missingBytes: Long = totalBytes
        private set

    private val _state = MutableStateFlow<DubModelState>(DubModelState.Absent)
    val state: StateFlow<DubModelState> = _state.asStateFlow()

    @Volatile private var current: Thread? = null
    private var cancelled: Thread? = null

    fun directory(context: Context): File = File(context.noBackupFilesDir, "dubbing/bluetts-3")

    /** Looks whether the files are there, and says so in [state]. */
    fun check(context: Context) {
        if (current != null || _state.value is DubModelState.Ready) return
        missingBytes = missing(directory(context)).sumOf { it.bytes }
        if (missingBytes == 0L) _state.value = DubModelState.Ready
    }

    private fun missing(directory: File) = PARTS.filter { File(directory, it.name).length() != it.bytes }

    /** Downloads what is missing, in the background. [state] tells how far it is and how it ended. */
    @Synchronized
    fun download(context: Context) {
        if (current != null || _state.value is DubModelState.Ready) return
        val directory = directory(context.applicationContext)
        _state.value = DubModelState.Loading(0)
        val before = cancelled
        current = Thread({
            val end = try {
                // It may still write to the same files.
                before?.join()
                load(directory)
            } catch (_: InterruptedException) {
                DubModelState.Absent
            } catch (error: Exception) {
                DubLog.w("the model was not downloaded: $error")
                DubModelState.Failed
            }
            synchronized(this) {
                // Another one may have started since this was cancelled.
                if (current === Thread.currentThread()) {
                    current = null
                    _state.value = end
                }
            }
        }, "DubModelDownload").apply { isDaemon = true }.also { it.start() }
    }

    @Synchronized
    fun cancel() {
        val thread = current ?: return
        current = null
        cancelled = thread
        thread.interrupt()
        _state.value = DubModelState.Absent
    }

    private fun load(directory: File): DubModelState {
        directory.mkdirs()
        val missing = missing(directory)
        val partial = missing.associateWith { File(directory, "${it.name}.part") }
        val needed = missing.sumOf { it.bytes } - partial.values.sumOf { it.length() } + RESERVE_BYTES
        val free = directory.usableSpace
        if (free < needed) {
            DubLog.w("no room for the model: $needed bytes needed, $free free")
            return DubModelState.NoRoom(neededMb = megabytes(needed), freeMb = megabytes(free))
        }
        var done = totalBytes - missing.sumOf { it.bytes }
        for (part in missing) {
            val file = partial.getValue(part)
            fetch(part, file) { bytes -> report(done + bytes) }
            if (!file.renameTo(File(directory, part.name))) throw IOException("could not save ${part.name}")
            done += part.bytes
        }
        return if (missing(directory).isEmpty()) DubModelState.Ready else DubModelState.Failed
    }

    private fun report(bytes: Long) {
        if (Thread.interrupted()) throw InterruptedException()
        _state.value = DubModelState.Loading((bytes * 100 / totalBytes).toInt().coerceAtMost(99))
    }

    /** Tries again where the connection broke off, as long as each try gets somewhere. */
    private fun fetch(part: Part, file: File, onBytes: (Long) -> Unit) {
        var fruitless = 0
        while (true) {
            val before = file.length()
            try {
                if (before < part.bytes) fetchOnce(part, file, onBytes)
                break
            } catch (error: IOException) {
                if (Thread.interrupted()) throw InterruptedException()
                fruitless = if (file.length() - before > PROGRESS_BYTES) 0 else fruitless + 1
                if (fruitless >= MOST_TRIES) throw error
                DubLog.w("${part.name} broke off at ${file.length()}: $error")
                Thread.sleep(RETRY_MS * fruitless.coerceAtLeast(1))
            }
        }
        if (file.length() != part.bytes || sha256(file) != part.sha256) {
            file.delete()
            throw IOException("${part.name} is damaged")
        }
    }

    private fun fetchOnce(part: Part, file: File, onBytes: (Long) -> Unit) {
        val from = file.length()
        val connection = open(SOURCE + part.path, from)
        try {
            val isRest = connection.responseCode == HttpURLConnection.HTTP_PARTIAL
            if (!isRest && connection.responseCode != HttpURLConnection.HTTP_OK) throw IOException("HTTP ${connection.responseCode} for ${part.name}")
            var written = if (isRest) from else 0L
            connection.inputStream.use { input ->
                FileOutputStream(file, isRest).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        written += read
                        onBytes(written)
                    }
                }
            }
            if (written < part.bytes) throw IOException("${part.name} ended early")
        } finally {
            connection.disconnect()
        }
    }

    /** Follows redirects itself: they lead to another host, and must keep asking for the [from] part. */
    private fun open(address: String, from: Long): HttpURLConnection {
        var url = URL(address)
        repeat(MOST_REDIRECTS) {
            val connection = url.openConnection() as HttpURLConnection
            connection.connectTimeout = 15_000
            connection.readTimeout = 30_000
            connection.instanceFollowRedirects = false
            // Otherwise the size of what comes is not that of the file.
            connection.setRequestProperty("Accept-Encoding", "identity")
            if (from > 0) connection.setRequestProperty("Range", "bytes=$from-")
            if (connection.responseCode !in 300..399) return connection
            val next = connection.getHeaderField("Location") ?: throw IOException("a redirect to nowhere")
            connection.disconnect()
            url = URL(url, next)
        }
        throw IOException("too many redirects")
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(256 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun megabytes(bytes: Long): Int = ((bytes + 999_999) / 1_000_000).toInt()

    /** Left free for the rest of the device: a full disk breaks other apps, and the film's own cache. */
    private const val RESERVE_BYTES = 300_000_000L
    private const val PROGRESS_BYTES = 1_000_000L
    private const val MOST_TRIES = 5
    private const val RETRY_MS = 2_000L
    private const val MOST_REDIRECTS = 6
}
