@file:Suppress("unused", "FunctionName")
package androidx.compose.ui.window

/** A dialog on iOS has no Android window of its own. */
interface DialogWindowProvider { val window: android.view.Window }
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
fun DialogProperties(dismissOnBackPress: Boolean = true, dismissOnClickOutside: Boolean = true, usePlatformDefaultWidth: Boolean = true, decorFitsSystemWindows: Boolean): DialogProperties =
    DialogProperties(dismissOnBackPress = dismissOnBackPress, dismissOnClickOutside = dismissOnClickOutside, usePlatformDefaultWidth = usePlatformDefaultWidth, usePlatformInsets = decorFitsSystemWindows, useSoftwareKeyboardInset = decorFitsSystemWindows)
