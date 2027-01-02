@file:Suppress("unused", "UNUSED_PARAMETER")
package com.google.android.libraries.identity.googleid
import androidx.credentials.CredentialOption
class GetGoogleIdOption : CredentialOption()
class GetSignInWithGoogleOption internal constructor(val serverClientId: String, val nonce: String?) : CredentialOption() { class Builder(private val id: String) { private var n: String? = null; fun setNonce(s: String?) = apply { n = s }; fun build() = GetSignInWithGoogleOption(id, n) } }
class GoogleIdTokenParsingException(e: Throwable? = null) : Exception(e)
class GoogleIdTokenCredential private constructor(val idToken: String) { companion object { const val TYPE_GOOGLE_ID_TOKEN_CREDENTIAL = "com.google.android.libraries.identity.googleid.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL"; fun createFrom(b: android.os.Bundle) = GoogleIdTokenCredential(b.getString("token") ?: throw GoogleIdTokenParsingException()) } }
