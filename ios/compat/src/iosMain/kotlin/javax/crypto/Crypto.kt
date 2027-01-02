@file:Suppress("unused")
package javax.crypto

import java.security.GeneralSecurityException
import java.security.InvalidKeyException
import java.security.Key
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.cinterop.*
import platform.CoreCrypto.*
import platform.posix.size_tVar

open class BadPaddingException(m: String? = null) : GeneralSecurityException(m)
open class AEADBadTagException(m: String? = null) : BadPaddingException(m)
open class IllegalBlockSizeException(m: String? = null) : GeneralSecurityException(m)
interface SecretKey : Key

private fun crypt(enc: Boolean, pad: Boolean, ecb: Boolean, k: ByteArray, iv: ByteArray?, d: ByteArray, o: Int, n: Int): ByteArray = memScoped {
    val out = ByteArray(n + 16); val got = alloc<size_tVar>()
    val s = k.usePinned { kp -> out.usePinned { op -> (if (d.isEmpty()) ByteArray(1) else d).usePinned { dp ->
        val run = { i: CPointer<ByteVar>? -> CCCrypt((if (enc) kCCEncrypt else kCCDecrypt).convert(), kCCAlgorithmAES.convert(), ((if (pad) kCCOptionPKCS7Padding else 0u) or (if (ecb) kCCOptionECBMode else 0u)).convert(), kp.addressOf(0), k.size.convert(), i, dp.addressOf(if (d.isEmpty()) 0 else minOf(o, d.size - 1)), n.convert(), op.addressOf(0), out.size.convert(), got.ptr) }
        if (iv == null) run(null) else iv.usePinned { run(it.addressOf(0)) }
    } } }
    if (s != kCCSuccess) throw BadPaddingException("AES failed: $s")
    out.copyOf(got.value.toInt())
}

class Cipher private constructor(private val t: String) {
    private var enc = true; private var key = ByteArray(0); private var v: ByteArray? = null; private var tag = 16
    private val held = java.io.ByteArrayOutputStream(); private val aad = java.io.ByteArrayOutputStream()
    val iv: ByteArray? get() = v
    val blockSize get() = 16
    fun init(mode: Int, k: Key, p: Any? = null) {
        enc = mode == ENCRYPT_MODE; key = k.encoded ?: throw InvalidKeyException("no key"); held.reset(); aad.reset()
        when (p) { is GCMParameterSpec -> { v = p.iv; tag = p.tLen / 8 }; is IvParameterSpec -> v = p.iv; else -> v = if (enc && !t.contains("ECB")) ByteArray(if (t.contains("GCM")) 12 else 16).also { java.security.SecureRandom().nextBytes(it) } else null }
    }
    fun updateAAD(b: ByteArray) = aad.write(b)
    fun update(b: ByteArray, o: Int = 0, n: Int = b.size): ByteArray? {
        held.write(b, o, n)
        // CBC can give back whole blocks at once, so a big file does not have to fit in memory.
        if (!t.contains("CBC")) return null
        val all = held.toByteArray(); val use = if (enc || !t.contains("PKCS")) all.size / 16 * 16 else maxOf(0, (all.size - 1) / 16 * 16)
        if (use == 0) return null
        val r = crypt(enc, false, false, key, v, all, 0, use)
        v = if (enc) r.copyOfRange(use - 16, use) else all.copyOfRange(use - 16, use)
        held.reset(); held.write(all, use, all.size - use)
        return r
    }
    fun doFinal(b: ByteArray, o: Int = 0, n: Int = b.size): ByteArray { held.write(b, o, n); return doFinal() }
    fun doFinal(): ByteArray {
        val d = held.toByteArray(); held.reset()
        if (t.contains("GCM")) return gcm(d)
        val pad = t.contains("PKCS")
        if (d.isEmpty() && !enc) return d
        if (d.size % 16 != 0 && !(enc && pad)) throw IllegalBlockSizeException("last block incomplete in decryption")
        if (!enc && pad) { val r = crypt(false, false, t.contains("ECB"), key, v, d, 0, d.size); val k = r.last().toInt() and 0xff; if (k !in 1..16 || (1..k).any { r[r.size - it].toInt() != k }) throw BadPaddingException("pad block corrupted"); return r.copyOf(r.size - k) }
        return crypt(enc, pad, t.contains("ECB"), key, v, d, 0, d.size)
    }
    private fun gcm(d: ByteArray): ByteArray {
        val h = crypt(true, false, true, key, null, ByteArray(16), 0, 16); val g = Ghash(h)
        val n = v!!
        val j0 = if (n.size == 12) n.copyOf(16).also { it[15] = 1 } else { g.add(n); g.len(0, n.size * 8L); g.end() }
        val len = if (enc) d.size else d.size - tag
        if (len < 0) throw AEADBadTagException("Input too short")
        val blocks = (len + 15) / 16; val ctr = ByteArray((blocks + 1) * 16); var c = (j0[12].toInt() and 0xff shl 24) or (j0[13].toInt() and 0xff shl 16) or (j0[14].toInt() and 0xff shl 8) or (j0[15].toInt() and 0xff)
        for (i in 0..blocks) { j0.copyInto(ctr, i * 16, 0, 12); ctr[i * 16 + 12] = (c ushr 24).toByte(); ctr[i * 16 + 13] = (c ushr 16).toByte(); ctr[i * 16 + 14] = (c ushr 8).toByte(); ctr[i * 16 + 15] = c.toByte(); c++ }
        val ks = crypt(true, false, true, key, null, ctr, 0, ctr.size)
        val out = ByteArray(len) { (d[it].toInt() xor ks[it + 16].toInt()).toByte() }
        val a = aad.toByteArray(); g.add(a); g.add(if (enc) out else d.copyOf(len)); g.len(a.size * 8L, len * 8L)
        val s = g.end(); for (i in 0 until 16) s[i] = (s[i].toInt() xor ks[i].toInt()).toByte()
        if (enc) return out + s.copyOf(tag)
        if (!java.security.MessageDigest.isEqual(s.copyOf(tag), d.copyOfRange(len, d.size))) throw AEADBadTagException("mac check in GCM failed")
        return out
    }
    companion object { const val ENCRYPT_MODE = 1; const val DECRYPT_MODE = 2; fun getInstance(t: String) = Cipher(t.uppercase()) }
}
private class Ghash(h: ByteArray) {
    private val hh = be(h, 0); private val hl = be(h, 8); private var yh = 0L; private var yl = 0L
    private fun be(b: ByteArray, o: Int): Long { var r = 0L; for (i in 0 until 8) r = r shl 8 or (if (o + i < b.size) b[o + i].toLong() and 0xff else 0); return r }
    private fun block(a: Long, b: Long) {
        val xh = yh xor a; val xl = yl xor b; var zh = 0L; var zl = 0L; var vh = hh; var vl = hl
        for (i in 0 until 128) {
            if ((if (i < 64) xh ushr (63 - i) else xl ushr (127 - i)) and 1L != 0L) { zh = zh xor vh; zl = zl xor vl }
            val low = vl and 1L; vl = (vl ushr 1) or (vh shl 63); vh = vh ushr 1; if (low != 0L) vh = vh xor (0xe1L shl 56)
        }
        yh = zh; yl = zl
    }
    fun add(d: ByteArray) { var i = 0; while (i < d.size) { block(be(d, i), be(d, i + 8)); i += 16 } }
    fun len(a: Long, b: Long) = block(a, b)
    fun end(): ByteArray { val r = ByteArray(16); for (i in 0 until 8) { r[i] = (yh ushr (56 - 8 * i)).toByte(); r[8 + i] = (yl ushr (56 - 8 * i)).toByte() }; yh = 0; yl = 0; return r }
}
class KeyGenerator private constructor(private val a: String) {
    private var bits = 256; private var alias: String? = null
    fun init(n: Int) { bits = n }
    fun init(s: android.security.keystore.KeyGenParameterSpec) { alias = s.keystoreAlias; bits = s.keySize }
    fun generateKey(): SecretKey { val b = ByteArray(bits / 8); java.security.SecureRandom().nextBytes(b); alias?.let { arvio.compat.Keychain.set("key.$it", b) }; return SecretKeySpec(b, a) }
    companion object { fun getInstance(a: String, p: String? = null) = KeyGenerator(a) }
}
class Mac private constructor(private val alg: CCHmacAlgorithm, private val size: Int) {
    private var k = ByteArray(0); private val b = java.io.ByteArrayOutputStream()
    fun init(key: Key) { k = key.encoded!!; b.reset() }
    fun update(x: ByteArray) = b.write(x)
    fun doFinal(x: ByteArray): ByteArray { update(x); return doFinal() }
    fun doFinal(): ByteArray { val d = b.toByteArray(); b.reset(); val r = ByteArray(size); (if (k.isEmpty()) ByteArray(1) else k).usePinned { kp -> (if (d.isEmpty()) ByteArray(1) else d).usePinned { dp -> r.usePinned { CCHmac(alg, kp.addressOf(0), k.size.convert(), dp.addressOf(0), d.size.convert(), it.addressOf(0)) } } }; return r }
    companion object { fun getInstance(a: String) = when (a.uppercase()) { "HMACSHA256" -> Mac(kCCHmacAlgSHA256, 32); "HMACSHA1" -> Mac(kCCHmacAlgSHA1, 20); "HMACSHA512" -> Mac(kCCHmacAlgSHA512, 64); "HMACMD5" -> Mac(kCCHmacAlgMD5, 16); else -> throw java.security.NoSuchAlgorithmException(a) } }
}
