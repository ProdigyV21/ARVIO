package com.arflix.tv.ui.screens.player.dubbing.local

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Process
import com.arflix.tv.ui.screens.player.dubbing.DubCue
import com.arflix.tv.ui.screens.player.dubbing.DubModelState
import com.arflix.tv.ui.screens.player.dubbing.DubStudio
import kotlinx.coroutines.flow.StateFlow

/** The dub that is made on this device and costs nothing. Sideload only: Google Play allows no app that loads parts of itself later. */
internal object LocalDub {
    const val IS_AVAILABLE = true

    /** The languages it speaks, as codes. */
    val languages: List<String> get() = LocalDubModel.LANGUAGES

    /** Whether this device keeps up with a film. The others are not offered it. */
    fun isFastEnough(context: Context): Boolean {
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return false
        return isFastEnough(
            is64Bit = Process.is64Bit(),
            abi = Build.SUPPORTED_ABIS.firstOrNull().orEmpty(),
            isLowRam = manager.isLowRamDevice,
            memoryBytes = ActivityManager.MemoryInfo().also(manager::getMemoryInfo).totalMem,
        )
    }

    /**
     * A second of speech takes a Shield Pro (64-bit, 3 GB) 0.95 s of work while a film plays, and a
     * Google TV Streamer about 8 s, although that has 4 GB: TV boxes that run apps in 32 bits have
     * slow processors, and the voice's engine is at its best in 64. Its models take 0.6 GB on top of
     * the player. A 32-bit [abi] of Intel's is an emulator, as fast as the computer it runs on.
     */
    internal fun isFastEnough(is64Bit: Boolean, abi: String, isLowRam: Boolean, memoryBytes: Long): Boolean =
        (is64Bit || abi == "x86") && !isLowRam && memoryBytes >= LEAST_MEMORY

    /** Devices of 3 GB report a little less, those of 2 GB as well. */
    private const val LEAST_MEMORY = 2_560L * 1024 * 1024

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
