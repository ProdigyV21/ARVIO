package com.arflix.tv.cast

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arflix.tv.ui.theme.MotionDialog as Dialog
import androidx.mediarouter.media.MediaRouter
import androidx.compose.material3.Text
import androidx.compose.ui.res.stringResource
import com.arflix.tv.R
import com.arflix.tv.remote.RemoteTv
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

private sealed class CastTarget {
    abstract val key: String
    abstract val name: String
    abstract val detail: String
    data class Google(val route: MediaRouter.RouteInfo) : CastTarget() {
        override val key get() = "gc:" + route.id
        override val name: String get() = route.name
        override val detail get() = "Google Cast"
    }
    data class Dlna(val device: DlnaDevice) : CastTarget() {
        override val key get() = "dlna:" + device.id
        override val name get() = device.friendlyName
        override val detail get() = listOf("DLNA", device.manufacturer, device.modelName)
            .filter { it.isNotBlank() }.distinct().joinToString(" · ")
    }
    data class Arvio(val tv: RemoteTv) : CastTarget() {
        override val key get() = "arvio:" + tv.name
        override val name get() = tv.name
        override val detail get() = "ARVIO"
    }
}

/**
 * One chooser for every TV on the local network — Google Cast devices
 * (through MediaRouter, when Google Play services is present) and DLNA/UPnP renderers.
 *
 * [canCast] is checked before a device is selected, so a source that only plays through
 * the phone never opens a cast session at all (the player would already be paused by then).
 */
@Composable
fun CastDeviceChooserDialog(
    castManager: CastManager,
    canCast: () -> Boolean = { true },
    /** Paired TVs that run ARVIO: they play the title themselves, from their own sources. */
    arvioTvs: List<RemoteTv> = emptyList(),
    onArvioTv: (RemoteTv) -> Unit = {},
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val googleTargets = remember { mutableStateListOf<CastTarget.Google>() }
    val dlnaTargets = remember { mutableStateListOf<CastTarget.Dlna>() }
    var scanning by remember { mutableStateOf(true) }
    var scanRound by remember { mutableIntStateOf(0) }
    val googleCastReady by castManager.googleCastReady.collectAsState()

    // Google Cast routes via MediaRouter (active scan while the dialog is open).
    // Readiness is observed rather than read once: CastContext starts asynchronously,
    // so opening the chooser shortly after the player starts must still attach the callback.
    DisposableEffect(googleCastReady) {
        val router = runCatching { MediaRouter.getInstance(context) }.getOrNull()
        val selector = castManager.getRouteSelector()
        var registered: MediaRouter.Callback? = null
        fun refresh() {
            val r = router ?: return
            googleTargets.clear()
            r.routes
                .filter { !it.isDefaultOrBluetooth && it.isEnabled && it.matchesSelector(selector) }
                .forEach { googleTargets.add(CastTarget.Google(it)) }
        }
        if (googleCastReady && router != null) {
            val callback = object : MediaRouter.Callback() {
                override fun onRouteAdded(router: MediaRouter, route: MediaRouter.RouteInfo) = refresh()
                override fun onRouteRemoved(router: MediaRouter, route: MediaRouter.RouteInfo) = refresh()
                override fun onRouteChanged(router: MediaRouter, route: MediaRouter.RouteInfo) = refresh()
            }
            registered = callback
            router.addCallback(selector, callback, MediaRouter.CALLBACK_FLAG_PERFORM_ACTIVE_SCAN)
            refresh()
        }
        onDispose { registered?.let { runCatching { router?.removeCallback(it) } } }
    }

    // DLNA renderers via SSDP. Cancelling this effect (dialog dismissed) stops the scan
    // instead of leaving the socket and multicast lock behind for the full receive window.
    LaunchedEffect(scanRound) {
        scanning = true
        withContext(Dispatchers.IO) {
            DlnaDiscovery.discover(
                context,
                timeoutMs = 6_000L,
                shouldStop = { !isActive },
            ) { device ->
                val target = CastTarget.Dlna(device)
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    if (dlnaTargets.none { it.key == target.key }) dlnaTargets.add(target)
                }
            }
        }
        scanning = false
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF1C1C1E))
                .padding(vertical = 18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.cast_chooser_title),
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                if (scanning) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = Color.White
                    )
                } else {
                    Text(
                        text = stringResource(R.string.cast_chooser_search_again),
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { scanRound++ }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            val all: List<CastTarget> = arvioTvs.map(CastTarget::Arvio) + googleTargets + dlnaTargets
            if (all.isEmpty()) {
                Text(
                    text = if (scanning) stringResource(R.string.cast_chooser_searching)
                    else stringResource(R.string.cast_chooser_none_found),
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = 14.sp,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
                )
            } else {
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                    items(all, key = { it.key }) { target ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (target is CastTarget.Arvio) {
                                        onArvioTv(target.tv)
                                        onDismiss()
                                        return@clickable
                                    }
                                    if (!canCast()) {
                                        castManager.reportLocalSource()
                                        onDismiss()
                                        return@clickable
                                    }
                                    when (target) {
                                        is CastTarget.Google -> runCatching {
                                            MediaRouter.getInstance(context).selectRoute(target.route)
                                        }
                                        is CastTarget.Dlna -> castManager.connectDlna(target.device)
                                        is CastTarget.Arvio -> Unit
                                    }
                                    onDismiss()
                                }
                                .padding(horizontal = 20.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Icon(
                                imageVector = if (target is CastTarget.Google) Icons.Default.Cast else Icons.Default.Tv,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(24.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = target.name,
                                    color = Color.White,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = target.detail,
                                    color = Color.White.copy(alpha = 0.55f),
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
            Text(
                text = stringResource(R.string.cast_chooser_cancel),
                color = Color.White.copy(alpha = 0.8f),
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .align(Alignment.End)
                    .padding(end = 12.dp, top = 6.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onDismiss)
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            )
        }
    }
}
