package com.arflix.tv.ui.screens.player.dubbing.local

import com.arflix.tv.ui.screens.player.dubbing.DubEngine
import com.arflix.tv.ui.screens.player.dubbing.DubModelState
import com.arflix.tv.ui.screens.player.dubbing.dubEngines
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DubEnginesTest {
    @Test
    fun `languages the device speaks have both dubs, the free one first`() {
        assertEquals(listOf("he", "en", "es", "de", "it", "ru"), LocalDub.languages)
        for (code in LocalDub.languages) {
            assertEquals(listOf(DubEngine.LOCAL, DubEngine.GOOGLE), dubEngines(code, hasGoogle = true, isFastEnough = true))
            assertEquals(listOf(DubEngine.LOCAL), dubEngines(code, hasGoogle = false, isFastEnough = true))
        }
    }

    @Test
    fun `other languages have google's only`() {
        assertEquals(listOf(DubEngine.GOOGLE), dubEngines("fr", hasGoogle = true, isFastEnough = true))
        assertEquals(emptyList<DubEngine>(), dubEngines("fr", hasGoogle = false, isFastEnough = true))
    }

    @Test
    fun `a slow device has google's only`() {
        for (code in LocalDub.languages) {
            assertEquals(listOf(DubEngine.GOOGLE), dubEngines(code, hasGoogle = true, isFastEnough = false))
            assertEquals(emptyList<DubEngine>(), dubEngines(code, hasGoogle = false, isFastEnough = false))
        }
    }

    @Test
    fun `phones and the Shield Pro are fast enough, 32-bit and 2 GB boxes are not`() {
        fun check(is64Bit: Boolean, abi: String, memoryMb: Long, isLowRam: Boolean = false) =
            LocalDub.isFastEnough(is64Bit, abi, isLowRam, memoryMb * 1024 * 1024)
        assertTrue("a phone", check(is64Bit = true, abi = "arm64-v8a", memoryMb = 11_200))
        assertTrue("Shield Pro", check(is64Bit = true, abi = "arm64-v8a", memoryMb = 2_946))
        assertTrue("an emulator", check(is64Bit = false, abi = "x86", memoryMb = 3_928))
        assertFalse("Google TV Streamer", check(is64Bit = false, abi = "armeabi-v7a", memoryMb = 3_900))
        assertFalse("Mi Box", check(is64Bit = false, abi = "armeabi-v7a", memoryMb = 1_990))
        assertFalse("64 bits, but 2 GB", check(is64Bit = true, abi = "arm64-v8a", memoryMb = 1_990))
        assertFalse("low memory", check(is64Bit = true, abi = "arm64-v8a", memoryMb = 2_946, isLowRam = true))
    }

    @Test
    fun `there is nothing to download for them`() {
        assertEquals(DubModelState.Absent, LocalDub.model("fr").value)
        assertEquals(0, LocalDub.missingMb("fr"))
        assertEquals(listOf(true) + List(5) { false }, LocalDub.languages.map { LocalDub.missingMb(it) > 400 })
    }
}
