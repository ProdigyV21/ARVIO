@file:Suppress("unused", "UNUSED_PARAMETER")
package androidx.credentials
abstract class CredentialOption
abstract class Credential(val type: String, val data: android.os.Bundle)
class CustomCredential(type: String, data: android.os.Bundle) : Credential(type, data)
class GetCredentialRequest internal constructor(val credentialOptions: List<CredentialOption>) { class Builder { private val l = ArrayList<CredentialOption>(); fun addCredentialOption(o: CredentialOption) = apply { l.add(o) }; fun build() = GetCredentialRequest(l) } }
class GetCredentialResponse(val credential: Credential)
interface CredentialManager
