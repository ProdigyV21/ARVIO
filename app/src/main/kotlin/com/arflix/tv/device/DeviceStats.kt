package com.arflix.tv.device

import android.app.ActivityManager
import android.app.UiModeManager
import android.app.usage.StorageStatsManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.hardware.display.DisplayManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.Debug
import android.os.Environment
import android.os.PowerManager
import android.os.Process
import android.os.StatFs
import android.os.SystemClock
import android.os.storage.StorageManager
import android.view.Display
import androidx.profileinstaller.ProfileVerifier
import java.io.File
import java.net.Inet4Address

/** What kind of device this is, as far as Android lets an app tell. */
enum class DeviceKind { STREAMER, SMART_TV, TV, PHONE, TABLET }

data class DeviceIdentity(
    val kind: DeviceKind,
    val manufacturer: String,
    val model: String,
    val androidVersion: String,
    val sdk: Int,
    val securityPatch: String?,
    val chip: String,
    val abis: List<String>,
    val cpuCores: Int,
    val cpuMaxMhz: Int?,
) {
    /** "NVIDIA SHIELD Android TV", without the maker twice ("Google Pixel 8", not "Google Google Pixel 8"). */
    val displayName: String
        get() = if (model.startsWith(manufacturer, ignoreCase = true)) model
        else "${manufacturer.replaceFirstChar { it.uppercase() }} $model"
}

data class MemoryStats(
    val totalBytes: Long,
    val availableBytes: Long,
    /** Android starts closing background apps when free memory falls below this. */
    val lowThresholdBytes: Long,
    val isLow: Boolean,
    val isLowRamDevice: Boolean,
    /** What ARVIO itself takes (proportional set size), or null when not measured yet. */
    val appBytes: Long?,
    val appJavaHeapUsedBytes: Long,
    val appJavaHeapMaxBytes: Long,
    val appNativeHeapBytes: Long,
) {
    val usedBytes: Long get() = (totalBytes - availableBytes).coerceAtLeast(0L)
    val usedFraction: Float get() = if (totalBytes > 0) usedBytes.toFloat() / totalBytes else 0f
}

data class StorageStats(
    val totalBytes: Long,
    val freeBytes: Long,
    /** ARVIO's own installed code, data and cache, when Android reports them. */
    val appCodeBytes: Long?,
    val appDataBytes: Long?,
    val appCacheBytes: Long?,
) {
    val usedFraction: Float get() = if (totalBytes > 0) (totalBytes - freeBytes).toFloat() / totalBytes else 0f
    val appTotalBytes: Long? get() = if (appCodeBytes == null || appDataBytes == null) null else appCodeBytes + appDataBytes
}

enum class ConnectionKind { WIFI, ETHERNET, CELLULAR, OTHER, OFFLINE }

data class NetworkStats(
    val kind: ConnectionKind,
    val vpn: Boolean,
    val metered: Boolean,
    val wifiLinkMbps: Int?,
    val wifiRssiDbm: Int?,
    val wifiFrequencyMhz: Int?,
    /** Wi-Fi generation (4, 5, 6, 7), Android 11+ only. */
    val wifiGeneration: Int?,
    val localIp: String?,
    val dnsServers: List<String>,
    val privateDns: String?,
) {
    val wifiBand: String?
        get() = when (wifiFrequencyMhz) {
            null -> null
            in 2400..2500 -> "2.4 GHz"
            in 4900..5900 -> "5 GHz"
            in 5925..7125 -> "6 GHz"
            else -> null
        }
}

data class DisplayStats(
    val widthPx: Int,
    val heightPx: Int,
    val refreshHz: Float,
    val maxWidthPx: Int,
    val maxHeightPx: Int,
    val refreshRates: List<Float>,
    val densityDpi: Int,
    val hdrTypes: List<String>,
)

enum class CompileState { OPTIMIZED, WAITING, NOT_OPTIMIZED, DEBUG_BUILD, UNKNOWN }

data class AppStats(
    val versionName: String,
    val versionCode: Long,
    val installer: String?,
    val lastUpdateMs: Long,
    val compile: CompileState,
)

data class PowerStats(
    /** PowerManager thermal status (0 = none … 6 = shutdown), Android 10+ only. */
    val thermalStatus: Int?,
    val batteryPercent: Int?,
    val charging: Boolean?,
    val batteryTempC: Float?,
)

/** Reads everything the Device & performance settings show. Call off the main thread. */
object DeviceStats {

    fun identity(context: Context): DeviceIdentity {
        val cores = Runtime.getRuntime().availableProcessors()
        val maxKhz = (0 until cores).mapNotNull { cpu ->
            runCatching {
                File("/sys/devices/system/cpu/cpu$cpu/cpufreq/cpuinfo_max_freq").readText().trim().toInt()
            }.getOrNull()
        }.maxOrNull()
        val chip = if (Build.VERSION.SDK_INT >= 31 && Build.SOC_MODEL.isNotBlank() && Build.SOC_MODEL != Build.UNKNOWN) {
            listOf(Build.SOC_MANUFACTURER, Build.SOC_MODEL).filter { it.isNotBlank() && it != Build.UNKNOWN }.joinToString(" ")
        } else {
            Build.HARDWARE
        }
        return DeviceIdentity(
            kind = kind(context),
            manufacturer = Build.MANUFACTURER.orEmpty(),
            model = Build.MODEL.orEmpty(),
            androidVersion = Build.VERSION.RELEASE.orEmpty(),
            sdk = Build.VERSION.SDK_INT,
            securityPatch = Build.VERSION.SECURITY_PATCH.takeIf { it.isNotBlank() },
            chip = chip,
            abis = Build.SUPPORTED_ABIS.toList(),
            cpuCores = cores,
            cpuMaxMhz = maxKhz?.div(1000)?.takeIf { it > 0 },
        )
    }

    /**
     * TV or phone the same way the app decides its layout; a TV device is a
     * streaming box when it has HDMI audio out, a smart TV when it has only its own speakers.
     */
    fun kind(context: Context): DeviceKind {
        val pm = context.packageManager
        val uiMode = context.getSystemService(UiModeManager::class.java)?.currentModeType
        @Suppress("DEPRECATION")
        val television = pm.hasSystemFeature(PackageManager.FEATURE_TELEVISION)
        val tv = pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK) || television ||
            uiMode == Configuration.UI_MODE_TYPE_TELEVISION ||
            !pm.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN)
        if (!tv) {
            return if (context.resources.configuration.smallestScreenWidthDp >= 600) DeviceKind.TABLET else DeviceKind.PHONE
        }
        val outputs = runCatching {
            context.getSystemService(AudioManager::class.java)?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)?.map { it.type }
        }.getOrNull().orEmpty()
        // HDMI out first: streaming boxes such as the NVIDIA SHIELD also list a (virtual)
        // built-in speaker. A TV's own HDMI audio goes out over ARC/eARC, not TYPE_HDMI.
        return when {
            AudioDeviceInfo.TYPE_HDMI in outputs -> DeviceKind.STREAMER
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER in outputs -> DeviceKind.SMART_TV
            else -> DeviceKind.TV
        }
    }

    fun memory(context: Context, measureApp: Boolean): MemoryStats {
        val am = context.getSystemService(ActivityManager::class.java)
        val info = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(info)
        val runtime = Runtime.getRuntime()
        val appBytes = if (measureApp) {
            runCatching {
                val debug = Debug.MemoryInfo()
                Debug.getMemoryInfo(debug)
                debug.totalPss * 1024L
            }.getOrNull()
        } else null
        return MemoryStats(
            totalBytes = info.totalMem,
            availableBytes = info.availMem,
            lowThresholdBytes = info.threshold,
            isLow = info.lowMemory,
            isLowRamDevice = am?.isLowRamDevice == true,
            appBytes = appBytes,
            appJavaHeapUsedBytes = runtime.totalMemory() - runtime.freeMemory(),
            appJavaHeapMaxBytes = runtime.maxMemory(),
            appNativeHeapBytes = Debug.getNativeHeapAllocatedSize(),
        )
    }

    fun storage(context: Context, measureApp: Boolean): StorageStats {
        val stat = runCatching { StatFs(Environment.getDataDirectory().path) }.getOrNull()
        var code: Long? = null
        var data: Long? = null
        var cache: Long? = null
        if (measureApp && Build.VERSION.SDK_INT >= 26) {
            runCatching {
                val manager = context.getSystemService(StorageStatsManager::class.java)
                val stats = manager.queryStatsForPackage(StorageManager.UUID_DEFAULT, context.packageName, Process.myUserHandle())
                code = stats.appBytes
                data = stats.dataBytes
                cache = stats.cacheBytes
            }
        }
        return StorageStats(
            totalBytes = stat?.totalBytes ?: 0L,
            freeBytes = stat?.availableBytes ?: 0L,
            appCodeBytes = code,
            appDataBytes = data,
            appCacheBytes = cache,
        )
    }

    fun network(context: Context): NetworkStats {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val active = cm?.activeNetwork
        val activeCaps = active?.let { cm.getNetworkCapabilities(it) }
        val vpn = activeCaps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        // Behind a VPN the active network is the tunnel; the link under it is the one to describe.
        @Suppress("DEPRECATION")
        val underlying = if (vpn) {
            cm?.allNetworks?.firstNotNullOfOrNull { network ->
                cm.getNetworkCapabilities(network)?.takeIf {
                    !it.hasTransport(NetworkCapabilities.TRANSPORT_VPN) &&
                        it.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                }?.let { network to it }
            }
        } else null
        val network = underlying?.first ?: active
        val caps = underlying?.second ?: activeCaps
        val kind = when {
            caps == null -> ConnectionKind.OFFLINE
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> ConnectionKind.ETHERNET
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> ConnectionKind.WIFI
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> ConnectionKind.CELLULAR
            else -> ConnectionKind.OTHER
        }
        val link = network?.let { runCatching { cm.getLinkProperties(it) }.getOrNull() }
        @Suppress("DEPRECATION")
        val wifi = if (kind == ConnectionKind.WIFI) {
            runCatching { context.applicationContext.getSystemService(WifiManager::class.java)?.connectionInfo }.getOrNull()
        } else null
        return NetworkStats(
            kind = kind,
            vpn = vpn,
            metered = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == false,
            wifiLinkMbps = wifi?.linkSpeed?.takeIf { it > 0 },
            wifiRssiDbm = wifi?.rssi?.takeIf { it in -126..-1 },
            wifiFrequencyMhz = wifi?.frequency?.takeIf { it > 0 },
            wifiGeneration = if (Build.VERSION.SDK_INT >= 30) wifi?.wifiStandard?.let(::wifiGeneration) else null,
            localIp = link?.linkAddresses?.map { it.address }
                ?.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }?.hostAddress,
            dnsServers = link?.dnsServers?.mapNotNull { it.hostAddress }.orEmpty(),
            privateDns = if (Build.VERSION.SDK_INT >= 28) link?.privateDnsServerName else null,
        )
    }

    /** ScanResult.WIFI_STANDARD_* to the Wi-Fi generation people know (Wi-Fi 4/5/6/7). */
    private fun wifiGeneration(standard: Int): Int? = when (standard) {
        4 -> 4 // 802.11n
        5 -> 5 // 802.11ac
        6 -> 6 // 802.11ax
        8 -> 7 // 802.11be
        else -> null
    }

    fun display(context: Context): DisplayStats? {
        val display = context.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY) ?: return null
        val mode = display.mode
        val modes = display.supportedModes.orEmpty()
        val largest = modes.maxByOrNull { it.physicalWidth.toLong() * it.physicalHeight } ?: mode
        @Suppress("DEPRECATION")
        val hdr = if (Build.VERSION.SDK_INT >= 24) display.hdrCapabilities?.supportedHdrTypes?.toList().orEmpty() else emptyList()
        return DisplayStats(
            widthPx = mode.physicalWidth,
            heightPx = mode.physicalHeight,
            refreshHz = mode.refreshRate,
            maxWidthPx = largest.physicalWidth,
            maxHeightPx = largest.physicalHeight,
            refreshRates = modes.filter { it.physicalWidth == mode.physicalWidth && it.physicalHeight == mode.physicalHeight }
                .map { it.refreshRate }.distinctBy { (it * 100).toInt() }.sorted(),
            densityDpi = context.resources.displayMetrics.densityDpi,
            hdrTypes = hdr.mapNotNull { type ->
                when (type) {
                    1 -> "Dolby Vision"
                    2 -> "HDR10"
                    3 -> "HLG"
                    4 -> "HDR10+"
                    else -> null
                }
            }.distinct(),
        )
    }

    fun app(context: Context): AppStats {
        val pm = context.packageManager
        val info = runCatching { pm.getPackageInfo(context.packageName, 0) }.getOrNull()
        @Suppress("DEPRECATION")
        val installer = runCatching {
            if (Build.VERSION.SDK_INT >= 30) pm.getInstallSourceInfo(context.packageName).installingPackageName
            else pm.getInstallerPackageName(context.packageName)
        }.getOrNull()
        @Suppress("DEPRECATION")
        val versionCode = info?.let {
            if (Build.VERSION.SDK_INT >= 28) it.longVersionCode else it.versionCode.toLong()
        } ?: 0L
        return AppStats(
            versionName = info?.versionName.orEmpty(),
            versionCode = versionCode,
            installer = installer,
            lastUpdateMs = info?.lastUpdateTime ?: 0L,
            compile = compileState(context),
        )
    }

    /**
     * Whether Android has compiled ARVIO ahead of time with its startup and scrolling profile.
     * Until it has, the app runs partly interpreted: Home and other lists scroll noticeably slower.
     */
    private fun compileState(context: Context): CompileState {
        if (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) return CompileState.DEBUG_BUILD
        if (Build.VERSION.SDK_INT < 28) return CompileState.UNKNOWN
        return runCatching {
            val status = ProfileVerifier.writeProfileVerification(context)
            when {
                status.isCompiledWithProfile -> CompileState.OPTIMIZED
                status.hasProfileEnqueuedForCompilation() -> CompileState.WAITING
                status.profileInstallResultCode == ProfileVerifier.CompilationStatus.RESULT_CODE_NO_PROFILE -> CompileState.NOT_OPTIMIZED
                else -> CompileState.UNKNOWN
            }
        }.getOrDefault(CompileState.UNKNOWN)
    }

    fun power(context: Context): PowerStats {
        val thermal = if (Build.VERSION.SDK_INT >= 29) {
            runCatching { context.getSystemService(PowerManager::class.java)?.currentThermalStatus }.getOrNull()
        } else null
        val battery = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val present = battery?.getBooleanExtra(BatteryManager.EXTRA_PRESENT, false) == true
        val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val status = battery?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val temp = battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE) ?: Int.MIN_VALUE
        return PowerStats(
            thermalStatus = thermal,
            batteryPercent = if (present && level >= 0 && scale > 0) level * 100 / scale else null,
            charging = if (present) status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL else null,
            batteryTempC = if (present && temp != Int.MIN_VALUE) temp / 10f else null,
        )
    }

    fun uptimeMs(): Long = SystemClock.elapsedRealtime()
}
