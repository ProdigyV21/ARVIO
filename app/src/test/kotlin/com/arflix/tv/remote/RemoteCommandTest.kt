package com.arflix.tv.remote

import android.view.KeyEvent
import com.arflix.tv.data.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RemoteCommandTest {
    private fun parse(json: String) = RemoteCommand.parse(json)

    @Test
    fun `keys the remote has are accepted and others are not`() {
        assertEquals(RemoteCommand.Key(KeyEvent.KEYCODE_DPAD_CENTER), parse("""{"t":"key","k":"ok"}"""))
        assertEquals(RemoteCommand.Key(KeyEvent.KEYCODE_7), parse("""{"t":"key","k":"7"}"""))
        assertEquals(RemoteCommand.Key(KeyEvent.KEYCODE_MEDIA_PAUSE), parse("""{"t":"key","k":"pause"}"""))
        assertNull(parse("""{"t":"key","k":"power"}"""))
        assertNull(parse("""{"t":"key","k":26}"""))
        assertNull(parse("""{"t":"key"}"""))
    }

    @Test
    fun `text is bounded and carries no control characters`() {
        assertEquals(RemoteCommand.Text("Amélie 東京"), parse("""{"t":"text","v":"Amélie 東京"}"""))
        assertNull(parse("""{"t":"text","v":""}"""))
        assertNull(parse("""{"t":"text","v":"a\nb"}"""))
        assertNull(parse("""{"t":"text","v":"${"a".repeat(RemoteCommand.MAX_TEXT_CHARS + 1)}"}"""))
    }

    @Test
    fun `player values stay in range`() {
        assertEquals(RemoteCommand.Seek(90_000), parse("""{"t":"seek","ms":90000}"""))
        assertNull(parse("""{"t":"seek","ms":-1}"""))
        assertNull(parse("""{"t":"seek","ms":"90000"}"""))
        assertEquals(RemoteCommand.Subtitle(-1, ""), parse("""{"t":"subtitle","i":-1}"""))
        assertEquals(RemoteCommand.Source(3, "1080p · A"), parse("""{"t":"source","i":3,"label":"1080p · A"}"""))
        assertNull(parse("""{"t":"audio","i":-1}"""))
        assertEquals(RemoteCommand.Speed(1.5f), parse("""{"t":"speed","v":1.5}"""))
        assertNull(parse("""{"t":"speed","v":50}"""))
        assertEquals(RemoteCommand.Sleep(0), parse("""{"t":"sleep","min":0}"""))
        assertNull(parse("""{"t":"sleep","min":481}"""))
    }

    @Test
    fun `a channel step goes one up or down`() {
        assertEquals(RemoteCommand.ChannelStep(1), RemoteCommand.parse("""{"t":"channelstep","by":1}"""))
        assertEquals(RemoteCommand.ChannelStep(-1), RemoteCommand.parse("""{"t":"channelstep","by":-1}"""))
        for (by in listOf("0", "2", "-2", "0.5", "\"1\"", "null")) assertNull(RemoteCommand.parse("""{"t":"channelstep","by":$by}"""))
    }

    @Test
    fun `a title opens with its episode and position`() {
        assertEquals(
            RemoteCommand.Open(MediaType.TV, 1396, 2, 3, play = true, positionMs = 61_000),
            parse("""{"t":"open","type":"tv","id":1396,"season":2,"episode":3,"play":true,"at":61000}""")
        )
        assertEquals(
            RemoteCommand.Open(MediaType.MOVIE, 603, null, null, play = false, positionMs = null),
            parse("""{"t":"open","type":"movie","id":603}""")
        )
    }

    @Test
    fun `a title with a wrong field is refused rather than opened elsewhere`() {
        assertNull(parse("""{"t":"open","type":"movie","id":603,"season":1,"episode":1}"""))
        assertNull(parse("""{"t":"open","type":"tv","id":1396,"season":2}"""))
        assertNull(parse("""{"t":"open","type":"tv","id":1396,"season":2,"episode":"3"}"""))
        assertNull(parse("""{"t":"open","type":"tv","id":0}"""))
        assertNull(parse("""{"t":"open","type":"person","id":5}"""))
    }

    @Test
    fun `anything else is ignored`() {
        assertNull(parse(""))
        assertNull(parse("[]"))
        assertNull(parse("ping"))
        assertNull(parse("""{"t":"install","url":"https://example.com"}"""))
        assertNull(parse("""{"t":"text","v":"a","pad":"${"x".repeat(RemoteCommand.MAX_MESSAGE_CHARS)}"}"""))
    }

    @Test
    fun `what a phone sends to go on with a title is what the TV opens`() {
        assertEquals(
            RemoteCommand.Open(MediaType.TV, 1399, 1, 2, play = true, positionMs = 65_000),
            RemoteCommand.parse(openOnTv(MediaType.TV, 1399, 1, 2, 65_000).toString()),
        )
        assertEquals(
            RemoteCommand.Open(MediaType.MOVIE, 603, null, null, play = true, positionMs = 0),
            RemoteCommand.parse(openOnTv(MediaType.MOVIE, 603, null, null, -1).toString()),
        )
    }
}
