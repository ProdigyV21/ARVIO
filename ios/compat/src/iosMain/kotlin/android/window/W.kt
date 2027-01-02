package android.window
class BackEvent(val touchX: Float = 0f, val touchY: Float = 0f, val progress: Float = 0f, val swipeEdge: Int = 0) { companion object { const val EDGE_LEFT = 0; const val EDGE_RIGHT = 1 } }
fun interface OnBackInvokedCallback { fun onBackInvoked() }
interface OnBackAnimationCallback : OnBackInvokedCallback { fun onBackStarted(backEvent: BackEvent) {}; fun onBackProgressed(backEvent: BackEvent) {}; fun onBackCancelled() {} }
/** There is no system Back key on iOS; the swipe from the edge goes through the app's own handlers. */
object OnBackInvokedDispatcher { const val PRIORITY_DEFAULT = 0; const val PRIORITY_OVERLAY = 1000000; fun registerOnBackInvokedCallback(p: Int, c: OnBackInvokedCallback) {}; fun unregisterOnBackInvokedCallback(c: OnBackInvokedCallback) {} }
