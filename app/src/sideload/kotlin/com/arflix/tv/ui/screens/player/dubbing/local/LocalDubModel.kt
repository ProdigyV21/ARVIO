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
 * The files of the local dub, kept in app storage: 240 MB for the voices, and between nothing and
 * 312 MB for how a language is pronounced. They are downloaded the first time they are needed, as
 * those of the audio sync are. What was downloaded before a break is not again.
 */
internal object LocalDubModel {
    /** [path]: where it is published, a fixed version of it. */
    private class Part(val name: String, val path: String, val bytes: Long, val sha256: String)

    private const val SOURCE = "https://huggingface.co/"
    /** BlueTTS (MIT), but its vocoder is under OpenRAIL-M and the voices CC BY 4.0: see assets/licenses/dubbing_models_sources.txt. */
    private const val VOICE = "notmax123/BlueV3-onnx/resolve/e9fbcd90b01e0f265c176ce00533bb14fc329944/"
    /** RenikudPlus (Apache-2.0). */
    private const val PRONUNCIATION = "notmax123/RenikudPlus/resolve/679c56ca449d41873fb8ff7711ddf7563d28198f/"
    /** WeSpeaker (Apache-2.0). */
    private const val SPEAKER = "csukuangfj/speaker-embedding-models/resolve/7829dca2f727a909e19d85983779c16db91a8f98/"

    /** CED (Apache-2.0). */
    private const val SOUNDS = "k2-fsa/sherpa-onnx-ced-tiny-audio-tagging-2024-04-19/resolve/efe3a5cfad74e56598d855d055006903adc00e38/"

    /**
     * What polyg2p needs to know of a language. English comes from the CMU Pronouncing Dictionary (BSD), Russian from
     * RUAccent (MIT), German and Italian from Wiktionary (CC BY-SA).
     */
    private const val WORDS = VOICE + "frontend/polyg2p_data/"

    const val HEBREW = "he"

    private val VOICES = listOf(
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
    )

    // polyg2p looks for files with these names. The larger of its two English models is the one the voices have learned with.
    private val ENGLISH = listOf(
        Part("en.lex", WORDS + "en.lex", 2_759_393L, "713aaed9ce1891e111eab2d213df560f043947b9268c6411b26a8c756ea99d32"),
        Part("en.g2p", WORDS + "en-large.g2p", 4_880_559L, "a119ddaabc98ceb2696f2d9af52cfc0733388286d489b175c43129365ea15c4b"),
    )

    /** The languages the voices speak, in the order in which they are named, and what each needs besides [VOICES]. */
    private val PRONUNCIATIONS: Map<String, List<Part>> = linkedMapOf(
        HEBREW to listOf(
            Part(LocalVoice.PRONOUNCER, PRONUNCIATION + "model_int8.onnx", 311_605_741L, "0337468fad56eadf5ecc7becfdf21648a4d668de41de5bc27e860141b5afcadd"),
        ),
        "en" to ENGLISH,
        "es" to emptyList(),
        "de" to listOf(Part("de.lex", WORDS + "de.lex", 17_815_772L, "eeb7df564ef1bc894bf7cc39f0f054f5c516d38c2119922ac69ff8c31681594c")),
        "it" to listOf(Part("it.lex", WORDS + "it.lex", 516_990L, "9f7e3363abe1beaeb6eab1d5393388d9f91b877491ade9841f47a27a871554f7")),
        // With English for the names that are not written in Russian letters.
        "ru" to ENGLISH + listOf(
            Part("ru_accents.lex", WORDS + "ru_accents.lex", 5_529_194L, "505e3235f41a61fb54af70fb0a426f6ae68bb75e4d422841f4063a08865c8b07"),
            Part("ru_homographs.lex", WORDS + "ru_homographs.lex", 82_364L, "27a3bb226121130717c7e44fb21a25b826e1e5b77900f0a151bdf560bbaaa9e0"),
            Part("ru_suffix.lex", WORDS + "ru_suffix.lex", 399_562L, "139cf5af5174d9408b27c428be5b341aaeeac144f3dd23bed0ab740a2b871ea6"),
            Part("ru_yo.lex", WORDS + "ru_yo.lex", 2_163_336L, "16dbb14ea719a5f8562f64a41873e701c6163737cb03af55efa038c07b112165"),
            Part("ru_yo_homographs.lex", WORDS + "ru_yo_homographs.lex", 19_043L, "057cddf02713732706127274c796a6f418ad7096679ac532f7c31cf7c9266064"),
        ),
    )
    val LANGUAGES: List<String> = PRONUNCIATIONS.keys.toList()

    /** One language: [state] tells whether its files are there. */
    private class Pack(val parts: List<Part>) {
        val totalBytes = parts.sumOf { it.bytes }
        /** How much is still to be downloaded, as of the last [check]. */
        @Volatile var missingBytes = totalBytes
        val state = MutableStateFlow<DubModelState>(DubModelState.Absent)

        fun missing(directory: File) = parts.filter { File(directory, it.name).length() != it.bytes }
    }

    private val packs = PRONUNCIATIONS.mapValues { (_, own) -> Pack(VOICES + own) }
    /** For the languages that are not spoken here. */
    private val none = MutableStateFlow<DubModelState>(DubModelState.Absent)

    private class Download(val pack: Pack, val thread: Thread)

    @Volatile private var current: Download? = null
    private var cancelled: Thread? = null

    fun state(languageCode: String): StateFlow<DubModelState> = (packs[languageCode]?.state ?: none).asStateFlow()
    fun missingMb(languageCode: String): Int = megabytes(packs[languageCode]?.missingBytes ?: 0L)

    fun directory(context: Context): File = File(root(context), "bluetts-3")

    /** Holds what earlier versions of the app downloaded too. */
    private fun root(context: Context) = File(context.noBackupFilesDir, "dubbing")

    fun usedBytes(context: Context): Long = root(context).walkTopDown().filter { it.isFile }.sumOf { it.length() }

    /** Deletes the downloads of all languages, and ends one that is under way. */
    fun delete(context: Context) {
        val before = synchronized(this) {
            cancel()
            cancelled
        }
        // It may still write to the files.
        before?.join()
        synchronized(this) {
            // Chosen again meanwhile.
            if (current != null) return
            root(context).deleteRecursively()
            for (pack in packs.values) {
                pack.missingBytes = pack.totalBytes
                pack.state.value = DubModelState.Absent
            }
        }
    }

    /** Looks which files are there, for [state] and [missingMb]. */
    fun check(context: Context) {
        val directory = directory(context)
        for (pack in packs.values) {
            if (current?.pack === pack || pack.state.value is DubModelState.Ready) continue
            pack.missingBytes = pack.missing(directory).sumOf { it.bytes }
            if (pack.missingBytes == 0L) pack.state.value = DubModelState.Ready
        }
    }

    /**
     * Downloads what a language still needs, in the background. [state] tells how far it is and how
     * it ended. Another language that is on its way gives up for it.
     */
    @Synchronized
    fun download(context: Context, languageCode: String) {
        val pack = packs[languageCode] ?: return
        if (current?.pack === pack || pack.state.value is DubModelState.Ready) return
        cancel()
        val directory = directory(context.applicationContext)
        pack.state.value = DubModelState.Loading(0)
        val before = cancelled
        val thread = Thread({
            val end = try {
                // It may still write to the same files.
                before?.join()
                load(pack, directory)
            } catch (_: InterruptedException) {
                DubModelState.Absent
            } catch (error: Exception) {
                DubLog.w("the model was not downloaded: $error")
                DubModelState.Failed
            }
            synchronized(this) {
                // Another one may have started since this was cancelled.
                if (current?.thread === Thread.currentThread()) {
                    current = null
                    pack.state.value = end
                }
            }
        }, "DubModelDownload").apply { isDaemon = true }
        current = Download(pack, thread)
        thread.start()
    }

    @Synchronized
    fun cancel() {
        val download = current ?: return
        current = null
        cancelled = download.thread
        download.thread.interrupt()
        download.pack.state.value = DubModelState.Absent
    }

    private fun load(pack: Pack, directory: File): DubModelState {
        directory.mkdirs()
        val missing = pack.missing(directory)
        val partial = missing.associateWith { File(directory, "${it.name}.part") }
        val needed = missing.sumOf { it.bytes } - partial.values.sumOf { it.length() } + RESERVE_BYTES
        val free = directory.usableSpace
        if (free < needed) {
            DubLog.w("no room for the model: $needed bytes needed, $free free")
            return DubModelState.NoRoom(neededMb = megabytes(needed), freeMb = megabytes(free))
        }
        var done = pack.totalBytes - missing.sumOf { it.bytes }
        for (part in missing) {
            val file = partial.getValue(part)
            fetch(part, file) { bytes -> report(pack, done + bytes) }
            if (!file.renameTo(File(directory, part.name))) throw IOException("could not save ${part.name}")
            done += part.bytes
        }
        return if (pack.missing(directory).isEmpty()) DubModelState.Ready else DubModelState.Failed
    }

    private fun report(pack: Pack, bytes: Long) {
        if (Thread.interrupted()) throw InterruptedException()
        synchronized(this) {
            if (current?.pack === pack) pack.state.value = DubModelState.Loading((bytes * 100 / pack.totalBytes).toInt().coerceAtMost(99))
        }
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

    private fun megabytes(bytes: Long): Int = ((bytes + 999_999) / 1_000_000).toInt()

    /** Left free for the rest of the device: a full disk breaks other apps, and the film's own cache. */
    private const val RESERVE_BYTES = 300_000_000L
    private const val PROGRESS_BYTES = 1_000_000L
    private const val MOST_TRIES = 5
    private const val RETRY_MS = 2_000L
    private const val MOST_REDIRECTS = 6
}
