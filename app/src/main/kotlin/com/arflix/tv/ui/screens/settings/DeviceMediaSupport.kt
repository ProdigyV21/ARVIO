package com.arflix.tv.ui.screens.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arflix.tv.R
import com.arflix.tv.device.AudioFormat
import com.arflix.tv.device.AudioRoute
import com.arflix.tv.device.DecodeSupport
import com.arflix.tv.device.DisplayStats
import com.arflix.tv.device.MediaSupport
import com.arflix.tv.device.VideoFormat
import com.arflix.tv.ui.components.settingsFocusOutline
import com.arflix.tv.ui.theme.BackgroundElevated
import com.arflix.tv.ui.theme.MotionDialog as Dialog
import com.arflix.tv.ui.theme.SuccessGreen
import com.arflix.tv.ui.theme.TextPrimary
import com.arflix.tv.ui.theme.TextSecondary
import java.util.Locale

/*
 * Settings > Device & performance > Video & audio support: what the screen shows, which video
 * formats decode in hardware, which Dolby Vision profiles play, and how each audio format leaves
 * the device (untouched to the TV or receiver, or decoded here). As the device reports it; the
 * format test in the playback compatibility dialog plays real samples.
 */

private val DecodedBlue = Color(0xFF64B5F6)
private val Neutral = Color(0xFFBDBDBD)

@StringRes
private fun videoHint(format: VideoFormat): Int = when (format) {
    VideoFormat.H264 -> R.string.device_hint_h264
    VideoFormat.HEVC -> R.string.device_hint_hevc
    VideoFormat.HEVC_10BIT -> R.string.device_hint_hevc_10bit
    VideoFormat.AV1 -> R.string.device_hint_av1
    VideoFormat.AV1_10BIT -> R.string.device_hint_av1_10bit
    VideoFormat.VP9 -> R.string.device_hint_vp9
    VideoFormat.VP9_10BIT -> R.string.device_hint_vp9_10bit
    VideoFormat.MPEG2 -> R.string.device_hint_mpeg2
    VideoFormat.VC1 -> R.string.device_hint_vc1
}

@StringRes
private fun audioHint(format: AudioFormat): Int = when (format) {
    AudioFormat.AAC -> R.string.device_hint_aac
    AudioFormat.AC3 -> R.string.device_hint_ac3
    AudioFormat.EAC3 -> R.string.device_hint_eac3
    AudioFormat.EAC3_ATMOS -> R.string.device_hint_eac3_atmos
    AudioFormat.TRUEHD -> R.string.device_hint_truehd
    AudioFormat.DTS -> R.string.device_hint_dts
    AudioFormat.DTS_HD -> R.string.device_hint_dts_hd
    AudioFormat.FLAC -> R.string.device_hint_flac
    AudioFormat.OPUS -> R.string.device_hint_opus
}

/** "4K", "1080p" … for a frame height. */
internal fun resolutionLabel(height: Int): String = when {
    height >= 2160 -> "4K"
    height >= 1440 -> "1440p"
    height >= 1080 -> "1080p"
    height >= 720 -> "720p"
    height > 0 -> "${height}p"
    else -> ""
}

/** "23.976, 24, 50, 60 Hz": whole rates without decimals (displays report 60.000004). */
internal fun refreshLabel(rates: List<Float>): String =
    rates.joinToString(", ") { rate ->
        if (kotlin.math.abs(rate - Math.round(rate)) < 0.01f) Math.round(rate).toString()
        else String.format(Locale.US, "%.3f", rate).trimEnd('0').trimEnd('.')
    }.let { if (it.isEmpty()) "" else "$it Hz" }

/**
 * Keeps format names and numbers ("HDR10+", "1920 × 1080", "60 Hz") left to right inside
 * right-to-left text, where the trailing "+" or the order of the numbers would otherwise flip.
 */
internal fun ltr(text: String): String = "\u2066$text\u2069"

@Composable
internal fun MediaSupportDialog(onDismiss: () -> Unit) {
    val snapshot = rememberDeviceSnapshot()
    val media = snapshot?.media
    var showFormatTest by remember { mutableStateOf(false) }
    if (showFormatTest) PlaybackCompatibilityDialog { showFormatTest = false }
    val firstFocus = remember { FocusRequester() }
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.widthIn(max = 780.dp),
            shape = RoundedCornerShape(16.dp),
            color = BackgroundElevated,
            contentColor = Color.White,
        ) {
            Column(Modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.device_media), fontSize = 20.sp)
                Text(stringResource(R.string.device_media_note), fontSize = 13.sp, color = TextSecondary)
                if (media == null) {
                    Text(stringResource(R.string.device_measuring), fontSize = 14.sp, color = TextSecondary)
                } else {
                    Column(
                        Modifier.weight(1f, fill = false).heightIn(max = 470.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        ScreenCard(snapshot.display, Modifier.focusRequester(firstFocus))
                        VideoCard(media)
                        DolbyVisionCard(media)
                        AudioCard(media)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { showFormatTest = true },
                        colors = ButtonDefaults.buttonColors(containerColor = Color.DarkGray, contentColor = Color.White),
                    ) { Text(stringResource(R.string.playback_compatibility_test)) }
                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
                    ) { Text(stringResource(R.string.close)) }
                }
            }
        }
        val ready = media != null
        LaunchedEffect(ready) { if (ready) runCatching { firstFocus.requestFocus() } }
    }
}

@Composable
private fun ScreenCard(display: DisplayStats?, modifier: Modifier) {
    MediaCard(stringResource(R.string.device_media_screen), stringResource(R.string.device_hint_screen_hdr)) {
        if (display != null) {
            MediaLine(
                label = stringResource(R.string.device_media_resolution),
                status = ltr(resolutionLabel(display.maxHeightPx).ifEmpty { "—" }),
                color = Neutral,
                detail = ltr("${display.maxWidthPx} × ${display.maxHeightPx}"),
                modifier = modifier,
            )
            refreshLabel(display.refreshRates).takeIf { it.isNotEmpty() }?.let { rates ->
                MediaLine(label = stringResource(R.string.device_media_refresh), status = ltr(rates), color = Neutral)
            }
        }
        listOf("Dolby Vision", "HDR10", "HDR10+", "HLG").forEachIndexed { index, type ->
            val supported = display?.hdrTypes?.contains(type) == true
            MediaLine(
                modifier = if (display == null && index == 0) modifier else Modifier,
                label = ltr(type),
                status = stringResource(if (supported) R.string.device_support_yes else R.string.device_support_none),
                color = if (supported) SuccessGreen else Neutral,
            )
        }
    }
}

@Composable
private fun VideoCard(media: MediaSupport) {
    MediaCard(stringResource(R.string.device_media_video)) {
        media.video.forEach { video ->
            val hint = stringResource(videoHint(video.format))
            MediaLine(
                label = ltr(video.format.label),
                hint = if (video.support == DecodeSupport.SOFTWARE) "$hint · ${stringResource(R.string.device_hint_software)}" else hint,
                status = stringResource(
                    when (video.support) {
                        DecodeSupport.HARDWARE -> R.string.device_support_hardware
                        DecodeSupport.SOFTWARE -> R.string.device_support_software
                        DecodeSupport.NONE -> R.string.device_support_none
                    }
                ),
                color = when (video.support) {
                    DecodeSupport.HARDWARE -> SuccessGreen
                    DecodeSupport.SOFTWARE -> WarningAmber
                    DecodeSupport.NONE -> DangerRed
                },
                detail = video.maxHeight.takeIf { it > 0 && video.support != DecodeSupport.NONE }?.let {
                    stringResource(R.string.device_media_up_to, resolutionLabel(it), video.maxFps)
                },
            )
        }
    }
}

@Composable
private fun DolbyVisionCard(media: MediaSupport) {
    MediaCard(stringResource(R.string.device_media_dolby_vision)) {
        listOf(5 to R.string.device_hint_dv_5, 7 to R.string.device_hint_dv_7, 8 to R.string.device_hint_dv_8).forEach { (profile, hint) ->
            val supported = profile in media.dolbyVisionProfiles
            MediaLine(
                label = stringResource(R.string.device_dv_profile, profile),
                hint = stringResource(hint),
                status = stringResource(if (supported) R.string.device_support_yes else R.string.device_support_none),
                // Profiles 7 and 8 fall back to HDR10; profile 5 has nothing to fall back to.
                color = when {
                    supported -> SuccessGreen
                    profile == 5 -> DangerRed
                    else -> WarningAmber
                },
            )
        }
    }
}

@Composable
private fun AudioCard(media: MediaSupport) {
    MediaCard(stringResource(R.string.device_media_audio), stringResource(R.string.device_media_route_note)) {
        media.audio.forEach { audio ->
            MediaLine(
                label = ltr(audio.format.label),
                hint = stringResource(audioHint(audio.format)),
                status = stringResource(
                    when (audio.route) {
                        AudioRoute.PASSTHROUGH -> R.string.device_route_passthrough
                        AudioRoute.DEVICE -> R.string.device_route_device
                        AudioRoute.APP -> R.string.device_route_app
                        AudioRoute.NONE -> R.string.device_support_none
                    }
                ),
                color = when (audio.route) {
                    AudioRoute.PASSTHROUGH -> SuccessGreen
                    AudioRoute.DEVICE, AudioRoute.APP -> DecodedBlue
                    AudioRoute.NONE -> DangerRed
                },
            )
        }
        val channels = media.maxOutputChannels
        MediaLine(
            label = stringResource(R.string.device_media_surround),
            status = when {
                channels <= 2 -> stringResource(R.string.device_channels_stereo)
                channels == 6 -> stringResource(R.string.device_channels_surround, "5.1")
                channels == 8 -> stringResource(R.string.device_channels_surround, "7.1")
                else -> ltr("$channels ch")
            },
            color = Neutral,
        )
        if (media.audioOutputs.isNotEmpty()) {
            MediaLine(label = stringResource(R.string.device_media_output), status = ltr(media.audioOutputs.joinToString(", ")), color = Neutral)
        }
    }
}

@Composable
private fun MediaCard(title: String, note: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Color.White.copy(alpha = 0.04f), RoundedCornerShape(10.dp))
            .padding(horizontal = 8.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(title.uppercase(), Modifier.padding(horizontal = 6.dp), fontSize = 12.sp, color = TextSecondary.copy(alpha = 0.75f))
        note?.let { Text(it, Modifier.padding(horizontal = 6.dp), fontSize = 12.sp, lineHeight = 16.sp, color = TextSecondary.copy(alpha = 0.6f)) }
        content()
    }
}

/** One format. Each line takes D-pad focus, so long sections scroll a line at a time on TV. */
@Composable
private fun MediaLine(
    label: String,
    status: String,
    color: Color,
    hint: String? = null,
    detail: String? = null,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Row(
        modifier
            .fillMaxWidth()
            .background(if (focused) Color.White.copy(alpha = 0.07f) else Color.Transparent, RoundedCornerShape(8.dp))
            .settingsFocusOutline(focused)
            .focusable(interactionSource = interaction)
            .padding(horizontal = 6.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, fontSize = 15.sp, color = TextPrimary)
            hint?.let { Text(it, fontSize = 12.sp, lineHeight = 15.sp, color = TextSecondary.copy(alpha = 0.7f)) }
        }
        Spacer(Modifier.width(12.dp))
        Column(horizontalAlignment = Alignment.End) {
            StatusChip(status, color)
            detail?.let { Text(it, fontSize = 12.sp, color = TextSecondary) }
        }
    }
}

@Composable
private fun StatusChip(text: String, color: Color) {
    Row(
        Modifier
            .background(color.copy(alpha = 0.15f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(7.dp).background(color, CircleShape))
        Spacer(Modifier.width(6.dp))
        Text(text, fontSize = 12.sp, color = color)
    }
}
