@file:Suppress("unused", "UNUSED_PARAMETER", "CONFLICTING_OVERLOADS", "PARAMETER_NAME_CHANGED_ON_OVERRIDE")
@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
package android.webkit

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitInteropInteractionMode
import androidx.compose.ui.viewinterop.UIKitInteropProperties
import androidx.compose.ui.viewinterop.UIKitView
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.cinterop.readValue
import platform.CoreGraphics.CGRectZero
import platform.Foundation.NSError
import platform.Foundation.NSURL
import platform.Foundation.NSURLRequest
import platform.UIKit.UIColor
import platform.UIKit.UIScrollViewContentInsetAdjustmentBehavior
import platform.WebKit.*
import platform.darwin.NSObject

@Target(AnnotationTarget.FUNCTION) annotation class JavascriptInterface
class RenderProcessGoneDetail { fun didCrash() = true; fun rendererPriorityAtExit() = 0 }
class WebResourceError internal constructor(val errorCode: Int, val description: CharSequence)
class WebResourceRequest internal constructor(val url: Uri, val isForMainFrame: Boolean, private val gesture: Boolean) { fun hasGesture() = gesture; val isRedirect get() = false; val method get() = "GET"; val requestHeaders: Map<String, String> get() = emptyMap() }
open class WebViewClient {
    open fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = false
    open fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {}
    open fun onPageFinished(view: WebView, url: String) {}
    open fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {}
    open fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean = false
}
open class WebChromeClient
class WebSettings { var javaScriptEnabled = false; var domStorageEnabled = false; var databaseEnabled = false; var mediaPlaybackRequiresUserGesture = false; var userAgentString: String? = null; var cacheMode = 0; var useWideViewPort = true; var loadWithOverviewMode = true; var builtInZoomControls = false; var displayZoomControls = false; var mixedContentMode = 0; var textZoom = 100 }

/** Android's web page view, shown by Safari's engine. */
open class WebView(c: Context) : android.view.ViewGroup(c) {
    constructor(c: Context, a: Any?) : this(c)
    val settings = WebSettings(); open var webViewClient = WebViewClient(); var webChromeClient: WebChromeClient? = null
    private val handlers = HashMap<String, Map<String, (List<Any?>) -> Any?>>()
    private val helper = Helper(this)
    val web: WKWebView by lazy {
        val c2 = WKWebViewConfiguration(); c2.allowsInlineMediaPlayback = true; c2.mediaTypesRequiringUserActionForPlayback = WKAudiovisualMediaTypeNone; c2.allowsPictureInPictureMediaPlayback = false
        WKWebView(CGRectZero.readValue(), c2).also { w -> w.navigationDelegate = helper; w.UIDelegate = helper; w.setOpaque(false); w.backgroundColor = UIColor.clearColor; w.scrollView.backgroundColor = UIColor.clearColor; w.scrollView.contentInsetAdjustmentBehavior = UIScrollViewContentInsetAdjustmentBehavior.UIScrollViewContentInsetAdjustmentNever; w.scrollView.bounces = false; settings.userAgentString?.let { u -> w.customUserAgent = u } }
    }
    /** What the page may call, by name. Answers come back at once, as on Android: the page asks through a dialog that is never shown. */
    fun addJavascriptInterface(name: String, calls: Map<String, (List<Any?>) -> Any?>) {
        handlers[name] = calls
        val js = "window[${q(name)}]={" + calls.keys.joinToString(",") { m -> "$m:function(){var r=prompt('arvio-bridge:'+JSON.stringify([${q(name)},${q(m)},Array.prototype.slice.call(arguments)]));return r?JSON.parse(r)[0]:undefined}" } + "};"
        web.configuration.userContentController.addUserScript(WKUserScript(js, WKUserScriptInjectionTime.WKUserScriptInjectionTimeAtDocumentStart, true))
    }
    private fun q(s: String) = org.json.JSONObject.quote(s)
    internal fun asked(t: String): String? {
        val a = try { org.json.JSONArray(t.removePrefix("arvio-bridge:")) } catch (_: org.json.JSONException) { return null }
        val args = a.getJSONArray(2); val r = handlers[a.getString(0)]?.get(a.getString(1))?.invoke((0 until args.length()).map { if (args.isNull(it)) null else args.get(it) })
        return org.json.JSONArray().put(if (r == null || r == Unit) org.json.JSONObject.NULL else r).toString()
    }
    fun loadUrl(u: String) { if (u.startsWith("javascript:")) evaluateJavascript(u.removePrefix("javascript:"), null) else NSURL.URLWithString(u)?.let { web.loadRequest(NSURLRequest.requestWithURL(it)) } }
    fun loadDataWithBaseURL(base: String?, data: String, mime: String?, enc: String?, history: String?) { web.loadHTMLString(data, base?.let { NSURL.URLWithString(it) }) }
    fun evaluateJavascript(js: String, done: ((String) -> Unit)?) { web.evaluateJavaScript(js) { r, _ -> done?.invoke(r?.toString() ?: "null") } }
    fun reload() { web.reload() }; fun stopLoading() { web.stopLoading() }; fun canGoBack() = web.canGoBack; fun goBack() { web.goBack() }; fun onPause() {}; fun onResume() {}; val url: String? get() = web.URL?.absoluteString
    private var gone = false
    fun destroy() { if (gone) return; gone = true; web.stopLoading(); web.navigationDelegate = null; web.UIDelegate = null; web.configuration.userContentController.removeAllUserScripts(); web.loadHTMLString("", null) }
    override fun clearFocus() { super.clearFocus(); web.resignFirstResponder() }
    @OptIn(ExperimentalComposeUiApi::class)
    @Composable override fun Content(modifier: Modifier) { key(this) { UIKitView(factory = { web }, modifier = modifier, properties = UIKitInteropProperties(interactionMode = UIKitInteropInteractionMode.NonCooperative, isNativeAccessibilityEnabled = true)) } }
    companion object { fun setWebContentsDebuggingEnabled(b: Boolean) {} }
}
private class Helper(v: WebView) : NSObject(), WKNavigationDelegateProtocol, WKUIDelegateProtocol {
    private val ref = kotlin.native.ref.WeakReference(v); private val v get() = ref.value
    private fun fail(w: WKWebView, e: NSError) { val x = v ?: return; if (e.code == -999L || e.code == 102L) return; val u = (e.userInfo["NSErrorFailingURLStringKey"] as? String) ?: w.URL?.absoluteString ?: ""; x.webViewClient.onReceivedError(x, WebResourceRequest(Uri.parse(u), true, false), WebResourceError(-2, e.localizedDescription)) }
    override fun webView(webView: WKWebView, decidePolicyForNavigationAction: WKNavigationAction, decisionHandler: (WKNavigationActionPolicy) -> Unit) {
        val x = v; val u = decidePolicyForNavigationAction.request.URL?.absoluteString
        val stop = x != null && u != null && !u.startsWith("about:") && decidePolicyForNavigationAction.targetFrame.let { it == null || it.mainFrame } && decidePolicyForNavigationAction.navigationType.let { it == WKNavigationTypeLinkActivated || it == WKNavigationTypeFormSubmitted || it == WKNavigationTypeOther && webView.URL != null && webView.URL?.absoluteString != u } &&
            x.webViewClient.shouldOverrideUrlLoading(x, WebResourceRequest(Uri.parse(u), true, decidePolicyForNavigationAction.navigationType == WKNavigationTypeLinkActivated))
        decisionHandler(if (stop) WKNavigationActionPolicy.WKNavigationActionPolicyCancel else WKNavigationActionPolicy.WKNavigationActionPolicyAllow)
    }
    @ObjCSignatureOverride override fun webView(webView: WKWebView, didStartProvisionalNavigation: WKNavigation?) { v?.let { it.webViewClient.onPageStarted(it, webView.URL?.absoluteString ?: "", null) } }
    @ObjCSignatureOverride override fun webView(webView: WKWebView, didFinishNavigation: WKNavigation?) { v?.let { it.webViewClient.onPageFinished(it, webView.URL?.absoluteString ?: "") } }
    @ObjCSignatureOverride override fun webView(webView: WKWebView, didFailNavigation: WKNavigation?, withError: NSError) = fail(webView, withError)
    @ObjCSignatureOverride override fun webView(webView: WKWebView, didFailProvisionalNavigation: WKNavigation?, withError: NSError) = fail(webView, withError)
    override fun webViewWebContentProcessDidTerminate(webView: WKWebView) { v?.let { it.webViewClient.onRenderProcessGone(it, RenderProcessGoneDetail()) } }
    override fun webView(webView: WKWebView, createWebViewWithConfiguration: WKWebViewConfiguration, forNavigationAction: WKNavigationAction, windowFeatures: WKWindowFeatures): WKWebView? {
        val x = v; val u = forNavigationAction.request.URL?.absoluteString; if (x != null && u != null) x.webViewClient.shouldOverrideUrlLoading(x, WebResourceRequest(Uri.parse(u), true, true)); return null
    }
    override fun webView(webView: WKWebView, runJavaScriptTextInputPanelWithPrompt: String, defaultText: String?, initiatedByFrame: WKFrameInfo, completionHandler: (String?) -> Unit) { completionHandler(if (runJavaScriptTextInputPanelWithPrompt.startsWith("arvio-bridge:")) v?.asked(runJavaScriptTextInputPanelWithPrompt) else null) }
}
