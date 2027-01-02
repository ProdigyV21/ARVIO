@file:Suppress("unused", "UNUSED_PARAMETER", "FunctionName")
package androidx.compose.ui.text

/** Only Android adds room above and below its letters; here there is none to take away. */
fun PlatformTextStyle(includeFontPadding: Boolean): PlatformTextStyle = PlatformTextStyle(null, null)
