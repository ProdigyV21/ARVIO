package com.arflix.tv.ui.screens.settings

import android.content.Context
import android.text.format.Formatter
import androidx.annotation.StringRes
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arflix.tv.R
import com.arflix.tv.data.repository.IptvRepository
import com.arflix.tv.player.cache.PlaybackCache
import com.arflix.tv.recording.LiveRecordingStore
import com.arflix.tv.ui.screens.player.dubbing.DubShelf
import com.arflix.tv.ui.screens.player.dubbing.local.LocalDub
import com.arflix.tv.ui.theme.BackgroundElevated
import com.arflix.tv.ui.theme.MotionDialog as Dialog
import java.io.File

/** The parts of ARVIO's storage the overview shows, in display order. */
enum class StoragePart(
    @StringRes val label: Int,
    @StringRes val description: Int,
    val clearable: Boolean = true,
    /** Cannot simply be downloaded again, so it takes a second press. */
    val asksFirst: Boolean = false,
    val isShown: Boolean = true,
) {
    GUIDE(R.string.storage_part_guide, R.string.storage_part_guide_desc),
    CHANNELS(R.string.storage_part_channels, R.string.storage_part_channels_desc),
    RECORDINGS(R.string.storage_part_recordings, R.string.storage_part_recordings_desc, asksFirst = true),
    PLAYBACK_CACHE(R.string.storage_part_playback, R.string.storage_part_playback_desc),
    OTHER_CACHE(R.string.storage_part_other_cache, R.string.storage_part_other_cache_desc),
    DUB_VOICES(R.string.storage_part_dub_voices, R.string.storage_part_dub_voices_desc, isShown = LocalDub.IS_AVAILABLE),
    DUBS(R.string.storage_part_dubs, R.string.storage_part_dubs_desc, asksFirst = true),
    OTHER_DATA(R.string.storage_part_other_data, R.string.storage_part_other_data_desc, clearable = false),
}

data class StorageUsage(val bytes: Map<StoragePart, Long>, val freeBytes: Long) {
    val totalBytes: Long get() = bytes.values.sum()
}

/** Measures and clears what ARVIO keeps on this device. Call off the main thread. */
internal object AppStorageUsage {
    /** Cache folders that belong to a part of their own, or are in use while playing. */
    private val OWN_CACHE_DIRS = setOf("media3_playback_cache", "live_timeshift")
    /** Cache folders that are safe to delete while the app runs. */
    private val DISPOSABLE_CACHE_DIRS = listOf("updates", "seek_previews", "matched_subs")

    fun measure(context: Context, iptv: IptvRepository): StorageUsage {
        val app = context.applicationContext
        val guide = iptv.guideStorageBytes()
        val channels = iptv.channelStorageBytes()
        val recordings = LiveRecordingStore.diskBytes(app)
        val playback = PlaybackCache.usedBytes(app)
        val cacheDirs = listOfNotNull(app.cacheDir, runCatching { app.externalCacheDir }.getOrNull())
        val cache = cacheDirs.sumOf { dir ->
            dir.listFiles().orEmpty().filter { it.name !in OWN_CACHE_DIRS }.sumOf { bytesOf(it) }
        } + bytesOf(File(app.cacheDir, "live_timeshift"))
        val dubVoices = LocalDub.usedBytes(app)
        val dubs = bytesOf(DubShelf.directory(app))
        // Everything else the app keeps: settings, accounts, add-ons, other databases.
        val dataDir = app.filesDir.parentFile
        val excluded = setOfNotNull(app.cacheDir.absolutePath, app.codeCacheDir.absolutePath, "lib")
        val internal = dataDir?.listFiles().orEmpty()
            .filter { it.absolutePath !in excluded && it.name !in excluded }
            .sumOf { bytesOf(it) }
        val external = runCatching { app.getExternalFilesDir(null) }.getOrNull()?.let(::bytesOf) ?: 0L
        val other = (internal + external - guide - channels - recordings - dubVoices - dubs).coerceAtLeast(0L)
        val free = runCatching { app.filesDir.usableSpace }.getOrDefault(0L)
        return StorageUsage(
            bytes = linkedMapOf(
                StoragePart.GUIDE to guide,
                StoragePart.CHANNELS to channels,
                StoragePart.RECORDINGS to recordings,
                StoragePart.PLAYBACK_CACHE to playback,
                StoragePart.OTHER_CACHE to cache,
                StoragePart.DUB_VOICES to dubVoices,
                StoragePart.DUBS to dubs,
                StoragePart.OTHER_DATA to other,
            ),
            freeBytes = free,
        )
    }

    @OptIn(coil.annotation.ExperimentalCoilApi::class)
    suspend fun clear(context: Context, iptv: IptvRepository, part: StoragePart) {
        val app = context.applicationContext
        when (part) {
            StoragePart.GUIDE -> iptv.clearGuideStorage()
            StoragePart.CHANNELS -> iptv.clearChannelStorage()
            StoragePart.RECORDINGS -> LiveRecordingStore.deleteFinished(app)
            StoragePart.PLAYBACK_CACHE -> runCatching { PlaybackCache.clear(app) }
            StoragePart.OTHER_CACHE -> {
                runCatching { com.arflix.tv.music.MusicAudioCache.clear(app) }
                runCatching { coil.Coil.imageLoader(app).diskCache?.clear() }
                DISPOSABLE_CACHE_DIRS.forEach { name ->
                    File(app.cacheDir, name).listFiles()?.forEach { runCatching { it.deleteRecursively() } }
                }
            }
            StoragePart.DUB_VOICES -> LocalDub.delete(app)
            StoragePart.DUBS -> DubShelf(DubShelf.directory(app)).clear()
            StoragePart.OTHER_DATA -> Unit
        }
        if (part == StoragePart.GUIDE || part == StoragePart.CHANNELS) {
            runCatching { iptv.runStorageMaintenance(force = true) }
        }
    }

    private fun bytesOf(file: File): Long = runCatching {
        if (file.isFile) file.length()
        else file.walkTopDown().onFail { _, _ -> }.filter { it.isFile }.sumOf { it.length() }
    }.getOrDefault(0L)
}

/** A button whose focus is easy to see from the sofa: white when focused, grey otherwise. */
@Composable
private fun StorageButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    danger: Boolean = false,
    content: @Composable () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        interactionSource = interaction,
        colors = ButtonDefaults.buttonColors(
            containerColor = when {
                focused -> Color.White
                danger -> Color(0xFFB3261E)
                else -> Color(0xFF3A3A3A)
            },
            contentColor = if (focused) Color.Black else Color.White,
            disabledContainerColor = Color(0xFF2A2A2A),
            disabledContentColor = Color.White.copy(alpha = 0.35f),
        ),
    ) { content() }
}

/** Settings > Storage: what each part takes, with a clear button per part. */
@Composable
internal fun StorageOverviewDialog(
    usage: StorageUsage?,
    clearing: StoragePart?,
    onClear: (StoragePart) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val firstFocus = remember { FocusRequester() }
    var toConfirm by remember { mutableStateOf<StoragePart?>(null) }
    // The toast sits behind the dialog, so the dialog confirms a finished clear itself.
    var lastCleared by remember { mutableStateOf<StoragePart?>(null) }
    var previousClearing by remember { mutableStateOf<StoragePart?>(null) }
    LaunchedEffect(clearing) {
        if (clearing == null && previousClearing != null) lastCleared = previousClearing
        previousClearing = clearing
    }
    fun size(bytes: Long) = Formatter.formatShortFileSize(context, bytes)
    // Focus the first part that can be cleared; a disabled button cannot take focus.
    val focusPart = usage?.let { u -> StoragePart.entries.firstOrNull { it.clearable && (u.bytes[it] ?: 0L) > 0L } }
        ?.takeIf { clearing == null }
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.widthIn(max = 640.dp),
            shape = RoundedCornerShape(16.dp),
            color = BackgroundElevated,
            contentColor = Color.White,
        ) {
            Column(Modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.storage_overview), fontSize = 20.sp)
                Text(
                    if (usage == null) stringResource(R.string.storage_measuring)
                    else stringResource(R.string.storage_overview_summary, size(usage.totalBytes), size(usage.freeBytes)),
                    fontSize = 14.sp,
                    color = Color.White.copy(alpha = 0.7f),
                )
                lastCleared?.let { part ->
                    Text(
                        stringResource(R.string.storage_cleared, stringResource(part.label)),
                        fontSize = 14.sp,
                        color = Color(0xFF81C995),
                    )
                }
                Column(
                    Modifier.weight(1f, fill = false).heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    StoragePart.entries.filter { it.isShown }.forEach { part ->
                        val bytes = usage?.bytes?.get(part)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(part.label), fontSize = 16.sp)
                                Text(
                                    stringResource(part.description),
                                    fontSize = 12.sp,
                                    color = Color.White.copy(alpha = 0.6f),
                                    maxLines = 4,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text(bytes?.let(::size) ?: "…", fontSize = 15.sp)
                            if (part.clearable) {
                                val confirming = part == toConfirm
                                StorageButton(
                                    onClick = {
                                        if (part.asksFirst && !confirming) {
                                            toConfirm = part
                                        } else {
                                            toConfirm = null
                                            onClear(part)
                                        }
                                    },
                                    enabled = usage != null && clearing == null && (bytes ?: 0L) > 0L,
                                    modifier = if (part == focusPart) Modifier.focusRequester(firstFocus) else Modifier,
                                    danger = confirming,
                                ) {
                                    Text(
                                        stringResource(
                                            when {
                                                clearing == part -> R.string.storage_clearing
                                                confirming -> R.string.storage_clear_confirm
                                                else -> R.string.storage_clear
                                            }
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
                StorageButton(
                    onClick = onDismiss,
                    modifier = if (focusPart == null) Modifier.focusRequester(firstFocus) else Modifier,
                ) { Text(stringResource(R.string.close)) }
            }
        }
        LaunchedEffect(focusPart, clearing) { runCatching { firstFocus.requestFocus() } }
    }
}
