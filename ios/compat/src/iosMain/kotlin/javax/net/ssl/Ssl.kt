@file:Suppress("unused")
package javax.net.ssl

import java.io.IOException
import java.security.cert.X509Certificate

open class SSLException(message: String? = null, cause: Throwable? = null) : IOException(message, cause)
open class SSLHandshakeException(message: String? = null) : SSLException(message)
open class SSLPeerUnverifiedException(message: String? = null) : SSLException(message)
open class SSLProtocolException(message: String? = null) : SSLException(message)
abstract class HttpsURLConnection(url: java.net.URL) : java.net.HttpURLConnection(url) { companion object { /** The system has already compared the name when a connection stands. */ fun getDefaultHostnameVerifier(): HostnameVerifier = HostnameVerifier { _, _ -> true } } }
interface SSLSession { val peerHost: String? get() = null; val protocol: String? get() = null; val cipherSuite: String? get() = null }
fun interface HostnameVerifier { fun verify(hostname: String, session: SSLSession): Boolean }
interface TrustManager
interface KeyManager
interface X509TrustManager : TrustManager {
    fun checkClientTrusted(chain: Array<X509Certificate>, authType: String)
    fun checkServerTrusted(chain: Array<X509Certificate>, authType: String)
    fun getAcceptedIssuers(): Array<X509Certificate>
}
class TrustManagerFactory { companion object { fun getDefaultAlgorithm() = "PKIX"; fun getInstance(a: String) = TrustManagerFactory() }; fun init(k: Any?) {}; val trustManagers: Array<TrustManager> get() = arrayOf(SystemTrust) }
internal object SystemTrust : X509TrustManager {
    override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {}
    override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {}
    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
}
class SSLParameters { var endpointIdentificationAlgorithm: String? = null; var serverNames: List<Any> = emptyList(); var protocols: Array<String> = emptyArray() }

/** trustAll is set when the app asked for a trust manager of its own, which here always means "accept every certificate". */
open class SSLSocketFactory(internal val trustAll: Boolean = false) {
    open fun createSocket(): java.net.Socket = TlsSocket(null, null, trustAll)
    open fun createSocket(s: java.net.Socket, host: String, port: Int, autoClose: Boolean): java.net.Socket = TlsSocket(s, host, trustAll)
    open fun createSocket(host: String, port: Int): java.net.Socket = TlsSocket(java.net.Socket(host, port), host, trustAll)
    companion object { fun getDefault(): SSLSocketFactory = SSLSocketFactory() }
}
class SSLContext private constructor() {
    private var all = false
    fun init(k: Array<KeyManager>?, t: Array<TrustManager>?, r: java.security.SecureRandom?) { all = t != null && t.any { it !== SystemTrust } }
    val socketFactory: SSLSocketFactory get() = SSLSocketFactory(all)
    companion object { fun getInstance(p: String) = SSLContext(); fun getDefault() = SSLContext() }
}
