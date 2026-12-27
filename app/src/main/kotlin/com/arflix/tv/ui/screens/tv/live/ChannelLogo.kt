package com.arflix.tv.ui.screens.tv.live

import com.arflix.tv.util.replaceLiteral

import android.util.Base64
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import java.nio.charset.StandardCharsets
import com.arflix.tv.data.repository.ChannelLogoDirectory
import kotlinx.coroutines.CancellationException

/**
 * Typographic channel logo placeholder. Variant chosen by first char-code % 3.
 * Real `logoUrl` loads over Coil when present; this placeholder always renders
 * underneath so a missing/slow image doesn't leave a blank box.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun ChannelLogo(
    channel: EnrichedChannel,
    size: Dp,
    modifier: Modifier = Modifier,
    contentPadding: Dp = (size.value / 7f).coerceIn(4f, 8f).dp,
    showPlaceholder: Boolean = true,
) {
    val initials = remember(channel.name) { initialsFor(channel.name) }
    val variant = (channel.name.firstOrNull()?.code ?: 0) % 3
    val context = LocalContext.current
    val fallbackEnabled by remember(context) { ChannelLogoDirectory.fallbackEnabled(context) }.collectAsState()
    val density = LocalDensity.current
    val providerUrl = remember(channel.logo) { safeChannelLogoUrl(channel.logo) }
    var failed by remember(channel.id, providerUrl, fallbackEnabled) { mutableStateOf(emptySet<String>()) }
    var alternatives by remember(channel.id, providerUrl) { mutableStateOf(emptyList<String>()) }
    LaunchedEffect(channel.id, channel.source.epgId, channel.source.tvgName, channel.source.name, providerUrl, fallbackEnabled, failed) {
            if (!fallbackEnabled || (providerUrl != null && providerUrl !in failed)) {
                alternatives = emptyList()
                return@LaunchedEffect
            }
            alternatives = try {
                ChannelLogoDirectory.candidates(context, channel.source.epgId, channel.source.name, channel.source.tvgName)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                emptyList()
            }
    }
    val logoUrl = selectChannelLogo(providerUrl, alternatives, fallbackEnabled, failed, FailedChannelLogos::contains)
    var showFallback by remember(channel.id, logoUrl) { mutableStateOf(true) }
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape((size.value / 5.5f).dp))
            .background(if (showPlaceholder && logoUrl.isNullOrBlank()) LiveColors.PanelRaised else Color.Transparent),
        contentAlignment = Alignment.Center,
    ) {
        if (showPlaceholder && showFallback) {
            when (variant) {
                0 -> Text(
                    initials,
                    style = LiveType.ChannelName.copy(
                        color = LiveColors.FgDim,
                        fontSize = (size.value * 0.34f).sp,
                        fontWeight = FontWeight.W700,
                        letterSpacing = 0.sp,
                    ),
                )
                1 -> Text(
                    initials,
                    style = LiveType.ChannelName.copy(
                        color = LiveColors.FgDim,
                        fontSize = (size.value * 0.32f).sp,
                        fontWeight = FontWeight.W600,
                        letterSpacing = 0.sp,
                    ),
                )
                else -> Text(
                    initials,
                    style = LiveType.ChannelName.copy(
                        color = LiveColors.FgDim,
                        fontSize = (size.value * 0.33f).sp,
                        fontWeight = FontWeight.W600,
                        letterSpacing = 0.sp,
                    ),
                )
            }
        }
        if (!logoUrl.isNullOrBlank()) {
            val logoRequest = remember(logoUrl, providerUrl, size, density) {
                val px = with(density) { size.roundToPx() }.coerceAtLeast(1)
                ImageRequest.Builder(context)
                    .data(logoUrl)
                    .apply {
                        // Wikimedia rejects the generic okhttp agent. Identify fallback requests,
                        // while leaving provider-specific image requests unchanged.
                        if (logoUrl != providerUrl) setHeader("User-Agent", "ARVIO/${com.arflix.tv.BuildConfig.VERSION_NAME} (https://arvio.tv)")
                    }
                    .size(px, px)
                    .precision(Precision.INEXACT)
                    .allowHardware(true)
                    .crossfade(false)
                    .memoryCacheKey("$logoUrl|${px}x$px")
                    .placeholderMemoryCacheKey("$logoUrl|${px}x$px")
                    .build()
            }
            key(channel.id, logoUrl) { AsyncImage(
                model = logoRequest,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                onSuccess = { showFallback = false },
                onError = {
                    if (logoUrl != providerUrl) FailedChannelLogos.add(logoUrl)
                    failed = failed + logoUrl
                    showFallback = true
                },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(contentPadding),
            ) }
        }
    }
}

/** Bound failed-image retries when virtualized rows leave and re-enter the screen. */
internal fun selectChannelLogo(
    providerUrl: String?,
    alternatives: List<String>,
    fallbackEnabled: Boolean,
    failed: Set<String>,
    failedFallback: (String) -> Boolean,
): String? {
    if (providerUrl != null && providerUrl !in failed) return providerUrl
    return if (fallbackEnabled) alternatives.firstOrNull { it !in failed && !failedFallback(it) } else null
}

internal object FailedChannelLogos {
    private val failures = LinkedHashMap<String, Long>()
    @Synchronized fun contains(url: String): Boolean {
        val at = failures[url] ?: return false
        if (android.os.SystemClock.elapsedRealtime() - at < 600_000L) return true
        failures.remove(url)
        return false
    }
    @Synchronized fun add(url: String) {
        failures[url] = android.os.SystemClock.elapsedRealtime()
        while (failures.size > 1024) failures.remove(failures.keys.first())
    }
}

private val channelNameBracketed = Regex("[(\\[{][^)\\]}]*[)\\]}]?")
private val channelNameSeparators = Regex("[^\\p{L}\\p{N}]+")

internal fun initialsFor(name: String): String {
    // "BVN (Europe)" or "NPO 1 [HD]": bracketed tags and punctuation are not part of the name,
    // so they must never end up in the placeholder ("B(").
    val withoutTags = name.replaceLiteral(channelNameBracketed, " ").trim()
    val source = withoutTags.ifEmpty { name }
    val parts = source.split(channelNameSeparators).filter { it.isNotEmpty() }
    return when (parts.size) {
        0 -> "??"
        1 -> parts[0].take(2).uppercase()
        else -> (parts[0].first().toString() + parts[1].first().toString()).uppercase()
    }
}

internal fun safeChannelLogoUrl(raw: String?): String? {
    val trimmed = raw?.trim().orEmpty()
    if (trimmed.isBlank()) return null
    val normalized = when {
        trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true) -> trimmed
        trimmed.startsWith("//") -> "https:$trimmed"
        else -> decodeLegacyLogoUrl(trimmed)
    } ?: return null
    return normalized.takeIf {
        it.startsWith("http://", ignoreCase = true) ||
            it.startsWith("https://", ignoreCase = true)
    }
}

private fun decodeLegacyLogoUrl(value: String): String? {
    if (value.length < 12 || value.any { it.isWhitespace() }) return null
    return listOf(Base64.DEFAULT, Base64.URL_SAFE or Base64.NO_WRAP)
        .asSequence()
        .mapNotNull { flags ->
            runCatching { String(Base64.decode(value, flags), StandardCharsets.UTF_8).trim() }.getOrNull()
        }
        .firstOrNull { decoded ->
            decoded.startsWith("http://", ignoreCase = true) ||
                decoded.startsWith("https://", ignoreCase = true)
        }
}

/** Small dot + label pair used in EPG rows. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun SmallTag(text: String, color: Color = LiveColors.FgDim) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(LiveColors.Panel),
    ) {
        Text(
            text = text,
            style = LiveType.Badge.copy(color = color),
            modifier = Modifier.clip(RoundedCornerShape(8.dp)),
        )
    }
}
