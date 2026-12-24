package com.arflix.tv.ui.screens.settings

import android.content.Context
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.SettingsEthernet
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.TabletAndroid
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arflix.tv.R
import com.arflix.tv.device.AudioRoute
import com.arflix.tv.device.CompileState
import com.arflix.tv.device.ConnectionKind
import com.arflix.tv.device.DecodeSupport
import com.arflix.tv.device.DeviceKind
import com.arflix.tv.device.DeviceMonitor
import com.arflix.tv.device.DeviceSnapshot
import com.arflix.tv.device.InternetSpeedTest
import com.arflix.tv.device.SpeedTestPhase
import com.arflix.tv.device.SpeedTestState
import com.arflix.tv.device.SpeedVerdict
import com.arflix.tv.device.VideoFormat
import com.arflix.tv.ui.components.MobileSettingsCategory
import com.arflix.tv.ui.components.MobileSettingsRow
import com.arflix.tv.ui.components.LocalSettingsRowPlacement
import com.arflix.tv.ui.components.settingsRowSurface
import com.arflix.tv.ui.components.settingsFocusOutline
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.BackgroundElevated
import com.arflix.tv.ui.theme.MotionDialog as Dialog
import com.arflix.tv.ui.theme.SuccessGreen
import com.arflix.tv.ui.theme.TextPrimary
import com.arflix.tv.ui.theme.TextSecondary
import com.arflix.tv.util.LocalDeviceType
import java.util.Locale

/*
 * Settings > Device & performance: what the device is, live memory, storage and connection,
 * an internet speed test, video and audio support, and whether Android has compiled the app.
 * The readings come from DeviceMonitor (shared, refreshed every two seconds while shown) and
 * InternetSpeedTest; nothing here is a setting, so nothing is saved or synced.
 */

internal const val DEVICE_SECTION = "device"
internal const val DEVICE_SUMMARY_ROW = 80
internal const val DEVICE_MEMORY_ROW = 81
internal const val DEVICE_STORAGE_ROW = 82
internal const val DEVICE_CONNECTION_ROW = 83
internal const val DEVICE_SPEED_TEST_ROW = 84
internal const val DEVICE_MEDIA_ROW = 85
internal const val DEVICE_APP_ROW = 86

/** TV settings rows of the section, in display order. */
internal val DEVICE_ROWS = listOf(
    DEVICE_SUMMARY_ROW,
    DEVICE_MEMORY_ROW,
    DEVICE_STORAGE_ROW,
    DEVICE_CONNECTION_ROW,
    DEVICE_SPEED_TEST_ROW,
    DEVICE_MEDIA_ROW,
    DEVICE_APP_ROW,
)

internal val WarningAmber = Color(0xFFFFB74D)
internal val DangerRed = Color(0xFFEF5350)

/** OK/click on a device row. The storage and media rows open the existing dialogs for them. */
internal fun onDeviceRowClick(
    rowId: Int,
    openDetails: () -> Unit,
    openStorage: () -> Unit,
    openMedia: () -> Unit,
) {
    when (rowId) {
        DEVICE_STORAGE_ROW -> openStorage()
        DEVICE_MEDIA_ROW -> openMedia()
        DEVICE_SPEED_TEST_ROW -> InternetSpeedTest.start()
        else -> openDetails()
    }
}

@Composable
internal fun rememberDeviceSnapshot(): DeviceSnapshot? {
    val context = LocalContext.current
    val flow = remember(context) { DeviceMonitor.snapshots(context) }
    val snapshot by flow.collectAsState()
    return snapshot
}

private data class DeviceRowContent(
    val icon: ImageVector,
    val title: String,
    val subtitle: String,
    val value: String,
    /** Fill of a usage bar (0..1), or null for no bar. */
    val usage: Float? = null,
    val warning: Boolean = false,
)

private fun bytes(context: Context, value: Long): String = Formatter.formatShortFileSize(context, value)

private fun mbps(value: Double): String =
    if (value < 10) String.format(Locale.getDefault(), "%.1f", value) else String.format(Locale.getDefault(), "%.0f", value)

private fun usageColor(fraction: Float, warning: Boolean): Color = when {
    warning || fraction >= 0.9f -> DangerRed
    fraction >= 0.75f -> WarningAmber
    else -> SuccessGreen
}

@Composable
private fun deviceKindLabel(kind: DeviceKind): String = stringResource(
    when (kind) {
        DeviceKind.STREAMER -> R.string.device_kind_streamer
        DeviceKind.SMART_TV -> R.string.device_kind_smart_tv
        DeviceKind.TV -> R.string.device_kind_tv
        DeviceKind.PHONE -> R.string.device_kind_phone
        DeviceKind.TABLET -> R.string.device_kind_tablet
    }
)

@Composable
private fun speedVerdictLabel(verdict: SpeedVerdict): String = stringResource(
    when (verdict) {
        SpeedVerdict.EXCELLENT -> R.string.device_verdict_excellent
        SpeedVerdict.VERY_GOOD -> R.string.device_verdict_very_good
        SpeedVerdict.GOOD -> R.string.device_verdict_good
        SpeedVerdict.OK -> R.string.device_verdict_ok
        SpeedVerdict.SLOW -> R.string.device_verdict_slow
        SpeedVerdict.TOO_SLOW -> R.string.device_verdict_too_slow
    }
)

@Composable
private fun deviceRowContent(rowId: Int, snapshot: DeviceSnapshot?, speed: SpeedTestState): DeviceRowContent {
    val context = LocalContext.current
    val measuring = stringResource(R.string.device_measuring)
    return when (rowId) {
        DEVICE_SUMMARY_ROW -> {
            val icon = when (snapshot?.identity?.kind) {
                DeviceKind.PHONE -> Icons.Default.PhoneAndroid
                DeviceKind.TABLET -> Icons.Default.TabletAndroid
                else -> Icons.Default.Tv
            }
            if (snapshot == null) {
                DeviceRowContent(icon, stringResource(R.string.device_fact_type), measuring, "")
            } else {
                val identity = snapshot.identity
                val hot = (snapshot.power.thermalStatus ?: 0) >= 2
                val parts = listOfNotNull(
                    deviceKindLabel(identity.kind),
                    stringResource(R.string.device_android, identity.androidVersion),
                    stringResource(R.string.device_cpu_cores, identity.cpuCores),
                    stringResource(R.string.device_ram, bytes(context, snapshot.memory.totalBytes)),
                    if (hot) stringResource(R.string.device_running_hot) else null,
                )
                DeviceRowContent(icon, identity.displayName, parts.joinToString(" · "), stringResource(R.string.details), warning = hot)
            }
        }
        DEVICE_MEMORY_ROW -> {
            val memory = snapshot?.memory
            if (memory == null) {
                DeviceRowContent(Icons.Default.Memory, stringResource(R.string.device_memory), measuring, "")
            } else {
                val subtitle = when {
                    memory.isLow -> stringResource(R.string.device_memory_low)
                    memory.appBytes != null -> stringResource(R.string.device_memory_app, bytes(context, memory.appBytes))
                    else -> ""
                }
                DeviceRowContent(
                    icon = Icons.Default.Memory,
                    title = stringResource(R.string.device_memory),
                    subtitle = subtitle,
                    value = stringResource(R.string.device_free_of, bytes(context, memory.availableBytes), bytes(context, memory.totalBytes)),
                    usage = memory.usedFraction,
                    warning = memory.isLow,
                )
            }
        }
        DEVICE_STORAGE_ROW -> {
            val storage = snapshot?.storage
            if (storage == null || storage.totalBytes <= 0L) {
                DeviceRowContent(Icons.Default.Storage, stringResource(R.string.device_storage), measuring, "")
            } else {
                val low = storage.freeBytes < 1_000_000_000L || storage.usedFraction >= 0.95f
                val appTotal = storage.appTotalBytes
                val subtitle = when {
                    low -> stringResource(R.string.device_storage_low)
                    appTotal != null -> stringResource(R.string.device_storage_app, bytes(context, appTotal), bytes(context, storage.appCacheBytes ?: 0L))
                    else -> stringResource(R.string.device_storage_select)
                }
                DeviceRowContent(
                    icon = Icons.Default.Storage,
                    title = stringResource(R.string.device_storage),
                    subtitle = subtitle,
                    value = stringResource(R.string.device_free_of, bytes(context, storage.freeBytes), bytes(context, storage.totalBytes)),
                    usage = storage.usedFraction,
                    warning = low,
                )
            }
        }
        DEVICE_CONNECTION_ROW -> {
            val network = snapshot?.network
            if (network == null) {
                DeviceRowContent(Icons.Default.Wifi, stringResource(R.string.device_connection), measuring, "")
            } else {
                val icon = when (network.kind) {
                    ConnectionKind.WIFI -> Icons.Default.Wifi
                    ConnectionKind.ETHERNET -> Icons.Default.SettingsEthernet
                    ConnectionKind.CELLULAR -> Icons.Default.SignalCellularAlt
                    ConnectionKind.OTHER -> Icons.Default.Wifi
                    ConnectionKind.OFFLINE -> Icons.Default.WifiOff
                }
                val value = stringResource(
                    when (network.kind) {
                        ConnectionKind.WIFI -> R.string.device_conn_wifi
                        ConnectionKind.ETHERNET -> R.string.device_conn_ethernet
                        ConnectionKind.CELLULAR -> R.string.device_conn_cellular
                        ConnectionKind.OTHER -> R.string.device_conn_other
                        ConnectionKind.OFFLINE -> R.string.device_conn_offline
                    }
                )
                val signal = network.wifiRssiDbm?.let { rssi ->
                    val level = stringResource(
                        when {
                            rssi >= -55 -> R.string.device_signal_excellent
                            rssi >= -67 -> R.string.device_signal_good
                            rssi >= -75 -> R.string.device_signal_fair
                            else -> R.string.device_signal_weak
                        }
                    )
                    // Isolated left-to-right, so "-52 dBm" keeps its minus sign in place in RTL text.
                    stringResource(R.string.device_conn_signal, level, "⁦$rssi dBm⁩")
                }
                val parts = listOfNotNull(
                    if (network.kind == ConnectionKind.ETHERNET) stringResource(R.string.device_conn_wired) else null,
                    network.wifiGeneration?.let { stringResource(R.string.device_conn_wifi_generation, it) },
                    network.wifiBand,
                    network.wifiLinkMbps?.let { stringResource(R.string.device_conn_link, it) },
                    signal,
                    if (network.vpn) stringResource(R.string.device_conn_vpn) else null,
                    network.localIp?.let { stringResource(R.string.device_conn_ip, it) },
                )
                val weak = (network.wifiRssiDbm ?: 0) < -75 || network.kind == ConnectionKind.OFFLINE
                DeviceRowContent(icon, stringResource(R.string.device_connection), parts.joinToString(" · "), value, warning = weak)
            }
        }
        DEVICE_SPEED_TEST_ROW -> {
            val title = stringResource(R.string.device_speed)
            val live = speed.liveMbps?.let { stringResource(R.string.device_speed_mbps, mbps(it)) } ?: "…"
            when (speed.phase) {
                SpeedTestPhase.IDLE -> DeviceRowContent(Icons.Default.Speed, title, stringResource(R.string.device_speed_idle), stringResource(R.string.device_speed_start))
                SpeedTestPhase.PING -> DeviceRowContent(Icons.Default.Speed, title, stringResource(R.string.device_speed_ping), "…")
                SpeedTestPhase.DOWNLOAD -> DeviceRowContent(Icons.Default.Speed, title, stringResource(R.string.device_speed_download), live)
                SpeedTestPhase.UPLOAD -> DeviceRowContent(
                    Icons.Default.Speed, title,
                    stringResource(R.string.device_speed_upload, stringResource(R.string.device_speed_mbps, mbps(speed.downloadMbps ?: 0.0))),
                    live,
                )
                SpeedTestPhase.DONE -> {
                    val down = speed.downloadMbps ?: 0.0
                    val verdict = SpeedVerdict.of(down)
                    val parts = listOfNotNull(
                        speed.uploadMbps?.let { stringResource(R.string.device_speed_up_part, mbps(it)) },
                        speed.pingMs?.let { stringResource(R.string.device_speed_ping_part, it) },
                        speedVerdictLabel(verdict),
                    )
                    DeviceRowContent(
                        Icons.Default.Speed, title, parts.joinToString(" · "),
                        stringResource(R.string.device_speed_down_value, mbps(down)),
                        warning = verdict == SpeedVerdict.SLOW || verdict == SpeedVerdict.TOO_SLOW,
                    )
                }
                SpeedTestPhase.FAILED -> DeviceRowContent(
                    Icons.Default.Speed, title, stringResource(R.string.device_speed_failed_desc),
                    stringResource(R.string.device_speed_failed), warning = true,
                )
            }
        }
        DEVICE_MEDIA_ROW -> {
            val display = snapshot?.display
            val media = snapshot?.media
            val title = stringResource(R.string.device_media)
            if (media == null) {
                DeviceRowContent(Icons.Default.HighQuality, title, measuring, "")
            } else {
                val height = display?.maxHeightPx ?: 0
                val resolution = when {
                    height >= 2160 -> "4K"
                    height >= 1440 -> "1440p"
                    height >= 1080 -> "1080p"
                    height >= 720 -> "720p"
                    height > 0 -> "${height}p"
                    else -> ""
                }
                val hdrTypes = display?.hdrTypes.orEmpty()
                val value = if (hdrTypes.isNotEmpty() && resolution.isNotEmpty()) stringResource(R.string.device_media_hdr_value, resolution) else resolution
                val hardware = listOf(VideoFormat.HEVC, VideoFormat.AV1, VideoFormat.VP9)
                    .filter { media.video(it)?.support == DecodeSupport.HARDWARE }
                    .joinToString(", ") { it.label.substringBefore(" (") }
                val parts = listOfNotNull(
                    if (hdrTypes.isEmpty()) stringResource(R.string.device_media_no_hdr) else stringResource(R.string.device_media_hdr, hdrTypes.joinToString(", ")),
                    hardware.takeIf { it.isNotEmpty() }?.let { stringResource(R.string.device_media_hardware, it) },
                    if (media.passthrough.isEmpty()) stringResource(R.string.device_media_no_passthrough)
                    else stringResource(R.string.device_media_passthrough, media.passthrough.joinToString(", ")),
                )
                DeviceRowContent(Icons.Default.HighQuality, title, parts.joinToString(" · "), value)
            }
        }
        else -> {
            val app = snapshot?.app
            val title = stringResource(R.string.device_app)
            if (app == null) {
                DeviceRowContent(Icons.Default.Bolt, title, measuring, "")
            } else {
                val (value, subtitle) = when (app.compile) {
                    CompileState.OPTIMIZED -> stringResource(R.string.device_app_optimized) to stringResource(R.string.device_app_optimized_desc, app.versionName)
                    CompileState.WAITING -> stringResource(R.string.device_app_waiting) to stringResource(R.string.device_app_waiting_desc)
                    CompileState.NOT_OPTIMIZED -> stringResource(R.string.device_app_not) to stringResource(R.string.device_app_not_desc)
                    CompileState.DEBUG_BUILD -> stringResource(R.string.device_app_debug) to stringResource(R.string.device_app_debug_desc)
                    CompileState.UNKNOWN -> stringResource(R.string.device_app_unknown) to stringResource(R.string.device_app_unknown_desc)
                }
                DeviceRowContent(
                    Icons.Default.Bolt, title, subtitle, value,
                    warning = app.compile == CompileState.WAITING || app.compile == CompileState.NOT_OPTIMIZED,
                )
            }
        }
    }
}

/** One TV row of [DEVICE_ROWS]. */
@Composable
internal fun DeviceTvRow(rowId: Int, isFocused: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val snapshot = rememberDeviceSnapshot()
    val speed by InternetSpeedTest.state.collectAsState()
    val content = deviceRowContent(rowId, snapshot, speed)
    DeviceStatRow(content, isFocused, onClick, modifier)
}

/** Looks like the other settings rows, with a usage bar under the text where it has one. */
@Composable
private fun DeviceStatRow(content: DeviceRowContent, isFocused: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val interactionSource = remember { MutableInteractionSource() }
    val secondary = if (isFocused) Color.White.copy(alpha = 0.8f) else TextSecondary
    Row(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer()
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .settingsRowSurface(isFocused, LocalSettingsRowPlacement.current),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(content.icon, contentDescription = null, tint = secondary, modifier = Modifier.size(19.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = content.title,
                style = ArflixTypography.cardTitle.copy(fontSize = 16.sp),
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (content.subtitle.isNotEmpty()) {
                Text(
                    text = content.subtitle,
                    style = ArflixTypography.caption.copy(fontSize = 13.sp, lineHeight = 17.sp),
                    color = if (content.warning) WarningAmber else secondary,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            content.usage?.let { fraction ->
                Spacer(Modifier.height(8.dp))
                UsageBar(fraction, usageColor(fraction, content.warning))
            }
        }
        if (content.value.isNotEmpty()) {
            Spacer(Modifier.width(12.dp))
            Text(
                text = content.value,
                style = ArflixTypography.body.copy(fontSize = 14.sp),
                color = if (isFocused) Color.White else TextPrimary.copy(alpha = 0.9f),
                textAlign = TextAlign.End,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 240.dp),
            )
        }
    }
}

@Composable
private fun UsageBar(fraction: Float, color: Color) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(4.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(Color.White.copy(alpha = 0.12f))
    ) {
        Box(
            Modifier
                .fillMaxWidth(fraction.coerceIn(0.02f, 1f))
                .fillMaxHeight()
                .background(color)
        )
    }
}

/** Title and description for the TV help panel while [rowId] has focus. */
@Composable
internal fun deviceRowHelp(rowId: Int?): Pair<String, String> = when (rowId) {
    DEVICE_SUMMARY_ROW -> stringResource(R.string.device_fact_type) to stringResource(R.string.device_help_summary)
    DEVICE_MEMORY_ROW -> stringResource(R.string.device_memory) to stringResource(R.string.device_help_memory)
    DEVICE_STORAGE_ROW -> stringResource(R.string.device_storage) to stringResource(R.string.device_help_storage)
    DEVICE_CONNECTION_ROW -> stringResource(R.string.device_connection) to stringResource(R.string.device_help_connection)
    DEVICE_SPEED_TEST_ROW -> stringResource(R.string.device_speed) to stringResource(R.string.device_help_speed)
    DEVICE_MEDIA_ROW -> stringResource(R.string.device_media) to stringResource(R.string.device_help_media)
    DEVICE_APP_ROW -> stringResource(R.string.device_app) to stringResource(R.string.device_help_app)
    else -> stringResource(R.string.device_section) to stringResource(R.string.device_section_desc)
}

/** Live facts for the TV help panel's status list. */
@Composable
internal fun devicePanelFacts(): List<Pair<String, String>> {
    val context = LocalContext.current
    val snapshot = rememberDeviceSnapshot() ?: return emptyList()
    val speed by InternetSpeedTest.state.collectAsState()
    return listOfNotNull(
        stringResource(R.string.device_fact_type) to deviceKindLabel(snapshot.identity.kind),
        stringResource(R.string.device_fact_memory) to bytes(context, snapshot.memory.availableBytes),
        stringResource(R.string.device_fact_storage) to bytes(context, snapshot.storage.freeBytes),
        speed.downloadMbps?.takeIf { speed.phase == SpeedTestPhase.DONE }?.let {
            stringResource(R.string.device_fact_speed) to stringResource(R.string.device_speed_mbps, mbps(it))
        },
    )
}

/** The section as touch rows, for the phone and tablet settings page. */
@Composable
internal fun DeviceMobilePage(openStorage: () -> Unit) {
    var showDetails by remember { mutableStateOf(false) }
    if (showDetails) DeviceDetailsDialog { showDetails = false }
    var showMedia by remember { mutableStateOf(false) }
    if (showMedia) MediaSupportDialog { showMedia = false }
    val snapshot = rememberDeviceSnapshot()
    val speed by InternetSpeedTest.state.collectAsState()
    MobileSettingsCategory(title = stringResource(R.string.device_section)) {
        DEVICE_ROWS.forEachIndexed { index, rowId ->
            val content = deviceRowContent(rowId, snapshot, speed)
            MobileSettingsRow(
                icon = content.icon,
                iconTint = if (content.warning) WarningAmber else TextSecondary,
                title = content.title,
                subtitle = content.subtitle,
                value = content.value,
                isToggle = false,
                showDivider = index < DEVICE_ROWS.lastIndex,
                onClick = { onDeviceRowClick(rowId, openDetails = { showDetails = true }, openStorage = openStorage, openMedia = { showMedia = true }) },
            )
        }
    }
}

private data class ReportSection(val title: String, val lines: List<Pair<String, String>>)

private fun thermalLabel(status: Int?): String? = when (status) {
    null -> null
    0 -> "Normal"
    1 -> "Warm"
    2 -> "Hot"
    3 -> "Very hot (slowing down)"
    else -> "Critical"
}

private fun hz(value: Float): String = refreshLabel(listOf(value))

/**
 * The full report. Kept in English, like the playback compatibility report, because it is
 * mostly copied into support requests.
 */
private fun deviceReport(context: Context, snapshot: DeviceSnapshot, speed: SpeedTestState): List<ReportSection> {
    fun size(value: Long?) = value?.let { bytes(context, it) } ?: "—"
    val identity = snapshot.identity
    val memory = snapshot.memory
    val storage = snapshot.storage
    val network = snapshot.network
    val power = snapshot.power
    val sections = mutableListOf<ReportSection>()
    sections += ReportSection(
        "Device",
        listOfNotNull(
            "Model" to identity.displayName,
            "Type" to when (identity.kind) {
                DeviceKind.STREAMER -> "Streaming box"
                DeviceKind.SMART_TV -> "Smart TV"
                DeviceKind.TV -> "TV device"
                DeviceKind.PHONE -> "Phone"
                DeviceKind.TABLET -> "Tablet"
            },
            "Android" to "${identity.androidVersion} (API ${identity.sdk})",
            identity.securityPatch?.let { "Security patch" to it },
            "Chip" to identity.chip,
            "CPU" to listOfNotNull("${identity.cpuCores} cores", identity.cpuMaxMhz?.let { "up to $it MHz" }).joinToString(", "),
            "ABIs" to identity.abis.joinToString(", "),
            "Up for" to DateUtils.formatElapsedTime(snapshot.uptimeMs / 1000),
            thermalLabel(power.thermalStatus)?.let { "Temperature" to it },
            power.batteryPercent?.let { percent ->
                "Battery" to listOfNotNull(
                    "$percent%",
                    if (power.charging == true) "charging" else null,
                    power.batteryTempC?.let { String.format(Locale.US, "%.1f °C", it) },
                ).joinToString(", ")
            },
        ),
    )
    snapshot.display?.let { display ->
        sections += ReportSection(
            "Display",
            listOf(
                "Output" to "${display.widthPx} × ${display.heightPx} @ ${hz(display.refreshHz)}",
                "Largest mode" to "${display.maxWidthPx} × ${display.maxHeightPx}",
                "Refresh rates" to refreshLabel(display.refreshRates).ifEmpty { "—" },
                "HDR" to display.hdrTypes.joinToString(", ").ifEmpty { "None" },
                "Density" to "${display.densityDpi} dpi",
            ),
        )
    }
    sections += ReportSection(
        "Memory",
        listOf(
            "Total" to size(memory.totalBytes),
            "Available" to size(memory.availableBytes),
            "Apps closed below" to size(memory.lowThresholdBytes),
            "ARVIO" to size(memory.appBytes),
            "ARVIO Java heap" to "${size(memory.appJavaHeapUsedBytes)} of ${size(memory.appJavaHeapMaxBytes)}",
            "ARVIO native heap" to size(memory.appNativeHeapBytes),
            "Low-RAM device" to if (memory.isLowRamDevice) "Yes" else "No",
        ),
    )
    sections += ReportSection(
        "Storage",
        listOf(
            "Total" to size(storage.totalBytes),
            "Free" to size(storage.freeBytes),
            "ARVIO app" to size(storage.appCodeBytes),
            "ARVIO data" to size(storage.appDataBytes),
            "ARVIO cache" to size(storage.appCacheBytes),
        ),
    )
    sections += ReportSection(
        "Network",
        listOfNotNull(
            "Connection" to when (network.kind) {
                ConnectionKind.WIFI -> listOfNotNull("Wi-Fi", network.wifiGeneration?.let { "Wi-Fi $it" }, network.wifiBand).joinToString(", ")
                ConnectionKind.ETHERNET -> "Ethernet"
                ConnectionKind.CELLULAR -> "Mobile data"
                ConnectionKind.OTHER -> "Other"
                ConnectionKind.OFFLINE -> "Offline"
            },
            network.wifiLinkMbps?.let { "Link speed" to "$it Mb/s" },
            network.wifiRssiDbm?.let { "Signal" to "$it dBm" },
            network.localIp?.let { "Local IP" to it },
            "DNS" to network.dnsServers.joinToString(", ").ifEmpty { "—" },
            network.privateDns?.let { "Private DNS" to it },
            "VPN" to if (network.vpn) "On" else "Off",
            "Metered" to if (network.metered) "Yes" else "No",
        ),
    )
    if (speed.phase == SpeedTestPhase.DONE) {
        sections += ReportSection(
            "Speed test",
            listOfNotNull(
                speed.downloadMbps?.let { "Download" to "${mbps(it)} Mb/s" },
                speed.uploadMbps?.let { "Upload" to "${mbps(it)} Mb/s" },
                speed.pingMs?.let { "Ping" to "$it ms" },
                speed.jitterMs?.let { "Jitter" to "$it ms" },
                speed.server?.let { "Server" to "Cloudflare $it" },
            ),
        )
    }
    snapshot.media?.let { media ->
        sections += ReportSection(
            "Video decoding",
            media.video.map { video ->
                video.format.label to when (video.support) {
                    DecodeSupport.NONE -> "not supported"
                    else -> listOfNotNull(
                        if (video.support == DecodeSupport.HARDWARE) "hardware" else "software only",
                        video.maxHeight.takeIf { it > 0 }?.let { "up to ${it}p ${video.maxFps} fps" },
                    ).joinToString(", ")
                }
            } + ("Dolby Vision" to media.dolbyVisionProfiles.joinToString(", ") { "profile $it" }.ifEmpty { "not supported" }),
        )
        sections += ReportSection(
            "Audio",
            media.audio.map { audio ->
                audio.format.label to when (audio.route) {
                    AudioRoute.PASSTHROUGH -> "passthrough"
                    AudioRoute.DEVICE -> "decoded by the device"
                    AudioRoute.APP -> "decoded by ARVIO"
                    AudioRoute.NONE -> "not supported"
                }
            } + listOf(
                "Decoded surround" to "${media.maxOutputChannels} channels",
                "Audio outputs" to media.audioOutputs.joinToString(", ").ifEmpty { "—" },
            ),
        )
    }
    snapshot.app?.let { app ->
        sections += ReportSection(
            "ARVIO",
            listOfNotNull(
                "Version" to "${app.versionName} (${app.versionCode})",
                app.installer?.let { "Installed by" to it },
                app.lastUpdateMs.takeIf { it > 0 }?.let {
                    "Updated" to DateUtils.formatDateTime(context, it, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_NUMERIC_DATE)
                },
                "Optimization" to when (app.compile) {
                    CompileState.OPTIMIZED -> "Compiled ahead of time"
                    CompileState.WAITING -> "Waiting for Android to compile"
                    CompileState.NOT_OPTIMIZED -> "Not compiled"
                    CompileState.DEBUG_BUILD -> "Debug build (never compiled)"
                    CompileState.UNKNOWN -> "Not reported"
                },
            ),
        )
    }
    return sections
}

private fun reportText(sections: List<ReportSection>): String = buildString {
    appendLine("ARVIO device report")
    sections.forEach { section ->
        appendLine()
        appendLine(section.title)
        section.lines.forEach { (label, value) -> appendLine("  $label: $value") }
    }
}.trimEnd()

/**
 * Everything the monitor reads, in sections. On TV each section takes focus, so the D-pad
 * scrolls through them; Back or Close leaves.
 */
@Composable
internal fun DeviceDetailsDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val snapshot = rememberDeviceSnapshot()
    val speed by InternetSpeedTest.state.collectAsState()
    val clipboard = LocalClipboardManager.current
    val isTouch = LocalDeviceType.current.isTouchDevice()
    val firstFocus = remember { FocusRequester() }
    val sections = snapshot?.let { deviceReport(context, it, speed) }
    Dialog(onDismissRequest = onDismiss) {
      // The report is English; in a right-to-left app it would mirror its numbers and units.
      CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Surface(
            modifier = Modifier.widthIn(max = 720.dp),
            shape = RoundedCornerShape(16.dp),
            color = BackgroundElevated,
            contentColor = Color.White,
        ) {
            Column(Modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.device_report_title), fontSize = 20.sp)
                if (sections == null) {
                    Text(stringResource(R.string.device_measuring), fontSize = 14.sp, color = TextSecondary)
                } else {
                    Column(
                        Modifier.weight(1f, fill = false).heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        sections.forEachIndexed { index, section ->
                            ReportSectionCard(section, if (index == 0) Modifier.focusRequester(firstFocus) else Modifier)
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (isTouch && sections != null) {
                        Button(
                            onClick = { clipboard.setText(AnnotatedString(reportText(sections))) },
                            colors = ButtonDefaults.buttonColors(containerColor = Color.DarkGray, contentColor = Color.White),
                        ) { Text(stringResource(R.string.device_report_copy)) }
                    }
                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
                    ) { Text(stringResource(R.string.close)) }
                }
            }
        }
      }
        val ready = sections != null
        LaunchedEffect(ready) { if (ready) runCatching { firstFocus.requestFocus() } }
    }
}

@Composable
private fun ReportSectionCard(section: ReportSection, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Column(
        modifier
            .fillMaxWidth()
            .background(Color.White.copy(alpha = if (focused) 0.08f else 0.04f), RoundedCornerShape(10.dp))
            .settingsFocusOutline(focused, 10.dp)
            .focusable(interactionSource = interaction)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(section.title.uppercase(), fontSize = 12.sp, color = TextSecondary.copy(alpha = 0.7f))
        section.lines.forEach { (label, value) ->
            Row(Modifier.fillMaxWidth()) {
                Text(label, Modifier.weight(0.4f), fontSize = 14.sp, color = TextSecondary)
                Text(value, Modifier.weight(0.6f), fontSize = 14.sp, color = TextPrimary)
            }
        }
    }
}
