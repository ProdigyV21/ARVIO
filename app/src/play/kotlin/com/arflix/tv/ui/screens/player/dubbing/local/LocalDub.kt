package com.arflix.tv.ui.screens.player.dubbing.local

import android.content.Context
import com.arflix.tv.ui.screens.player.dubbing.DubCue
import com.arflix.tv.ui.screens.player.dubbing.DubModelState
import com.arflix.tv.ui.screens.player.dubbing.DubStudio
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Not part of the Play build: it would load its models while the app runs. */
@Suppress("UNUSED_PARAMETER")
internal object LocalDub {
    const val IS_AVAILABLE = false
    val languages: List<String> = emptyList()
    fun isFastEnough(context: Context): Boolean = false

    fun model(languageCode: String): StateFlow<DubModelState> = MutableStateFlow(DubModelState.Absent)
    fun missingMb(languageCode: String): Int = 0
    fun check(context: Context) = Unit
    fun download(context: Context, languageCode: String) = Unit
    fun cancelDownload() = Unit
    fun usedBytes(context: Context): Long = 0L
    fun delete(context: Context) = Unit

    fun studio(context: Context, languageCode: String, cues: (fromMs: Long) -> List<DubCue>): DubStudio =
        throw UnsupportedOperationException("no local dub in this build")
}
