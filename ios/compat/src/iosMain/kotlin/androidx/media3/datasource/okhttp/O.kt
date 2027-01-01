@file:Suppress("unused", "UNUSED_PARAMETER")
package androidx.media3.datasource.okhttp
import android.net.Uri
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DirectFactory
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.WebSource
import okhttp3.Call
object OkHttpDataSource { class Factory(private val c: Call.Factory) : HttpDataSource.Factory, DirectFactory { private var h: Map<String, String> = emptyMap(); private var a: String? = null
    /** Only an ordinary client may be skipped; a client made for one stream has its own rules. */
    override val inner: DataSource.Factory? = null; val client get() = c; override fun headers(uri: Uri) = h; override fun userAgent() = a
    override fun setDefaultRequestProperties(h: Map<String, String>) = apply { this.h = h.toMap() }; fun setUserAgent(s: String?) = apply { a = s }; fun setCacheControl(x: Any?) = this; fun setTransferListener(t: TransferListener?) = this; fun setContentTypePredicate(p: Any?) = this; override fun createDataSource(): HttpDataSource = WebSource(c, h, a) } }
