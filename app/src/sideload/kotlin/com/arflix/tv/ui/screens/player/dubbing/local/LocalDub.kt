package com.arflix.tv.ui.screens.player.dubbing.local

import android.content.Context
import com.arflix.tv.ui.screens.player.dubbing.DubCue
import com.arflix.tv.ui.screens.player.dubbing.DubModelState
import com.arflix.tv.ui.screens.player.dubbing.DubStudio
import kotlinx.coroutines.flow.StateFlow

/** The dub that is made on this device and costs nothing. Sideload only: Google Play allows no app that loads parts of itself later. */
internal object LocalDub {
    const val IS_AVAILABLE = true

    /** The languages it speaks, as codes. */
    val languages: List<String> get() = LocalDubModel.LANGUAGES

    /** How far the download is that a language needs once, and how much of it is missing. */
    fun model(languageCode: String): StateFlow<DubModelState> = LocalDubModel.state(languageCode)
    fun missingMb(languageCode: String): Int = LocalDubModel.missingMb(languageCode)

    /** Looks at the disk. */
    fun check(context: Context) = LocalDubModel.check(context)
    fun download(context: Context, languageCode: String) = LocalDubModel.download(context, languageCode)
    fun cancelDownload() = LocalDubModel.cancel()

    /** What the downloads of all languages take on this device. */
    fun usedBytes(context: Context): Long = LocalDubModel.usedBytes(context)

    /** Deletes them. Not for the main thread. */
    fun delete(context: Context) = LocalDubModel.delete(context)

    fun studio(context: Context, languageCode: String, cues: (fromMs: Long) -> List<DubCue>): DubStudio =
        LocalDubStudio(LocalDubModel.directory(context), languageCode, cues)
}
