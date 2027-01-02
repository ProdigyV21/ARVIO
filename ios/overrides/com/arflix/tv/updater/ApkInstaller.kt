package com.arflix.tv.updater

import android.content.Context
import android.content.Intent
import java.io.File

/** An app on iOS can't install its own update: the downloaded IPA goes to the tool the app was installed with (SideStore, AltStore, Feather). */
object ApkInstaller {
    const val EXTRA_WITH_DEX_METADATA = "com.arflix.tv.updater.WITH_DEX_METADATA"
    const val EXTRA_APK_PATH = "com.arflix.tv.updater.APK_PATH"
    fun canRequestPackageInstalls(context: Context): Boolean = true
    fun buildUnknownSourcesSettingsIntent(context: Context): Intent? = null
    fun checkSignatureConflict(context: Context, apkFile: File): String? = null
    fun launchInstall(context: Context, apkFile: File, withDexMetadata: Boolean = true) =
        context.startActivity(Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, android.net.Uri.fromFile(apkFile)))
}
