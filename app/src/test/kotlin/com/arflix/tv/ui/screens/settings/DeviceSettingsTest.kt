package com.arflix.tv.ui.screens.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class DeviceSettingsTest {

    @Test
    fun deviceSectionListsItsOwnRows() {
        assertEquals(DEVICE_ROWS, tvGeneralRowsForSection(DEVICE_SECTION))
        assertEquals(DEVICE_ROWS.size, DEVICE_ROWS.distinct().size)
    }

    @Test
    fun refreshRatesDropTheFloatNoiseDisplaysReport() {
        assertEquals("60 Hz", refreshLabel(listOf(60.000004f)))
        assertEquals("23.976, 24, 50, 59.94 Hz", refreshLabel(listOf(23.976025f, 24.000002f, 50f, 59.94006f)))
        assertEquals("", refreshLabel(emptyList()))
    }

    @Test
    fun resolutionLabelsByHeight() {
        assertEquals("4K", resolutionLabel(2160))
        assertEquals("1440p", resolutionLabel(1440))
        assertEquals("1080p", resolutionLabel(1080))
        assertEquals("720p", resolutionLabel(720))
        assertEquals("576p", resolutionLabel(576))
        assertEquals("", resolutionLabel(0))
    }

    @Test
    fun ltrIsolatesTheText() {
        assertEquals("⁦HDR10+⁩", ltr("HDR10+"))
    }
}
