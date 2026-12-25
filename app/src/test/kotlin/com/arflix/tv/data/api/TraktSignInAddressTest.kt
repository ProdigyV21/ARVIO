package com.arflix.tv.data.api

import com.arflix.tv.di.AppModule
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test

class TraktSignInAddressTest {
    @Test fun signInAndRenewalUseTheAuthAddressWhileDataStaysOnTheApiAddress() = runBlocking {
        val urls = mutableListOf<String>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            urls += chain.request().url.toString()
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body("{}".toResponseBody("application/json".toMediaType())).build()
        }.build()

        for (api in listOf(AppModule.provideTraktAuthApi(client), AppModule.provideTraktApi(client))) {
            urls.clear()
            api.getDeviceCode(DeviceCodeRequest("id"))
            api.pollToken(TokenPollRequest(code = "code", clientId = "id", clientSecret = "secret"))
            api.refreshToken(RefreshTokenRequest(refreshToken = "refresh", clientId = "id", clientSecret = "secret"))
            api.getLastActivities(auth = "Bearer token", clientId = "id")
            assertEquals(
                listOf(
                    "https://auth.trakt.tv/oauth/device/code",
                    "https://auth.trakt.tv/oauth/device/token",
                    "https://auth.trakt.tv/oauth/token",
                    "https://api.trakt.tv/sync/last_activities"
                ),
                urls
            )
        }
    }
}
