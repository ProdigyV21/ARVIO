package arvio.compat.ui
import platform.Foundation.NSNotificationCenter
import platform.UIKit.UIKeyboardDidHideNotification
import platform.UIKit.UIKeyboardWillShowNotification
/** Whether the keyboard is on the screen. */
object Keyboard { var visible = false; private set; init { val c = NSNotificationCenter.defaultCenter; c.addObserverForName(UIKeyboardWillShowNotification, null, null) { visible = true }; c.addObserverForName(UIKeyboardDidHideNotification, null, null) { visible = false } } }
