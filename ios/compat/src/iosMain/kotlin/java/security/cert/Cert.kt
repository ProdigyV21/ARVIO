package java.security.cert

open class CertificateException(message: String? = null) : java.security.GeneralSecurityException(message)
abstract class Certificate { open val encoded: ByteArray get() = ByteArray(0) }
abstract class X509Certificate : Certificate()
