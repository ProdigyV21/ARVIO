package arvio.shell

import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.LocalCompatNavigationEventDispatcherOwner
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.ComposeUIViewController
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import arvio.compat.host.Hosts
import arvio.compat.player.Players
import com.arflix.tv.ArflixApplication
import com.arflix.tv.MainActivity
import com.arflix.tv.generated.HiltGraph
import com.arflix.tv.generated.registerGsonModels
import com.arflix.tv.generated.registerRetrofitServices
import kotlin.reflect.KClass
import kotlinx.coroutines.delay
import platform.UIKit.UIApplication
import platform.UIKit.UIViewController

/** What iOS does when the app asks for it. */
interface ShellHost {
    /** How the screen may turn: an Android screenOrientation number, -1 for every way. */
    fun orientation(wanted: Int)
    /** The clock and battery line, and the line at the bottom, go away for a film. */
    fun bars(hidden: Boolean)
    /** The first picture is there: the launch screen can go. */
    fun ready()
}

/** One of the app's screens, each an activity on Android. */
internal class Screen(val make: () -> ComponentActivity) {
    var activity by mutableStateOf<ComponentActivity?>(null)
    var saved = SaveableStateRegistry(null) { true }
    fun build(intent: Intent?) {
        val old = activity
        val a = make()
        if (intent != null) a.intent = intent else if (old != null) a.intent = old.intent
        if (old != null) {
            saved = SaveableStateRegistry(saved.performSave()) { true }
            a.kept = old.kept
            old.isChangingConfigurations = true
        }
        a.closed = { Shell.close(this) }
        a.remake = { Shell.later { if (activity === a) { build(null) } } }
        a.shellCreate(Shell.app)
        activity = a
        if (Shell.started) a.shellStart()
        if (Shell.resumed) a.shellResume()
        old?.let { if (Shell.resumed) it.shellPause(); if (Shell.started) it.shellStop(); it.shellDestroy() }
    }
}

object Shell {
    internal lateinit var app: ArflixApplication
    private var host: ShellHost? = null
    private val screens = mutableStateListOf<Screen>()
    internal var started = false
    internal var resumed = false

    internal fun later(f: () -> Unit) { android.os.Handler(android.os.Looper.getMainLooper()).post(f) }

    /** Once, when the app starts. The engines are C libraries that Swift brings along; without one its part of the app is off. */
    fun start(host: ShellHost, player: arvio.compat.player.MpvHost?, telegram: arvio.compat.host.TelegramHost?, onnx: arvio.compat.host.OnnxHost?, speech: arvio.compat.host.SpeechHost?, frames: arvio.compat.host.FrameHost?, sound: arvio.compat.host.SoundTapHost?, words: arvio.compat.host.WordsHost?, pip: arvio.compat.player.PipHost?) {
        this.host = host
        Players.host = player
        Hosts.telegram = telegram; Hosts.onnx = onnx; Hosts.speech = speech; Hosts.frames = frames; Hosts.sound = sound; Hosts.words = words
        small = pip
        Players.pip = pip
        android.app.Pip.enter = { Players.showing()?.let { pip?.start(it) } == true }
        registerGsonModels(arvio.compat.gson.ModelRegistry)
        registerRetrofitServices()
        arvio.compat.di.Di.graph = HiltGraph
        workers()
        services()
        android.content.Links.screens = { i -> open(i) }
        android.app.Orientation.listener = { host.orientation(it) }
        androidx.core.view.SystemBars.listener = { host.bars(it) }
        android.view.LayoutInflater.makers[com.arflix.tv.R.layout.trailer_player_view] = { c ->
            androidx.media3.ui.PlayerView(c).also { it.useController = false }
        }
        app = ArflixApplication()
        HiltGraph.app = app
        HiltGraph.inject(app)
        app.start()
        androidx.work.WorkManager.getInstance(app).resume()
        push(Screen { MainActivity().also { HiltGraph.inject(it) } }, null)
    }

    private fun workers() {
        for (k in listOf<KClass<*>>(
            com.arflix.tv.worker.CloudSyncWorker::class, com.arflix.tv.worker.CalendarReminderWorker::class, com.arflix.tv.worker.TraktSyncWorker::class,
            com.arflix.tv.worker.MediaDownloadWorker::class, com.arflix.tv.recording.LiveRecordingWakeWorker::class,
        )) androidx.work.WorkManager.names[k.simpleName!!] = k
        androidx.work.WorkManager.plain[com.arflix.tv.worker.TraktSyncWorker::class] = { c, p -> com.arflix.tv.worker.TraktSyncWorker(c, p) }
    }

    private fun services() {
        val s = android.content.Services.services
        s[com.arflix.tv.music.MusicPlaybackService::class] = { com.arflix.tv.music.MusicPlaybackService() }
        s[com.arflix.tv.recording.LiveRecordingService::class] = { com.arflix.tv.recording.LiveRecordingService().also { HiltGraph.inject(it) } }
        s[com.arflix.tv.remote.PhoneRemoteService::class] = { com.arflix.tv.remote.PhoneRemoteService() }
    }

    private fun open(i: Intent): Boolean {
        val top = screens.lastOrNull()
        when (i.target) {
            MainActivity::class.java -> { while (screens.size > 1) close(screens.last()); screens.firstOrNull()?.activity?.shellIntent(i) }
            com.arflix.tv.remote.PhoneRemoteActivity::class.java -> if (top?.activity is com.arflix.tv.remote.PhoneRemoteActivity) top.activity!!.shellIntent(i) else push(Screen { com.arflix.tv.remote.PhoneRemoteActivity() }, i)
            else -> return false
        }
        return true
    }

    private fun push(s: Screen, i: Intent?) {
        screens.lastOrNull()?.activity?.let { if (resumed) it.shellPause() }
        s.build(i)
        screens.add(s)
    }

    internal fun close(s: Screen) {
        // iOS apps don't end themselves, so the first screen stays.
        if (s === screens.firstOrNull()) return
        later {
            if (!screens.remove(s)) return@later
            s.activity?.let { if (resumed) it.shellPause(); if (started) it.shellStop(); it.shellDestroy() }
            if (resumed) screens.lastOrNull()?.activity?.shellResume()
        }
    }

    /** A link to the app: arvio://, stremio://. */
    fun link(url: String) {
        val a = screens.firstOrNull() ?: return
        while (screens.size > 1) { val s = screens.removeAt(screens.size - 1); s.activity?.let { if (resumed) it.shellPause(); if (started) it.shellStop(); it.shellDestroy() } }
        a.activity?.shellIntent(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }

    private var small: arvio.compat.player.PipHost? = null
    private var inSmall = false
    /** The film moved to the small window, or came back from it. For the page that is the same as on Android: paused, but seen. */
    fun pip(on: Boolean) {
        if (on == inSmall) return
        inSmall = on
        val a = screens.lastOrNull()?.activity ?: return
        a.isInPictureInPictureMode = on
        a.onPictureInPictureModeChanged(on, a.resources.configuration)
        if (on) { if (resumed) { resumed = false; a.shellPause() } }
        else if (UIApplication.sharedApplication.applicationState == platform.UIKit.UIApplicationState.UIApplicationStateBackground) toBack() else active()
    }
    /** Its buttons: 0 back, 1 play or pause, 2 forward. */
    fun pipButton(n: Int) { try { android.app.Pip.params?.actions?.getOrNull(n)?.actionIntent?.send() } catch (_: Exception) {} }

    fun toFront() { if (!started) { started = true; screens.forEach { it.activity?.shellStart() } } }
    fun active() { toFront(); if (!resumed && !inSmall) { resumed = true; screens.lastOrNull()?.activity?.shellResume() } }
    fun inactive() { if (resumed) { resumed = false; screens.lastOrNull()?.activity?.shellPause() } }
    fun toBack() { if (inSmall) return; inactive(); if (started) { started = false; screens.forEach { it.activity?.shellStop() } } }
    fun lowMemory() { app.onLowMemory(); screens.forEach { it.activity?.onLowMemory() } }

    fun controller(): UIViewController = ComposeUIViewController(configure = { enforceStrictPlistSanityCheck = false }) { Page() }

    @Composable
    private fun Page() {
        var ready by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            while (androidx.core.splashscreen.SplashScreen.keep?.shouldKeepOnScreen() == true) delay(16)
            withFrameNanos { }
            ready = true
            host?.ready()
        }
        BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) {
            awaitPointerEventScope { while (true) { val e = awaitPointerEvent(PointerEventPass.Initial); if (e.type == PointerEventType.Press) screens.lastOrNull()?.activity?.onUserInteraction() } }
        }) {
            val w = maxWidth.value.toDouble(); val h = maxHeight.value.toDouble()
            if (w > 0 && h > 0) {
                // The size has to be right before the first page looks at it.
                remember(w, h) { android.content.res.Screen.widthPt = w; android.content.res.Screen.heightPt = h; w + h }
                for (s in screens) key(s) { s.activity?.let { a -> key(a) { Hosted(s, a, w, h) } } }
            }
            android.widget.Toast.current?.let { t ->
                Box(Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing).padding(bottom = 64.dp, start = 24.dp, end = 24.dp)
                    .background(Color(0xF0303030), RoundedCornerShape(24.dp)).padding(horizontal = 20.dp, vertical = 12.dp)) { Text(t.text, color = Color.White, fontSize = 14.sp) }
            }
        }
    }

    @Composable
    private fun Hosted(s: Screen, a: ComponentActivity, w: Double, h: Double) {
        val conf = remember(a, w, h) {
            val size = android.content.res.Screen.configuration()
            android.content.res.Configuration(a.resources.configuration).also {
                it.screenWidthDp = size.screenWidthDp; it.screenHeightDp = size.screenHeightDp; it.smallestScreenWidthDp = size.smallestScreenWidthDp; it.orientation = size.orientation
            }
        }
        LaunchedEffect(conf) { a.onConfigurationChanged(conf) }
        LocalCompatNavigationEventDispatcherOwner.current?.navigationEventDispatcher?.let { d -> remember(a, d) { a.onBackPressedDispatcher.use(d); d } }
        CompositionLocalProvider(
            LocalContext provides a, LocalConfiguration provides conf, LocalView provides a.window.decorView, LocalResources provides a.resources,
            LocalLifecycleOwner provides a, LocalViewModelStoreOwner provides a, LocalOnBackPressedDispatcherOwner provides a, LocalSaveableStateRegistry provides s.saved,
        ) { a.root?.content?.invoke() }
    }
}
