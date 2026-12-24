package com.arflix.tv.ui.screens.player.engine.exoplayer

import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import java.io.IOException

/**
 * Lets a subtitle file join a video that is already playing.
 *
 * ExoPlayer only knows the subtitle files its media item was built with; adding one later means
 * reloading the video. So every video starts with a few empty subtitle tracks, the slots. Media3
 * opens the file of a side-loaded track when the track is selected, not before: when a subtitle is
 * picked, a free slot is pointed at its file and selected, and the video plays on.
 *
 * Media3 keeps what it read from a track for as long as the video is open, so a slot serves one
 * file per video. The subtitle format is fixed per track, hence a number of slots for each.
 */
@OptIn(UnstableApi::class)
internal class SubtitleSlots {
    class Slot internal constructor(val id: String, val mimeType: String) {
        internal val address: Uri = Uri.parse("$SCHEME://$id")
        @Volatile internal var file: Uri? = null
        /** The file could not be read; the track stays empty, so a new pick needs another slot. */
        @Volatile internal var failed = false

        /** ExoPlayer puts "{source index}:" in front of the id. */
        fun isTrack(formatId: String?): Boolean = formatId?.substringAfterLast(':') == id
    }

    private val slots = SLOTS_PER_TYPE.flatMap { (mimeType, count) ->
        List(count) { mimeType }
    }.mapIndexed { index, mimeType -> Slot("$ID_PREFIX$index", mimeType) }

    /** The empty tracks to build a video's media item with. */
    fun configurations(): List<MediaItem.SubtitleConfiguration> = slots.map { slot ->
        MediaItem.SubtitleConfiguration.Builder(slot.address)
            .setId(slot.id)
            .setMimeType(slot.mimeType)
            // "No language": the player must never pick an empty slot by itself, and it does pick
            // tracks of unknown language.
            .setLanguage("zxx")
            .setRoleFlags(C.ROLE_FLAG_SUBTITLE)
            .build()
    }

    /** A new video starts: its slots are empty. */
    fun clear() = slots.forEach {
        it.file = null
        it.failed = false
    }

    /**
     * The slot that shows [file], for selection: the one it already has or a free one. Null when
     * all slots for [mimeType] are taken, or there are none.
     */
    fun assign(file: Uri, mimeType: String): Slot? {
        val fitting = slots.filter { it.mimeType == mimeType }
        return fitting.firstOrNull { it.file == file && !it.failed }
            ?: fitting.firstOrNull { it.file == null }?.also { it.file = file }
    }

    internal fun slotAt(address: Uri): Slot? =
        if (address.scheme == SCHEME) slots.firstOrNull { it.address == address } else null

    companion object {
        private const val SCHEME = "arvio-subtitle"
        private const val ID_PREFIX = "slot-"
        private val SLOTS_PER_TYPE = listOf(
            MimeTypes.APPLICATION_SUBRIP to 10,
            MimeTypes.TEXT_VTT to 4,
            MimeTypes.TEXT_SSA to 2,
        )
        private val TRACK_ID = Regex("(?:\\d+:)*$ID_PREFIX\\d+")

        /** True for any slot's track. */
        fun isSlotTrack(formatId: String?): Boolean = formatId != null && TRACK_ID.matches(formatId)
    }
}

/**
 * Reads slots from the file they point at through [subtitles], and everything else through [media].
 *
 * A subtitle file that can't be read counts as an empty one: media3 halts the video at a selected
 * text track whose file keeps failing.
 */
@OptIn(UnstableApi::class)
internal class SubtitleSlotDataSource(
    private val media: DataSource,
    private val subtitles: DataSource,
    private val slots: SubtitleSlots,
) : DataSource {

    class Factory(
        private val media: DataSource.Factory,
        private val subtitles: DataSource.Factory,
        private val slots: SubtitleSlots,
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource =
            SubtitleSlotDataSource(media.createDataSource(), subtitles.createDataSource(), slots)
    }

    private var opened: DataSource? = null
    private var openedSlot: SubtitleSlots.Slot? = null

    override fun addTransferListener(transferListener: TransferListener) {
        media.addTransferListener(transferListener)
        subtitles.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        val slot = slots.slotAt(dataSpec.uri)
        if (slot == null) {
            opened = media
            return media.open(dataSpec)
        }
        // An empty slot reads as an empty file.
        val file = slot.file ?: return 0L
        repeat(OPEN_ATTEMPTS) {
            try {
                val length = subtitles.open(dataSpec.withUri(file))
                opened = subtitles
                openedSlot = slot
                return length
            } catch (e: IOException) {
                Log.w("SubtitleSlots", "subtitle file not readable: ${e.javaClass.simpleName}")
                closeQuietly(subtitles)
            }
        }
        slot.failed = true
        return 0L
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        val source = opened ?: return C.RESULT_END_OF_INPUT
        if (source === media) return source.read(buffer, offset, length)
        return try {
            source.read(buffer, offset, length)
        } catch (e: IOException) {
            Log.w("SubtitleSlots", "subtitle file broke off: ${e.javaClass.simpleName}")
            openedSlot?.failed = true
            C.RESULT_END_OF_INPUT
        }
    }

    override fun getUri(): Uri? = opened?.uri

    override fun getResponseHeaders(): Map<String, List<String>> = opened?.responseHeaders.orEmpty()

    override fun close() {
        val source = opened
        opened = null
        openedSlot = null
        if (source === subtitles) closeQuietly(source) else source?.close()
    }

    private fun closeQuietly(source: DataSource) {
        try {
            source.close()
        } catch (_: IOException) {
        }
    }

    private companion object {
        const val OPEN_ATTEMPTS = 2
    }
}
