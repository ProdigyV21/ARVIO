"""Exact replacements in single Android files: (file, old text, new text). Each old text must occur once."""
DEC = "com/arflix/tv/ui/screens/player/audiosync/AudioSyncDecoder.kt"
SYNC = "com/arflix/tv/ui/screens/player/audiosync/ArvioAudioSync.kt"
AI = "com/arflix/tv/ui/screens/player/engine/exoplayer/AiSubtitleRenderersFactory.kt"

P = "com/arflix/tv/"

PATCHES = [
    # A text that is missing in saved JSON is empty here, never null.
    (P + "music/MusicCollections.kt", "it.name ?: DEFAULT_NAME", "it.name.ifEmpty { DEFAULT_NAME }"),
    (P + "ui/screens/settings/DeviceSettings.kt", '"Android" to "${identity.androidVersion} (API ${identity.sdk})"', '"iOS" to identity.androidVersion'),
    # Java's cursor answers null for an empty cell; here that is part of its type.
    (P + "data/repository/IptvEpgIndex.kt", "buildSet { while (cursor.moveToNext()) add(cursor.getString(0)) }", "buildSet { while (cursor.moveToNext()) add(cursor.getString(0)!!) }"),
    (P + "data/repository/IptvEpgIndex.kt", "aliases.getOrPut(cursor.getString(0)) { ArrayList() }.add(cursor.getString(1))", "aliases.getOrPut(cursor.getString(0)!!) { ArrayList() }.add(cursor.getString(1)!!)"),
    (P + "data/repository/IptvEpgIndex.kt", "put(cursor.getString(0), cursor.getLong(1))", "put(cursor.getString(0)!!, cursor.getLong(1))"),
    (P + "data/repository/IptvEpgIndex.kt", "aliases.getOrPut(cursor.getString(1)) { ArrayList() }.add(cursor.getString(0))", "aliases.getOrPut(cursor.getString(1)!!) { ArrayList() }.add(cursor.getString(0)!!)"),
    (P + "data/repository/IptvChannelStore.kt", "put(cursor.getString(0), cursor.getLong(1))", "put(cursor.getString(0)!!, cursor.getLong(1))"),
    (P + "data/repository/IptvChannelStore.kt", "name else cursor.getString(c.rawTitle)", "name else cursor.getString(c.rawTitle)!!"),
    (P + "data/repository/IptvChannelStore.kt", "visitor(cursor.getString(0), cursor.getString(1), cursor.getString(2))", "visitor(cursor.getString(0)!!, cursor.getString(1)!!, cursor.getString(2)!!)"),
    # Java's ThreadLocal answers null before anything was set; Kotlin/Native would unpack that as a Boolean.
    (P + "data/repository/CloudSyncInvalidationBus.kt", "ThreadLocal<Boolean>()", "ThreadLocal<Boolean?>()"),
    (P + "ui/screens/player/dubbing/local/Pronouncer.kt", """    init {
        System.loadLibrary("polyg2p")
    }
""", """    private val open = java.util.concurrent.ConcurrentHashMap<Long, arvio.compat.host.WordsHandle>()
    private val last = java.util.concurrent.atomic.AtomicLong()
"""),
    (P + "ui/screens/player/dubbing/local/Pronouncer.kt", "    external fun open(directory: String): Long\n",
     "    fun open(directory: String): Long = arvio.compat.host.Hosts.words?.open(directory)?.let { w -> last.incrementAndGet().also { open[it] = w } } ?: 0L\n"),
    (P + "ui/screens/player/dubbing/local/Pronouncer.kt", "    external fun pronounce(handle: Long, text: String, language: String): String?\n",
     "    fun pronounce(handle: Long, text: String, language: String): String? = open[handle]?.say(text, language)\n"),
    (P + "ui/screens/player/dubbing/local/Pronouncer.kt", "    external fun close(handle: Long)\n", "    fun close(handle: Long) { open.remove(handle)?.close() }\n"),
    # An update is an IPA here; the release on GitHub holds both.
    (P + "updater/AbiSelector.kt", 'it.name.endsWith(".apk", ignoreCase = true)', 'it.name.endsWith(".ipa", ignoreCase = true)'),
    # The screen with a crash report is a screen of its own process on Android.
    ("com/arflix/tv/MainActivity.kt", """            val crashIntent = android.content.Intent(this, com.arflix.tv.ui.screens.crash.CrashReportActivity::class.java).apply {
                putExtra(com.arflix.tv.ui.screens.crash.CrashReportActivity.EXTRA_CRASH_ID, crashId)
                putExtra(com.arflix.tv.ui.screens.crash.CrashReportActivity.EXTRA_CRASH_MSG, crashMsg)
                putExtra(com.arflix.tv.ui.screens.crash.CrashReportActivity.EXTRA_CRASH_TIME, crashTime)
                putExtra(com.arflix.tv.ui.screens.crash.CrashReportActivity.EXTRA_CRASH_PROVIDER, crashProvider)
            }
            startActivity(crashIntent)
""", ""),
    # A page in a web view reaches the app by name on Android, and through a list of calls here.
    ("com/arflix/tv/remote/PhoneRemoteActivity.kt", """addJavascriptInterface(Bridge(tv, this), "ArvioPhone")""",
     """Bridge(tv, this).let { b ->
                        addJavascriptInterface("ArvioPhone", mapOf<String, (List<Any?>) -> Any?>(
                            "tick" to { b.tick() },
                            "paired" to { a -> b.paired(a.getOrNull(0).toString(), a.getOrNull(1).toString(), a.getOrNull(2).toString()) },
                            "unpaired" to { b.unpaired() },
                            "close" to { b.close() },
                            "tvs" to { b.tvs() },
                            "playHere" to { a -> b.playHere(a.getOrNull(0).toString()) },
                        ))
                    }"""),

    # The lines still to come arrive by themselves, so nothing has to be looked up inside the player.
    (AI, "        out.add(androidx.media3.exoplayer.text.TextRenderer(translatingOutput, outputLooper, VobSubAwareDecoders))\n", ""),
    (AI, "    private val baseRenderer: Renderer,\n    private val translationManager", "    val baseRenderer: ComingLines,\n    private val translationManager"),
    (AI, """        java.util.concurrent.atomic.AtomicReference(null)
) : Renderer by baseRenderer {""", """        java.util.concurrent.atomic.AtomicReference(null)
) {"""),
    (AI, """    override fun render(positionUs: Long, elapsedRealtimeUs: Long) {
        currentPositionUs""", """    fun render(positionUs: Long) {
        currentPositionUs"""),
    (AI, """        subtitlePositionUs = adjustedUs
        baseRenderer.render(adjustedUs, elapsedRealtimeUs)
""", "        subtitlePositionUs = adjustedUs\n"),

    # Small differences between Kotlin for Android and Kotlin for iOS.
    (P + "ui/components/ProfileAvatarVisual.kt", "private interface ProfileAvatarVisualEntryPoint", "internal interface ProfileAvatarVisualEntryPoint"),
    (P + "ui/screens/player/audiosync/asr/SharedRecognizer.kt", "    @get:Synchronized\n", ""),
    (P + "ui/screens/player/audiosync/asr/SharedRecognizer.kt", "        get() = instance != null", "        get() = synchronized(this) { instance != null }"),
    (P + "ui/screens/player/audiosync/asr/AsrSyncEngine.kt", "!= true) return queue.poll()", "!= true) return queue.poll()!!"),
    (P + "remote/RemoteControl.kt", "suspend fun run(activity: Activity) = coroutineScope {", "suspend fun run(activity: Activity): Unit = coroutineScope {"),
    (P + "ui/screens/player/mobile/ArvioMobilePlayer.kt", "onReceive(c: Context?, intent: Intent?)", "onReceive(c: Context, intent: Intent)"),
    (P + "data/repository/IptvXmlTvParser.kt", "textBuffer.append(ch, start, length)", "textBuffer.appendRange(ch, start, start + length)"),
    (P + "network/IptvProviderRequestGuard.kt", "now - provider.starts.first >=", "now - provider.starts.first() >="),
    (P + "data/repository/simkl/SimklSyncService.kt", "cachedLibraryItems.getOrPut(normalized) { linkedMapOf() }", "cachedLibraryItems.getOrPut(normalized) { JLinkedHashMap() }"),
    (P + "data/news/NewsArticleExtractor.kt", "doc.location().ifBlank", "doc.location().orEmpty().ifBlank"),
    (P + "ui/screens/player/PlayerScreen.kt", "android.media.AudioManager::class.java.getDeclaredConstructor().newInstance()", "android.media.AudioManager()"),
    # What listens to the sound gets it from the reader, not from the player's output.
    (P + "ui/screens/player/audiosync/AudioSubtitleSyncController.kt", "    /** Wraps the player's audio output so its decoded audio can be used when demux-time capture can't. */\n    fun wrapAudioSink(sink: AudioSink): AudioSink = PlaybackAudioTap(sink, this)\n", ""),
    (P + "ui/screens/player/dubbing/DubbingController.kt", """        override fun createExtractors(): Array<Extractor> =
            AudioSyncExtractorsFactory(factory, newTap()).createExtractors()

        override fun createExtractors(uri: Uri, responseHeaders: Map<String, List<String>>): Array<Extractor> =
            AudioSyncExtractorsFactory(factory, newTap()).createExtractors(uri, responseHeaders)
""", """        override val soundTaps get() = AudioSyncExtractorsFactory(factory, newTap()).soundTaps
        override val lineTaps get() = factory.lineTaps
"""),
]

"""Pieces to leave out or replace: (file, where it starts, where the text goes on again, new text)."""
CUTS = [
    (AI, "    private val audioDecoderFallback = AudioDecoderFallback()", "    /** Mixes the AI dub into the sound.", """    fun blockAudioDecoder(decoderName: String, format: Format?): Boolean = false

    fun blockAudioPassthrough(format: Format?): Boolean = false

"""),
    (AI, "    /** While set, no sound leaves the app encoded. Takes effect", "    private val offsetRenderers", """    /** mpv always decodes the sound itself. */
    fun setPcmOnly(pcmOnly: Boolean) = Unit

    val isPassingThrough: Boolean get() = false

"""),
    (AI, "    override fun buildAudioRenderers(", "        val translatingOutput = TranslatingTextOutput(", """    override val textOffsetUs: Long get() = syncOffsetUs.get() + (autoSync.get()?.offsetUs ?: 0L)
    override val audioOffsetUs: Long get() = audioDelayUs.get()
    override val voiceOver: androidx.media3.exoplayer.VoiceOver? get() = dubMixer
    init { audioCaptureProcessor = AudioCaptureProcessor() }
    override val hears: ((ByteArray, Long) -> Unit)? get() = audioCaptureProcessor?.onChunk

    override fun onPosition(positionUs: Long, next: () -> List<androidx.media3.exoplayer.text.TimedCues>) {
        offsetRenderers.forEach { it.baseRenderer.next = next; it.render(positionUs) }
    }

    override fun textOutput(output: TextOutput): TextOutput {
        val outputLooper = android.os.Looper.getMainLooper()
"""),
    (AI, "        val startIndex = out.size\n", "        // Wire first-cue callback", """        offsetRenderers.clear()
        offsetRenderers.add(SubtitleOffsetRenderer(ComingLines(), translationManager, scope, syncOffsetUs, autoSync))
"""),
    (AI, "            offsetRenderers.forEach { it.triggerPreTranslation() }\n        }\n", "    }\n}\n\n@androidx", """            offsetRenderers.forEach { it.triggerPreTranslation() }
        }
        return translatingOutput
"""),
    (AI, "@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)\nprivate class VideoOffsetRenderer(", "\x00", ""),
    # The sound arrives decoded.
    (DEC, "    // Decoder-thread state.\n", "    /** Called from the extractor (loading) thread.", ""),
    (DEC, "    private fun decode(sample: Item.Sample) {", "    companion object {", """    private fun decode(sample: Item.Sample) {
        val (rate, sound) = pcmOf(sample.data)
        if (sound.isNotEmpty()) analyzer.accept(sound, sound.size, rate, sample.timeUs)
    }

    private fun flushCodec() = Unit
    private fun releaseCodec() = Unit

"""),
    (SYNC, "    /** Hears the player's own decoded audio where the look-ahead copy can't be decoded. */", "\x00", "}\n"),
]

"""Imports of what the pieces above no longer use."""
DROP_IMPORTS = {
    DEC: ["android.media.AudioFormat", "android.media.MediaCodec", "android.media.MediaCodecInfo", "android.media.MediaCodecList", "android.media.MediaFormat",
          "android.os.Build", "androidx.media3.common.MimeTypes", "androidx.media3.common.util.MediaFormatUtil", "androidx.media3.decoder.ffmpeg.AudioSyncFfmpegDecoder",
          "java.nio.ByteBuffer", "java.nio.ByteOrder"],
    SYNC: ["androidx.media3.exoplayer.audio.AudioSink"],
    P + "ui/screens/player/audiosync/AudioSubtitleSyncController.kt": ["androidx.media3.exoplayer.audio.AudioSink"],
    P + "ui/screens/player/dubbing/DubbingController.kt": ["androidx.media3.extractor.Extractor"],
    AI: ["androidx.media3.exoplayer.Renderer", "androidx.media3.exoplayer.audio.AudioRendererEventListener", "androidx.media3.exoplayer.audio.AudioSink",
         "androidx.media3.exoplayer.audio.DefaultAudioSink", "androidx.media3.exoplayer.audio.MediaCodecAudioRenderer",
         "androidx.media3.exoplayer.mediacodec.MediaCodecSelector", "androidx.media3.exoplayer.video.VideoRendererEventListener"],
}
