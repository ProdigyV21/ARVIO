package android.security.keystore
object KeyProperties { const val KEY_ALGORITHM_AES = "AES"; const val PURPOSE_ENCRYPT = 1; const val PURPOSE_DECRYPT = 2; const val BLOCK_MODE_GCM = "GCM"; const val ENCRYPTION_PADDING_NONE = "NoPadding" }
class KeyGenParameterSpec private constructor(val keystoreAlias: String, val keySize: Int) {
    class Builder(private val a: String, purposes: Int) { private var n = 256; fun setBlockModes(vararg m: String) = this; fun setEncryptionPaddings(vararg m: String) = this; fun setKeySize(k: Int) = apply { n = k }; fun build() = KeyGenParameterSpec(a, n) }
}
