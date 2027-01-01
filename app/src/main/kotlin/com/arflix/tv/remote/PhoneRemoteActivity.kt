package com.arflix.tv.remote

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arflix.tv.MainActivity
import com.arflix.tv.R
import com.arflix.tv.ui.components.setup.SINGLE_PAGE
import com.arflix.tv.ui.components.setup.SetupButton
import com.arflix.tv.ui.components.setup.SetupField
import com.arflix.tv.ui.components.setup.SetupInputs
import com.arflix.tv.ui.components.setup.SetupPage
import com.arflix.tv.ui.components.setup.SetupRow
import com.arflix.tv.ui.components.setup.SetupScreen
import com.arflix.tv.ui.components.setup.SetupTextKind
import com.arflix.tv.ui.theme.ArflixTvTheme
import com.arflix.tv.util.inAppLanguage
import dagger.hilt.android.EntryPointAccessors
import org.json.JSONObject

/**
 * This phone as the remote of a TV. The TV's own page is shown, so a phone and a TV on different
 * versions of ARVIO still fit together; around it come the things a browser cannot do.
 */
class PhoneRemoteActivity : ComponentActivity() {
    private val tvs by lazy { RemoteTvs(this) }
    private var current by mutableStateOf<RemoteTv?>(null)
    private var page: WebView? = null

    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(newBase.inAppLanguage())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        // The app's theme is made for a TV and hides the status bar.
        window.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        current = if (savedInstanceState == null) intent.tv() ?: tvs.paired().firstOrNull()
        else savedInstanceState.getBundle("tv")?.let { Intent().putExtras(it).tv() }
        setContent {
            ArflixTvTheme {
                when (val tv = current) {
                    null -> TvList()
                    else -> {
                        BackHandler { page?.evaluateJavascript("remoteBack()") { if (it != "true") close() } ?: close() }
                        Page(tv)
                    }
                }
            }
        }
    }

    /** Android builds the screen anew when, say, dark mode switches on. */
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        current?.let { outState.putBundle("tv", Intent().putTv(it).extras) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.tv()?.let { current = it }
    }

    override fun onStart() {
        super.onStart()
        current?.takeIf { it.token.isNotEmpty() }?.let { PhoneRemoteService.start(this, it) }
    }

    /** The volume keys turn the TV up, also while nothing plays. */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val key = when (event.keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> "volumeup"
            KeyEvent.KEYCODE_VOLUME_DOWN -> "volumedown"
            else -> null
        }
        val page = page.takeIf { current?.token?.isNotEmpty() == true }
        if (key == null || page == null) return super.dispatchKeyEvent(event)
        if (event.action == KeyEvent.ACTION_DOWN) page.evaluateJavascript("remoteKey('$key',${event.repeatCount > 0})", null)
        return true
    }

    /** Back to the list of TVs. */
    private fun leave() {
        current = null
        page = null
        PhoneRemoteService.stop(this)
    }

    /** Back to where the remote was opened; what plays on the TV goes on. A TV that is not paired yet came from the list. */
    private fun close() {
        if (current?.token.isNullOrEmpty()) return leave()
        PhoneRemoteService.stop(this)
        finish()
    }

    @Composable
    private fun TvList() {
        val found by remember { findTvs(this) }.collectAsStateWithLifecycle(emptyList())
        val paired = remember { tvs.paired() }
        var typed by remember { mutableStateOf("") }
        val address = tvAddress(typed)
        val all = mergeTvs(paired, found)
        SetupScreen(
            page = SetupPage(
                id = "tvs", label = "", step = SINGLE_PAGE,
                title = stringResource(R.string.remote_tvs_title),
                about = stringResource(R.string.remote_tvs_about),
                fields = listOf(
                    SetupField("address", stringResource(R.string.remote_tvs_address), typed, hint = "192.168.1.20:${RemoteServer.FIRST_PORT}", kind = SetupTextKind.ADDRESS) { typed = it }
                ),
                rows = all.map { tv ->
                    SetupRow.Choice(tv.address, tv.name, if (tv.token.isEmpty()) stringResource(R.string.remote_tvs_pair) else "") { open(tv) }
                },
                buttons = listOfNotNull(
                    SetupButton("connect", stringResource(R.string.connect), main = true) { open(RemoteTv(address!!, address)) }.takeIf { address != null },
                ),
                waiting = if (all.isEmpty()) stringResource(R.string.remote_tvs_searching) else "",
            ),
            touch = true,
            inputs = remember { SetupInputs() },
            onBack = ::finish,
            backLabel = stringResource(R.string.back),
        )
    }

    private fun open(tv: RemoteTv) {
        current = tv
        if (tv.token.isNotEmpty()) {
            tvs.save(tv)
            PhoneRemoteService.start(this, tv)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Composable
    private fun Page(tv: RemoteTv) {
        val keyboard = LocalSoftwareKeyboardController.current
        LaunchedEffect(tv.address) { keyboard?.hide() }
        // The page runs on under the bars and keeps its buttons clear of them.
        val density = LocalDensity.current
        val typing = WindowInsets.ime.getBottom(density) > 0
        val bars = WindowInsets.systemBars.asPaddingValues()
        val edges by rememberUpdatedState(
            "with(document.documentElement.style){setProperty('--top','${bars.calculateTopPadding().value}px');setProperty('--bottom','${if (typing) 0f else bars.calculateBottomPadding().value}px')}"
        )
        AndroidView(
            modifier = Modifier.background(androidx.compose.ui.graphics.Color(0xFF08090A))
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)).imePadding().fillMaxSize(),
            factory = { context ->
                WebView(context).apply {
                    // Without a size of its own the page is told that the screen is 0 high.
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    setBackgroundColor(Color.TRANSPARENT)
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    addJavascriptInterface(Bridge(tv, this), "ArvioPhone")
                    webViewClient = object : WebViewClient() {
                        // Nothing but the TV's page belongs here.
                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = request.url.encodedAuthority != tv.address

                        override fun onPageFinished(view: WebView, url: String) = view.evaluateJavascript(edges, null)

                        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                            if (!request.isForMainFrame) return
                            android.widget.Toast.makeText(context, R.string.remote_tvs_unreachable, android.widget.Toast.LENGTH_LONG).show()
                            leave()
                        }

                        /** Android closes the whole app unless this is answered. The TV's controls in the notification stay. */
                        @RequiresApi(Build.VERSION_CODES.O)
                        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                            current = null
                            page = null
                            return true
                        }
                    }
                    page = this
                    loadUrl("http://${tv.address}/" + if (tv.token.isEmpty()) "" else "#${tv.token}")
                }
            },
            update = { it.evaluateJavascript(edges, null) },
            onRelease = { it.destroy() },
        )
    }

    /** What the page may ask of this phone. It comes from another device, so it is checked like any command. */
    private inner class Bridge(private val tv: RemoteTv, private val view: WebView) {
        @JavascriptInterface
        fun tick() {
            view.post { view.performHapticFeedback(if (Build.VERSION.SDK_INT >= 27) HapticFeedbackConstants.KEYBOARD_PRESS else HapticFeedbackConstants.VIRTUAL_KEY) }
        }

        @JavascriptInterface
        fun paired(token: String, name: String, id: String) = runOnUiThread { open(tv.copy(name = name.take(80).ifBlank { tv.name }, token = token, id = id.take(64))) }

        @JavascriptInterface
        fun unpaired() = runOnUiThread {
            current?.let { tvs.forget(it); current = it.copy(token = "") }
            PhoneRemoteService.stop(this@PhoneRemoteActivity)
        }

        @JavascriptInterface
        fun close() = runOnUiThread { this@PhoneRemoteActivity.close() }

        @JavascriptInterface
        fun tvs() = runOnUiThread { leave() }

        /** Goes on here with what the TV plays. False when no profile is open on this phone. */
        @JavascriptInterface
        fun playHere(title: String): Boolean {
            val hub = EntryPointAccessors.fromApplication(applicationContext, RemoteEntryPoint::class.java).remoteHub()
            val command = runCatching { JSONObject(title).put("t", "open").put("play", true).toString() }.getOrNull()
            if (command == null || !hub.isProfileOpen || !hub.submit(command)) return false
            runOnUiThread {
                startActivity(Intent(this@PhoneRemoteActivity, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
                this@PhoneRemoteActivity.close()
            }
            return true
        }
    }

    companion object {
        /** Opens the list of TVs, or [tv] at once. */
        fun intent(context: Context, tv: RemoteTv? = null): Intent = Intent(context, PhoneRemoteActivity::class.java).apply {
            if (tv != null) putTv(tv)
        }
    }
}
