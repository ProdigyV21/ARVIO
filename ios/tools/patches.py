"""Exact replacements in single Android files: (file, old text, new text). Each old text must occur once."""
DEC = "com/arflix/tv/ui/screens/player/audiosync/AudioSyncDecoder.kt"
SYNC = "com/arflix/tv/ui/screens/player/audiosync/ArvioAudioSync.kt"
AI = "com/arflix/tv/ui/screens/player/engine/exoplayer/AiSubtitleRenderersFactory.kt"

PATCHES = [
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
    AI: ["androidx.media3.exoplayer.Renderer", "androidx.media3.exoplayer.audio.AudioRendererEventListener", "androidx.media3.exoplayer.audio.AudioSink",
         "androidx.media3.exoplayer.audio.DefaultAudioSink", "androidx.media3.exoplayer.audio.MediaCodecAudioRenderer",
         "androidx.media3.exoplayer.mediacodec.MediaCodecSelector", "androidx.media3.exoplayer.video.VideoRendererEventListener"],
}
