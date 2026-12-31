package com.arflix.tv.core.plugin

import okhttp3.OkHttpClient
import java.io.IOException

/**
 * For the clients that fetch plugin code, or the lists that say where it is. Over plain http anyone
 * on the same network can replace what arrives, and it then runs inside the app. A redirect from
 * https down to http is not followed for the same reason.
 */
internal fun OkHttpClient.Builder.httpsOnly(): OkHttpClient.Builder = followSslRedirects(false).addInterceptor { chain ->
    if (!chain.request().isHttps) throw IOException("Plugin sources must use https: ${chain.request().url.host}")
    chain.proceed(chain.request())
}
