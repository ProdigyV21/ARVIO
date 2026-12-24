package com.arflix.tv.ui.screens.player.engine.exoplayer

import android.net.Uri
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.text.CueGroup
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Duration
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28])
@ConscryptMode(ConscryptMode.Mode.OFF)
class SubtitleSlotsTest {
    @get:Rule val folder = TemporaryFolder()

    private val srt = MimeTypes.APPLICATION_SUBRIP

    @Test fun `the slot on screen is never reused and the longest unused one goes first`() {
        val slots = SubtitleSlots()
        val a = slots.assign(Uri.parse("file:///a.srt"), srt, null)!!
        val b = slots.assign(Uri.parse("file:///b.srt"), srt, "1:${a.id}")!!
        val c = slots.assign(Uri.parse("file:///c.srt"), srt, "2:${b.id}")!!
        assertEquals(3, setOf(a.id, b.id, c.id).size)

        assertEquals(a.id, slots.assign(Uri.parse("file:///d.srt"), srt, "3:${c.id}")!!.id)
        assertNotEquals(b.id, slots.assign(Uri.parse("file:///e.srt"), srt, "2:${b.id}")!!.id)
    }

    @Test fun `a file that has a slot keeps it, and an unknown format gets none`() {
        val slots = SubtitleSlots()
        val file = Uri.parse("file:///a.srt")
        val first = slots.assign(file, srt, null)!!

        assertEquals(first.id, slots.assign(file, srt, "1:${first.id}")!!.id)
        assertNull(slots.assign(Uri.parse("file:///a.ttml"), MimeTypes.APPLICATION_TTML, null))
    }

    @Test fun `only slot tracks are recognised`() {
        assertTrue(SubtitleSlots.isSlotTrack("1:slot-0"))
        assertFalse(SubtitleSlots.isSlotTrack("0:arvio-addon-sub:prov|slot-0"))
        assertFalse(SubtitleSlots.isSlotTrack("2"))
        assertFalse(SubtitleSlots.isSlotTrack(null))
    }

    /** The point of it all, against the real player: subtitles join and switch without a reload. */
    @Test fun `subtitles picked during playback show without opening the video again`() {
        val context = RuntimeEnvironment.getApplication()
        val video = wav(seconds = 120)
        val slots = SubtitleSlots()
        val videoOpens = AtomicInteger()
        val files = DefaultDataSource.Factory(context)
        val media = DataSource.Factory {
            val file = files.createDataSource()
            object : DataSource by file {
                override fun open(dataSpec: DataSpec): Long {
                    videoOpens.incrementAndGet()
                    return file.open(dataSpec)
                }
            }
        }
        val player = ExoPlayer.Builder(context)
            .setMediaSourceFactory(
                DefaultMediaSourceFactory(context)
                    .setDataSourceFactory(SubtitleSlotDataSource.Factory(media, files, slots))
            )
            .build()
        val shown = mutableListOf<String>()
        val statesAfterStart = mutableListOf<Int>()
        player.addListener(object : Player.Listener {
            override fun onCues(cueGroup: CueGroup) {
                cueGroup.cues.mapNotNullTo(shown) { it.text?.toString() }
            }
            override fun onPlaybackStateChanged(playbackState: Int) {
                statesAfterStart += playbackState
            }
        })
        try {
            // Sound off: the test device has none, and the player's own clock is enough.
            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true).build()
            player.setMediaItem(
                MediaItem.Builder().setUri(Uri.fromFile(video))
                    .setSubtitleConfigurations(slots.configurations()).build()
            )
            player.prepare()
            player.play()
            runUntil("playing") { player.playbackState == Player.STATE_READY && player.currentPosition > 1_000 }
            assertFalse("a slot was picked by itself", slotGroups(player).any { it.isSelected })
            assertEquals(slots.configurations().size, slotGroups(player).size)
            statesAfterStart.clear()
            val opensBefore = videoOpens.get()

            // More files than slots, so slots are used again with another file.
            for (name in listOf("one", "two", "three", "four", "five")) {
                select(player, slots, srtFile(name))
                runUntil("subtitle $name on screen") { shown.lastOrNull() == name }
            }

            // A subtitle that can't be read may not stop the video either.
            select(player, slots, File(folder.root, "missing.srt"))
            val missingPickedAt = player.currentPosition
            runUntil("playing past the missing subtitle") { player.currentPosition > missingPickedAt + 5_000 }

            assertEquals("the player stopped to load", emptyList<Int>(), statesAfterStart)
            assertEquals("the video was opened again", opensBefore, videoOpens.get())
        } finally {
            player.release()
        }
    }

    private fun slotGroups(player: Player): List<Tracks.Group> =
        player.currentTracks.groups.filter { it.length > 0 && SubtitleSlots.isSlotTrack(it.getTrackFormat(0).id) }

    private fun select(player: Player, slots: SubtitleSlots, file: File) {
        val groups = slotGroups(player)
        val slot = slots.assign(
            Uri.fromFile(file), srt, groups.firstOrNull { it.isSelected }?.getTrackFormat(0)?.id
        )!!
        val group = groups.first { it.getTrackFormat(0).id!!.endsWith(slot.id) }
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, 0))
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .build()
    }

    private fun runUntil(what: String, condition: () -> Boolean) {
        repeat(3_000) {
            if (condition()) return
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10))
            Thread.sleep(2)
        }
        throw AssertionError("timed out waiting for: $what")
    }

    private fun srtFile(text: String): File = folder.newFile("$text.srt").apply {
        writeText("1\n00:00:00,000 --> 00:02:00,000\n$text\n\n")
    }

    /** Silence, as the simplest file the player can play without a decoder. */
    private fun wav(seconds: Int): File {
        val rate = 8_000
        val size = rate * seconds
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(36 + size); put("WAVEfmt ".toByteArray())
            putInt(16); putShort(1); putShort(1); putInt(rate); putInt(rate); putShort(1); putShort(8)
            put("data".toByteArray()); putInt(size)
        }
        return folder.newFile("video.wav").apply { writeBytes(header.array() + ByteArray(size) { 0x80.toByte() }) }
    }
}
