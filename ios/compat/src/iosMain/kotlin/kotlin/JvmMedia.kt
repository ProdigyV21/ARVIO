@file:Suppress("unused")
package kotlin

// Java getters that the app's own classes write out, while other code reads them as properties.
val androidx.media3.datasource.DataSource.uri: android.net.Uri? get() = getUri()
val androidx.media3.datasource.DataSource.responseHeaders: Map<String, List<String>> get() = getResponseHeaders()
