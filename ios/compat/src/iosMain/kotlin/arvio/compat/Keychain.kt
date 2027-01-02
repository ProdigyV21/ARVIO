package arvio.compat

import java.io.File
import java.nio.charset.toBytes
import java.nio.charset.toNSData
import kotlinx.cinterop.*
import platform.CoreFoundation.*
import platform.Foundation.*
import platform.Security.*

/** Small secrets in the iOS keychain. A build without signing (the simulator in CI) has no keychain: then a file keeps them. */
internal object Keychain {
    private val cache = java.util.concurrent.ConcurrentHashMap<String, ByteArray>()
    private fun query(k: String, more: Map<Any?, Any?> = emptyMap()): CFDictionaryRef? {
        val m: Map<Any?, Any?> = mapOf<Any?, Any?>(CFBridgingRelease(CFRetain(kSecClass)) to CFBridgingRelease(CFRetain(kSecClassGenericPassword)), CFBridgingRelease(CFRetain(kSecAttrService)) to "arvio", CFBridgingRelease(CFRetain(kSecAttrAccount)) to k) + more
        @Suppress("UNCHECKED_CAST") return CFBridgingRetain(m as Any) as CFDictionaryRef?
    }
    private fun c(x: CFTypeRef?) = CFBridgingRelease(CFRetain(x))
    private fun file(k: String) = File((NSSearchPathForDirectoriesInDomains(NSLibraryDirectory, NSUserDomainMask, true)[0] as String) + "/Private", k.replace('/', '_'))
    fun get(k: String): ByteArray? = cache[k] ?: read(k)?.also { cache[k] = it }
    private fun read(k: String): ByteArray? = memScoped {
        val q = query(k, mapOf(c(kSecReturnData) to true, c(kSecMatchLimit) to c(kSecMatchLimitOne)))
        val r = alloc<CFTypeRefVar>()
        val s = SecItemCopyMatching(q, r.ptr); CFRelease(q)
        if (s == errSecSuccess) (CFBridgingRelease(r.value) as? NSData)?.toBytes() else file(k).takeIf { it.exists() }?.let { it.inputStream().use { i -> i.readAllBytes() } }
    }
    fun set(k: String, v: ByteArray?) {
        val q = query(k); SecItemDelete(q); CFRelease(q); cache.remove(k)
        if (v == null) { file(k).delete(); return }
        cache[k] = v
        val a = query(k, mapOf(c(kSecValueData) to v.toNSData(), c(kSecAttrAccessible) to c(kSecAttrAccessibleAfterFirstUnlock)))
        val s = SecItemAdd(a, null); CFRelease(a)
        if (s != errSecSuccess) { val f = file(k); f.parentFile?.mkdirs(); java.io.FileOutputStream(f).use { it.write(v) } }
    }
}
private fun File.inputStream() = java.io.FileInputStream(this)
