package com.arflix.tv.data.repository

import android.content.Context
import com.arflix.tv.R
import com.arflix.tv.util.Constants
import com.arflix.tv.util.AuthEmailValidator
import com.arflix.tv.util.appString
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

data class TvDeviceAuthSession(
    val userCode: String,
    val deviceCode: String,
    val verificationUrl: String,
    val expiresInSeconds: Int,
    val intervalSeconds: Int
)

enum class TvDeviceAuthStatusType {
    PENDING,
    APPROVED,
    EXPIRED,
    ERROR
}

data class TvDeviceAuthStatus(
    val status: TvDeviceAuthStatusType,
    val accessToken: String? = null,
    val refreshToken: String? = null,
    val email: String? = null,
    val message: String? = null
)

data class TvDeviceAuthCompleteResult(
    val ok: Boolean,
    val message: String? = null
)

@Singleton
class TvDeviceAuthRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun startSession(): Result<TvDeviceAuthSession> {
        return withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder()
                    .url(Constants.TV_AUTH_START_URL)
                    .header("apikey", Constants.APP_ANON_KEY)
                    .header("Authorization", "Bearer ${Constants.APP_ANON_KEY}")
                    .post("{}".toRequestBody(jsonMediaType))
                    .build()

                okHttpClient.newCall(request).execute().use { response ->
                    val body = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        throw IllegalStateException(parseError(body, context.appString(R.string.tv_link_failed_start)))
                    }
                    val json = JSONObject(body)
                    val userCode = json.getString("user_code")
                    val verificationUrl = json.optString("verification_url")
                        .ifBlank { json.optString("verification_uri") }
                        .ifBlank { "https://auth.arvio.tv/?code=${java.net.URLEncoder.encode(userCode, "UTF-8")}" }
                    Result.success(TvDeviceAuthSession(
                        userCode = userCode,
                        deviceCode = json.getString("device_code"),
                        verificationUrl = verificationUrl,
                        expiresInSeconds = json.optInt("expires_in", 600),
                        intervalSeconds = json.optInt("interval", 3)
                    ))
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: java.io.IOException) {
                Result.failure(e)
            } catch (e: org.json.JSONException) {
                Result.failure(e)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    suspend fun pollStatus(deviceCode: String): Result<TvDeviceAuthStatus> {
        return withContext(Dispatchers.IO) {
            try {
                val payload = JSONObject().put("device_code", deviceCode).toString()
                val statusRequest = Request.Builder()
                    .url(Constants.TV_AUTH_STATUS_URL)
                    .header("apikey", Constants.APP_ANON_KEY)
                    .header("Authorization", "Bearer ${Constants.APP_ANON_KEY}")
                    .post(payload.toRequestBody(jsonMediaType))
                    .build()

                okHttpClient.newCall(statusRequest).execute().use outerUse@{ response ->
                    val body = response.body?.string().orEmpty()
                    if (response.code == 404) {
                        // Backward compatibility for older deployments still using /tv-auth-poll
                        val pollRequest = Request.Builder()
                            .url(Constants.TV_AUTH_POLL_URL)
                            .header("apikey", Constants.APP_ANON_KEY)
                            .header("Authorization", "Bearer ${Constants.APP_ANON_KEY}")
                            .post(payload.toRequestBody(jsonMediaType))
                            .build()
                        okHttpClient.newCall(pollRequest).execute().use { fallback ->
                            val fallbackBody = fallback.body?.string().orEmpty()
                            if (!fallback.isSuccessful) {
                                throw IllegalStateException(parseError(fallbackBody, context.appString(R.string.tv_link_failed_poll)))
                            }
                            return@outerUse Result.success(parseStatus(fallbackBody))
                        }
                    }
                    if (!response.isSuccessful) {
                        throw IllegalStateException(parseError(body, context.appString(R.string.tv_link_failed_poll)))
                    }
                    Result.success(parseStatus(body))
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: java.io.IOException) {
                Result.failure(e)
            } catch (e: org.json.JSONException) {
                Result.failure(e)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    suspend fun completeWithEmailPassword(
        userCode: String,
        email: String,
        password: String,
        intent: String
    ): Result<TvDeviceAuthCompleteResult> {
        val normalizedEmail = AuthEmailValidator.normalize(email)
        val isSignup = intent.equals("signup", ignoreCase = true)
        AuthEmailValidator.validate(normalizedEmail, rejectDisposable = isSignup)?.let { messageRes ->
            val message = context.appString(messageRes)
            return Result.failure(IllegalArgumentException(message))
        }
        return withContext(Dispatchers.IO) {
            try {
                val payload = JSONObject()
                    .put("code", userCode)
                    .put("email", normalizedEmail)
                    .put("password", password)
                    .put("intent", intent)
                    .toString()

                val request = Request.Builder()
                    .url(Constants.TV_AUTH_COMPLETE_URL)
                    .header("apikey", Constants.APP_ANON_KEY)
                    .header("Authorization", "Bearer ${Constants.APP_ANON_KEY}")
                    .post(payload.toRequestBody(jsonMediaType))
                    .build()

                okHttpClient.newCall(request).execute().use { response ->
                    val body = response.body?.string().orEmpty()
                    // A new account waits for the link in its email. Opening that link approves this code,
                    // so the caller waits for it like for any other approval.
                    if (response.code == 403 && needsEmailConfirmation(body)) {
                        return@use Result.success(
                            TvDeviceAuthCompleteResult(ok = false, message = context.appString(R.string.auth_verify_email))
                        )
                    }
                    if (!response.isSuccessful) {
                        throw IllegalStateException(parseError(body, context.appString(R.string.tv_link_failed)))
                    }
                    Result.success(TvDeviceAuthCompleteResult(ok = true))
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: java.io.IOException) {
                Result.failure(e)
            } catch (e: org.json.JSONException) {
                Result.failure(e)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    private fun needsEmailConfirmation(body: String): Boolean = try {
        JSONObject(body).optString("code") == "email_confirmation_required"
    } catch (e: org.json.JSONException) {
        false
    }

    private fun parseError(body: String, fallback: String): String {
        return try {
            val json = JSONObject(body)
            json.optString("error").ifBlank {
                json.optString("message").ifBlank {
                    json.optString("error_description").ifBlank { fallback }
                }
            }
        } catch (e: org.json.JSONException) {
            fallback
        } catch (e: Exception) {
            fallback
        }
    }

    private fun parseStatus(body: String): TvDeviceAuthStatus {
        val json = JSONObject(body)
        val status = when (json.optString("status").lowercase()) {
            "pending" -> TvDeviceAuthStatusType.PENDING
            "approved" -> TvDeviceAuthStatusType.APPROVED
            "expired" -> TvDeviceAuthStatusType.EXPIRED
            else -> TvDeviceAuthStatusType.ERROR
        }
        return TvDeviceAuthStatus(
            status = status,
            accessToken = json.optString("access_token").ifBlank { null },
            refreshToken = json.optString("refresh_token").ifBlank { null },
            email = json.optString("email").ifBlank { null },
            message = json.optString("message").ifBlank { null }
        )
    }
}
