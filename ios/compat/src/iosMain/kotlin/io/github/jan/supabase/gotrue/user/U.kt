package io.github.jan.supabase.gotrue.user
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
@Serializable data class UserInfo(val id: String, val email: String? = null, val role: String? = null)
@Serializable data class UserSession(@SerialName("access_token") val accessToken: String, @SerialName("refresh_token") val refreshToken: String, @SerialName("expires_in") val expiresIn: Long = 0, @SerialName("token_type") val tokenType: String = "bearer", val user: UserInfo? = null, val type: String = "", val expiresAt: Instant = Clock.System.now() + expiresIn.seconds)
