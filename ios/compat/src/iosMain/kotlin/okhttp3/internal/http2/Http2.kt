package okhttp3.internal.http2
class StreamResetException(m: String = "stream was reset") : java.io.IOException(m)
class ConnectionShutdownException : java.io.IOException()
