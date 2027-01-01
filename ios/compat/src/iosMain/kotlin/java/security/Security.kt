@file:Suppress("unused")
package java.security

import kotlinx.cinterop.*
import platform.CoreCrypto.*
import platform.Security.*

open class GeneralSecurityException(m: String? = null, c: Throwable? = null) : Exception(m, c)
open class NoSuchAlgorithmException(m: String? = null) : GeneralSecurityException(m)
open class InvalidKeyException(m: String? = null) : GeneralSecurityException(m)
open class KeyStoreException(m: String? = null) : GeneralSecurityException(m)
interface Key { val encoded: ByteArray?; val algorithm: String }
class Provider internal constructor(val name: String)
object Security { fun insertProviderAt(p: Any?, i: Int) = -1; fun addProvider(p: Any?) = -1; fun getProviders(): Array<Provider> = emptyArray() }

class MessageDigest private constructor(val algorithm: String, private val size: Int) {
    private val h = Hasher(algorithm)
    fun update(x: ByteArray) = h.update(x, 0, x.size)
    fun update(x: ByteArray, o: Int, n: Int) = h.update(x, o, n)
    fun update(x: Byte) = h.update(byteArrayOf(x), 0, 1)
    fun update(x: java.nio.ByteBuffer) { h.update(x.array(), x.arrayOffset() + x.position(), x.remaining()); x.position(x.limit()) }
    fun digest(): ByteArray = h.end()
    fun digest(x: ByteArray): ByteArray { update(x); return digest() }
    fun reset() = h.start()
    val digestLength get() = size
    companion object {
        fun getInstance(a: String): MessageDigest = when (a.uppercase().replace("-", "")) { "MD5" -> MessageDigest("MD5", 16); "SHA1", "SHA" -> MessageDigest("SHA-1", 20); "SHA256" -> MessageDigest("SHA-256", 32); "SHA512" -> MessageDigest("SHA-512", 64); else -> throw NoSuchAlgorithmException("$a MessageDigest not available") }
        fun isEqual(a: ByteArray?, b: ByteArray?): Boolean { if (a == null || b == null) return a === b; if (a.size != b.size) return false; var r = 0; for (i in a.indices) r = r or (a[i].toInt() xor b[i].toInt()); return r == 0 }
    }
}
private class Hasher(private val a: String) {
    private val m = nativeHeap.allocArray<ByteVar>(512)
    private val cleaner = kotlin.native.ref.createCleaner(m) { nativeHeap.free(it) }
    init { start() }
    fun start() { when (a) { "MD5" -> CC_MD5_Init(m.reinterpret()); "SHA-1" -> CC_SHA1_Init(m.reinterpret()); "SHA-256" -> CC_SHA256_Init(m.reinterpret()); else -> CC_SHA512_Init(m.reinterpret()) } }
    fun update(x: ByteArray, o: Int, n: Int) { if (n <= 0) return; x.usePinned { val p = it.addressOf(o); val k = n.toUInt(); when (a) { "MD5" -> CC_MD5_Update(m.reinterpret(), p, k); "SHA-1" -> CC_SHA1_Update(m.reinterpret(), p, k); "SHA-256" -> CC_SHA256_Update(m.reinterpret(), p, k); else -> CC_SHA512_Update(m.reinterpret(), p, k) } } }
    fun end(): ByteArray { val r = ByteArray(when (a) { "MD5" -> 16; "SHA-1" -> 20; "SHA-256" -> 32; else -> 64 }); r.usePinned { val p = it.addressOf(0).reinterpret<UByteVar>(); when (a) { "MD5" -> CC_MD5_Final(p, m.reinterpret()); "SHA-1" -> CC_SHA1_Final(p, m.reinterpret()); "SHA-256" -> CC_SHA256_Final(p, m.reinterpret()); else -> CC_SHA512_Final(p, m.reinterpret()) } }; start(); return r }
}
class SecureRandom : java.util.Random(Secure)
private object Secure : kotlin.random.Random() {
    override fun nextBits(bitCount: Int): Int { if (bitCount == 0) return 0; val b = ByteArray(4); nextBytes(b); return java.nio.ByteBuffer.wrap(b).getInt() ushr (32 - bitCount) }
    override fun nextBytes(array: ByteArray, fromIndex: Int, toIndex: Int): ByteArray { if (toIndex > fromIndex) array.usePinned { SecRandomCopyBytes(kSecRandomDefault, (toIndex - fromIndex).toULong(), it.addressOf(fromIndex)) }; return array }
}
class KeyStore private constructor() {
    fun load(x: Any?, p: CharArray? = null) {}
    fun getKey(alias: String, p: CharArray?): Key? = arvio.compat.Keychain.get("key.$alias")?.let { javax.crypto.spec.SecretKeySpec(it, "AES") }
    fun containsAlias(alias: String) = arvio.compat.Keychain.get("key.$alias") != null
    fun deleteEntry(alias: String) = arvio.compat.Keychain.set("key.$alias", null)
    companion object { fun getInstance(t: String) = KeyStore(); fun getDefaultType() = "AndroidKeyStore" }
}
