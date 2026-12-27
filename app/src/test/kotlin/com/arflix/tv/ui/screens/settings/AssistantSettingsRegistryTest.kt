package com.arflix.tv.ui.screens.settings

import android.app.Application
import com.arflix.tv.R
import com.arflix.tv.data.assistant.optionNamed
import com.arflix.tv.ui.components.KidsNavigation
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
class AssistantSettingsRegistryTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val state = MutableStateFlow(
        SettingsUiState(
            subtitleSize = "Medium",
            subtitleOptions = listOf("Off", "English", "Dutch"),
            audioLanguageOptions = listOf("Auto", "English", "Dutch"),
            dnsProviderOptions = listOf("System DNS", "Cloudflare"),
        )
    )
    private val viewModel = mockk<SettingsViewModel>(relaxed = true) {
        every { uiState } returns state
        every { setSubtitleSize(any()) } answers { state.value = state.value.copy(subtitleSize = firstArg()) }
    }

    private fun registry(touch: Boolean = false, readOnly: Boolean = false) =
        AssistantSettingsRegistry({}, { assistantSettingSpecs(viewModel, context) }, context.resources, "en", touch, isKids = { false }, isReadOnly = { readOnly })

    @After fun reset() {
        KidsNavigation.hideLiveTv = false
    }

    @Test fun everySettingHasItsOwnIdAndAPlaceOnTv() = runTest {
        val specs = assistantSettingSpecs(viewModel, context)
        assertEquals(emptyList<String>(), specs.groupBy { it.id }.filterValues { it.size > 1 }.keys.toList())
        val rows = registry().rows()
        // Within the server's limit (resolver-worker/src/assistant.ts).
        assertTrue("${rows.size}", rows.size in 60..150)
        for (setting in rows) {
            assertTrue(setting.id, setting.name.isNotBlank() && setting.where.isNotBlank())
            assertTrue(setting.name, setting.options.size <= 80)
            assertEquals(setting.name, setting.options.size, setting.options.distinct().size)
            val place = registry().placeOf(setting.id)
            assertNotNull(setting.id, place)
            assertNotNull(setting.id, tvSettingsLocation(place!!.section))
        }
    }

    @Test fun everyListOfValuesHasSomethingToChoose() {
        val opened = listOf(
            R.string.app_language, R.string.default_subtitle, R.string.secondary_subtitle, R.string.default_audio, R.string.secondary_audio,
            R.string.auto_play_min_quality, R.string.auto_play_max_quality, R.string.auto_play_max_size, R.string.frame_rate, R.string.card_layout,
            R.string.clock_format, R.string.anime_episode_structuring, R.string.accent_color, R.string.dns_provider, R.string.volume_boost,
            R.string.trailer_delay, R.string.guide_rows, R.string.home_style, R.string.playback_cache_size, R.string.playback_buffer_vod,
            R.string.playback_buffer_live, R.string.live_timeshift_setting, R.string.settings_iptv_channel_order,
        ) + SUBTITLE_LOOK_SETTINGS
        val specs = assistantSettingSpecs(viewModel, context)
        for (title in opened) {
            val spec = specs.firstOrNull { it.title == title }
            assertNotNull(context.getString(title), spec)
            assertTrue(context.getString(title), spec!!.options.size > 1)
            assertEquals(spec.options.size, spec.options.map { spec.pickerLabel(context.resources, "en", it) }.distinct().size)
        }
    }

    @Test fun aSettingIsChangedAndPutBack() = runTest {
        val registry = registry()
        val size = registry.rows().first { it.id == "4:${R.string.subtitle_size}" }
        assertEquals("Medium", size.value)
        assertEquals("Extra Large", size.optionNamed(" extra  large"))
        assertNull(size.optionNamed("Huge"))
        val undo = registry.set(size.id, "Large")
        assertEquals("Large", state.value.subtitleSize)
        // Already so: nothing to undo.
        assertNull(registry.set(size.id, "Large"))
        undo!!()
        assertEquals("Medium", state.value.subtitleSize)
    }

    @Test fun anAdministratorsDeviceIsExplainedButNotChanged() = runTest {
        val registry = registry(readOnly = true)
        assertTrue(registry.rows().all { it.options.isEmpty() })
        assertNull(registry.set("4:${R.string.subtitle_size}", "Large"))
        verify(exactly = 0) { viewModel.setSubtitleSize(any()) }
    }

    @Test fun aPhoneOpensItsOwnPages() = runTest {
        val registry = registry(touch = true)
        for (setting in registry.rows()) {
            val place = registry.placeOf(setting.id)!!
            assertTrue(setting.name, place.section == null || place.section in MobilePages.ALL)
            // The row to scroll to is found by its name.
            assertEquals(setting.name, place.name)
        }
    }
}
