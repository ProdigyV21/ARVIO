package androidx.core.splashscreen

import android.app.Activity

/** iOS shows its own launch screen; it goes away when the first picture is there. */
class SplashScreen private constructor() {
    fun interface KeepOnScreenCondition { fun shouldKeepOnScreen(): Boolean }
    fun setKeepOnScreenCondition(condition: KeepOnScreenCondition) { keep = condition }
    companion object {
        /** True while the app asks to keep the launch screen. */
        var keep: KeepOnScreenCondition? = null
        fun Activity.installSplashScreen(): SplashScreen = SplashScreen()
    }
}
