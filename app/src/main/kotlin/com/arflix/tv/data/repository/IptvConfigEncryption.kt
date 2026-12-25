package com.arflix.tv.data.repository

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal fun encryptConfigValue(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isBlank()) return ""
    if (trimmed.startsWith(ENC_PREFIX)) return trimmed
    return runCatching { ENC_PREFIX + encryptAesGcm(trimmed) }.getOrDefault(trimmed)
}

internal fun decryptConfigValue(stored: String): String {
    val trimmed = stored.trim()
    if (trimmed.isBlank()) return ""
    if (!trimmed.startsWith(ENC_PREFIX)) return trimmed
    val payload = trimmed.removePrefix(ENC_PREFIX)
    return runCatching { decryptAesGcm(payload) }.getOrElse { "" }
}

private fun encryptAesGcm(plainText: String): String {
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
    val iv = cipher.iv
    val encrypted = cipher.doFinal(plainText.toByteArray(StandardCharsets.UTF_8))
    val ivPart = Base64.encodeToString(iv, Base64.NO_WRAP)
    val dataPart = Base64.encodeToString(encrypted, Base64.NO_WRAP)
    return "$ivPart:$dataPart"
}

private fun decryptAesGcm(payload: String): String {
    val split = payload.split(":", limit = 2)
    require(split.size == 2) { "Invalid encrypted payload" }
    val iv = Base64.decode(split[0], Base64.NO_WRAP)
    val encrypted = Base64.decode(split[1], Base64.NO_WRAP)
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), GCMParameterSpec(128, iv))
    val plain = cipher.doFinal(encrypted)
    return String(plain, StandardCharsets.UTF_8)
}

private fun getOrCreateSecretKey(): SecretKey {
    val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
    (keyStore.getKey(CONFIG_KEY_ALIAS, null) as? SecretKey)?.let { return it }

    val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
    val spec = KeyGenParameterSpec.Builder(
        CONFIG_KEY_ALIAS,
        KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
    )
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .setKeySize(256)
        .build()
    keyGenerator.init(spec)
    return keyGenerator.generateKey()
}

const private val ENC_PREFIX = "encv1:"

const private val ANDROID_KEYSTORE = "AndroidKeyStore"

const private val CONFIG_KEY_ALIAS = "arvio_iptv_config_v1"
