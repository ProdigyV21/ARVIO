package android.hardware.display
import android.view.Display
class DisplayManager { fun getDisplay(i: Int): Display? = Display.main; val displays: Array<Display> get() = arrayOf(Display.main); fun registerDisplayListener(l: DisplayListener, h: android.os.Handler?) {}; fun unregisterDisplayListener(l: DisplayListener) {}; interface DisplayListener { fun onDisplayAdded(displayId: Int); fun onDisplayRemoved(displayId: Int); fun onDisplayChanged(displayId: Int) } }
