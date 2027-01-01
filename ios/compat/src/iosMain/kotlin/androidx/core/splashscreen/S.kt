package androidx.core.splashscreen
/** iOS shows its own launch screen from the app's files. */
class SplashScreen { fun setKeepOnScreenCondition(c: () -> Boolean) {}; companion object { fun android.app.Activity.installSplashScreen() = SplashScreen() } }
