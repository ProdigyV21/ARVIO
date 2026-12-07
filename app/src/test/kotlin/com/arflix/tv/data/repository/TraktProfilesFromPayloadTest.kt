package com.arflix.tv.data.repository

import android.app.Application
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
class TraktProfilesFromPayloadTest {
    @Test fun legacySharedTokenEntriesStillMarkTheirProfiles() {
        val root = JSONObject(
            """{"traktTokens":{
                "a":{"accessToken":"x","refreshToken":"y"},
                "b":{"access_token":"x"},
                "c":{"updatedAt":5},
                "":{"accessToken":"x"}}}"""
        )
        assertEquals(setOf("a", "b"), traktProfileIdsFromPayload(root))
    }

    @Test fun theSyncedTrackingChoiceMarksTraktProfilesWithoutAnyCredential() {
        val root = JSONObject(
            """{"mdbListSyncByProfile":{
                "provider":{"provider":"TRAKT"},
                "writes":{"provider":"MDBLIST","writeToTrakt":true},
                "reads":{"provider":"SIMKL","continueWatchingReadMode":"both"},
                "mdblist":{"provider":"MDBLIST","mdbListApiKey":"k","writeToTrakt":false},
                "none":{"provider":"NONE"}}}"""
        )
        assertEquals(setOf("provider", "writes", "reads"), traktProfileIdsFromPayload(root))
    }

    @Test fun aPayloadWithoutTraktMarksNothing() {
        assertEquals(emptySet<String>(), traktProfileIdsFromPayload(JSONObject("{}")))
    }
}
