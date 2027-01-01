@file:Suppress("unused")
package retrofit2.http
@Retention(AnnotationRetention.SOURCE) annotation class GET(val value: String = "")
@Retention(AnnotationRetention.SOURCE) annotation class POST(val value: String = "")
@Retention(AnnotationRetention.SOURCE) annotation class PUT(val value: String = "")
@Retention(AnnotationRetention.SOURCE) annotation class PATCH(val value: String = "")
@Retention(AnnotationRetention.SOURCE) annotation class DELETE(val value: String = "")
@Retention(AnnotationRetention.SOURCE) annotation class HEAD(val value: String = "")
@Retention(AnnotationRetention.SOURCE) annotation class HTTP(val method: String, val path: String = "", val hasBody: Boolean = false)
@Retention(AnnotationRetention.SOURCE) annotation class Headers(vararg val value: String)
@Retention(AnnotationRetention.SOURCE) annotation class FormUrlEncoded
@Retention(AnnotationRetention.SOURCE) annotation class Streaming
@Retention(AnnotationRetention.SOURCE) @Target(AnnotationTarget.VALUE_PARAMETER) annotation class Query(val value: String = "", val encoded: Boolean = false)
@Retention(AnnotationRetention.SOURCE) @Target(AnnotationTarget.VALUE_PARAMETER) annotation class QueryMap(val encoded: Boolean = false)
@Retention(AnnotationRetention.SOURCE) @Target(AnnotationTarget.VALUE_PARAMETER) annotation class Path(val value: String = "", val encoded: Boolean = false)
@Retention(AnnotationRetention.SOURCE) @Target(AnnotationTarget.VALUE_PARAMETER) annotation class Header(val value: String)
@Retention(AnnotationRetention.SOURCE) @Target(AnnotationTarget.VALUE_PARAMETER) annotation class HeaderMap
@Retention(AnnotationRetention.SOURCE) @Target(AnnotationTarget.VALUE_PARAMETER) annotation class Field(val value: String = "", val encoded: Boolean = false)
@Retention(AnnotationRetention.SOURCE) @Target(AnnotationTarget.VALUE_PARAMETER) annotation class Body
@Retention(AnnotationRetention.SOURCE) @Target(AnnotationTarget.VALUE_PARAMETER) annotation class Url
@Retention(AnnotationRetention.SOURCE) @Target(AnnotationTarget.VALUE_PARAMETER) annotation class Tag
