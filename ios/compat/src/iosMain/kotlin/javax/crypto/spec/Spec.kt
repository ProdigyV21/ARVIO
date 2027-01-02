package javax.crypto.spec
class SecretKeySpec(k: ByteArray, override val algorithm: String) : javax.crypto.SecretKey { override val encoded: ByteArray = k.copyOf() }
class IvParameterSpec(val iv: ByteArray)
class GCMParameterSpec(val tLen: Int, val iv: ByteArray)
