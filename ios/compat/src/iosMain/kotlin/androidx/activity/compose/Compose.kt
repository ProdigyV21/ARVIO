@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
@file:Suppress("unused", "DEPRECATION")
package androidx.activity.compose

import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.*
import androidx.compose.ui.backhandler.LocalCompatNavigationEventDispatcherOwner
import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.NavigationEventHandler
import androidx.navigationevent.NavigationEventInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.consumeAsFlow
import kotlinx.coroutines.launch

class Root(val content: @Composable () -> Unit)
fun ComponentActivity.setContent(parent: Any? = null, content: @Composable () -> Unit) { page = Root(content) }

object LocalOnBackPressedDispatcherOwner { val current: OnBackPressedDispatcherOwner? @Composable get() = local.current; internal val local = staticCompositionLocalOf<OnBackPressedDispatcherOwner?> { null }; infix fun provides(o: OnBackPressedDispatcherOwner) = local provides o }

@Composable fun BackHandler(enabled: Boolean = true, onBack: () -> Unit) {
    val d = LocalCompatNavigationEventDispatcherOwner.current?.navigationEventDispatcher ?: return
    val run by rememberUpdatedState(onBack)
    val h = remember { object : NavigationEventHandler<NavigationEventInfo>(NavigationEventInfo.None, enabled) { override fun onBackCompleted() = run() } }
    SideEffect { h.isBackEnabled = enabled }
    DisposableEffect(d) { d.addHandler(h); onDispose { h.remove() } }
}

@Composable fun PredictiveBackHandler(enabled: Boolean = true, onBack: suspend (progress: Flow<BackEventCompat>) -> Unit) {
    val d = LocalCompatNavigationEventDispatcherOwner.current?.navigationEventDispatcher ?: return
    val run = rememberUpdatedState(onBack); val scope = rememberCoroutineScope()
    val h = remember { Progress(scope, enabled) { run.value(it) } }
    SideEffect { h.isBackEnabled = enabled }
    DisposableEffect(d) { d.addHandler(h); onDispose { h.remove() } }
}
private class Progress(private val scope: CoroutineScope, on: Boolean, private val onBack: suspend (Flow<BackEventCompat>) -> Unit) : NavigationEventHandler<NavigationEventInfo>(NavigationEventInfo.None, on) {
    private var c: Channel<BackEventCompat>? = null
    private fun start() = Channel<BackEventCompat>(Channel.UNLIMITED).also { ch -> c = ch; scope.launch { onBack(ch.consumeAsFlow()) } }
    override fun onBackStarted(event: NavigationEvent) { c?.close(CancellationException("New gesture")); start().trySend(event.e()) }
    override fun onBackProgressed(event: NavigationEvent) { c?.trySend(event.e()) }
    override fun onBackCancelled() { c?.close(CancellationException("Cancelled")); c = null }
    override fun onBackCompleted() { (c ?: start()).close(); c = null }
    private fun NavigationEvent.e() = BackEventCompat(touchX, touchY, progress, if (swipeEdge == NavigationEvent.EDGE_RIGHT) BackEventCompat.EDGE_RIGHT else BackEventCompat.EDGE_LEFT)
}

class ManagedActivityResultLauncher<I, O> internal constructor(private val c: ActivityResultContract<I, O>, private val out: State<(O) -> Unit>) { fun launch(input: I) = c.run(input) { o -> android.os.Handler(android.os.Looper.getMainLooper()).post { out.value(o) } } }
@Composable fun <I, O> rememberLauncherForActivityResult(contract: ActivityResultContract<I, O>, onResult: (O) -> Unit): ManagedActivityResultLauncher<I, O> { val r = rememberUpdatedState(onResult); return remember { ManagedActivityResultLauncher(contract, r) } }
