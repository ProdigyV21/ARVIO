package com.arflix.tv.ui.screens.downloads

import androidx.compose.runtime.Composable
import com.arflix.tv.data.download.OfflineDownload

/**
 * Offline viewing is sideload-only. The Play build never registers the Downloads route, so this
 * stub only exists to keep the shared navigation graph compiling.
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun DownloadsScreen(
    launchedOffline: Boolean = false,
    onPlay: (OfflineDownload) -> Unit = {},
    onNavigateToHome: () -> Unit = {},
    onBack: () -> Unit = {}
) = Unit
