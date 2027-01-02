package androidx.compose.ui.viewinterop

import android.view.View
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext

@Composable fun <T : View> AndroidView(factory: (android.content.Context) -> T, modifier: Modifier = Modifier, onReset: ((T) -> Unit)? = null, onRelease: (T) -> Unit = {}, update: (T) -> Unit = {}) {
    val c = LocalContext.current
    val v = remember { factory(c) }
    val gone by rememberUpdatedState(onRelease)
    SideEffect { update(v) }
    DisposableEffect(v) { v.attached(true); onDispose { v.attached(false); gone(v) } }
    v.Draw(modifier.onSizeChanged { v.sized(it.width, it.height) })
}
@Composable fun <T : View> AndroidView(factory: (android.content.Context) -> T, modifier: Modifier = Modifier, update: (T) -> Unit = {}) = AndroidView(factory, modifier, null, {}, update)
