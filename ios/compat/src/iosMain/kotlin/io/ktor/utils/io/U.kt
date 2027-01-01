package io.ktor.utils.io
class ByteWriteChannel internal constructor(internal val o: java.io.OutputStream)
suspend fun ByteWriteChannel.writeFully(b: ByteArray) { kotlinx.coroutines.currentCoroutineContext().let { kotlinx.coroutines.yield() }; o.write(b, 0, b.size) }
