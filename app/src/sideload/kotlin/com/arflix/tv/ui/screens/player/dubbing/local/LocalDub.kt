package com.arflix.tv.ui.screens.player.dubbing.local

import android.content.Context
import com.arflix.tv.ui.screens.player.dubbing.DubCue
import com.arflix.tv.ui.screens.player.dubbing.DubModelState
import com.arflix.tv.ui.screens.player.dubbing.DubStudio
import kotlinx.coroutines.flow.StateFlow

/** The dub that is made on this device and costs nothing. Sideload only: Google Play allows no app that loads parts of itself later. */
internal object LocalDub {
    const val IS_AVAILABLE = true

    /** How far the download is that it needs once. */
    val model: StateFlow<DubModelState> get() = LocalDubModel.state
    val sizeMb: Int get() = LocalDubModel.megabytes(LocalDubModel.missingBytes)

    /** The voices speak more languages, but only Hebrew can be prepared for them here. */
    fun speaks(languageCode: String): Boolean = languageCode == "he"

    /** Looks at the disk. */
    fun check(context: Context) = LocalDubModel.check(context)
    fun download(context: Context) = LocalDubModel.download(context)
    fun cancelDownload() = LocalDubModel.cancel()

    fun studio(context: Context, cues: (fromMs: Long) -> List<DubCue>): DubStudio =
        LocalDubStudio(LocalDubModel.directory(context), cues)
}
