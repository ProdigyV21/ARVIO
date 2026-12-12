package com.arflix.tv.device

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeviceStatsTest {

    @Test
    fun speedVerdictFollowsTheBitratesOfCommonReleases() {
        assertEquals(SpeedVerdict.EXCELLENT, SpeedVerdict.of(250.0))
        assertEquals(SpeedVerdict.EXCELLENT, SpeedVerdict.of(100.0))
        assertEquals(SpeedVerdict.VERY_GOOD, SpeedVerdict.of(99.9))
        assertEquals(SpeedVerdict.VERY_GOOD, SpeedVerdict.of(50.0))
        assertEquals(SpeedVerdict.GOOD, SpeedVerdict.of(25.0))
        assertEquals(SpeedVerdict.OK, SpeedVerdict.of(10.0))
        assertEquals(SpeedVerdict.SLOW, SpeedVerdict.of(4.0))
        assertEquals(SpeedVerdict.TOO_SLOW, SpeedVerdict.of(3.9))
        assertEquals(SpeedVerdict.TOO_SLOW, SpeedVerdict.of(0.0))
    }

    @Test
    fun wifiBandFromFrequency() {
        assertEquals("2.4 GHz", network(frequency = 2437).wifiBand)
        assertEquals("5 GHz", network(frequency = 5180).wifiBand)
        assertEquals("6 GHz", network(frequency = 5955).wifiBand)
        assertNull(network(frequency = null).wifiBand)
    }

    @Test
    fun displayNameDoesNotRepeatTheMaker() {
        assertEquals("NVIDIA SHIELD Android TV", identity(manufacturer = "NVIDIA", model = "SHIELD Android TV").displayName)
        assertEquals("Google Pixel 8", identity(manufacturer = "Google", model = "Pixel 8").displayName)
        assertEquals("Google Pixel 8", identity(manufacturer = "google", model = "Google Pixel 8").displayName)
        assertEquals("Xiaomi MIBOX4", identity(manufacturer = "xiaomi", model = "MIBOX4").displayName)
    }

    @Test
    fun usageFractionsAndAppTotals() {
        val memory = MemoryStats(
            totalBytes = 4_000, availableBytes = 1_000, lowThresholdBytes = 100, isLow = false,
            isLowRamDevice = false, appBytes = null, appJavaHeapUsedBytes = 0, appJavaHeapMaxBytes = 0, appNativeHeapBytes = 0,
        )
        assertEquals(3_000L, memory.usedBytes)
        assertEquals(0.75f, memory.usedFraction, 0.0001f)

        val storage = StorageStats(totalBytes = 10_000, freeBytes = 2_500, appCodeBytes = 300, appDataBytes = 700, appCacheBytes = 200)
        assertEquals(0.75f, storage.usedFraction, 0.0001f)
        assertEquals(1_000L, storage.appTotalBytes)
        assertNull(storage.copy(appDataBytes = null).appTotalBytes)
    }

    private fun network(frequency: Int?) = NetworkStats(
        kind = ConnectionKind.WIFI, vpn = false, metered = false, wifiLinkMbps = null, wifiRssiDbm = null,
        wifiFrequencyMhz = frequency, wifiGeneration = null, localIp = null, dnsServers = emptyList(), privateDns = null,
    )

    private fun identity(manufacturer: String, model: String) = DeviceIdentity(
        kind = DeviceKind.TV, manufacturer = manufacturer, model = model, androidVersion = "11", sdk = 30,
        securityPatch = null, chip = "", abis = emptyList(), cpuCores = 4, cpuMaxMhz = null,
    )
}
