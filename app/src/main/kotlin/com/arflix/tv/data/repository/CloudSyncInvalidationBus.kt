package com.arflix.tv.data.repository

import kotlinx.coroutines.asContextElement
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

enum class CloudSyncScope {
    PROFILE_SETTINGS,
    PROFILES,
    ADDONS,
    CATALOGS,
    IPTV,
    WATCHLIST,
    LOCAL_HISTORY,
    ACCOUNT,
    PLUGINS,

    /** Settings the screens already follow live, such as the music library. */
    OBSERVED_SETTINGS
}

data class CloudSyncInvalidation(
    val scope: CloudSyncScope,
    val profileId: String? = null,
    val reason: String = "",
    val changedAt: Long = System.currentTimeMillis()
)

@Singleton
class CloudSyncInvalidationBus @Inject constructor() {
    private val _events = MutableSharedFlow<CloudSyncInvalidation>(
        replay = 1,
        extraBufferCapacity = 64
    )
    val events: SharedFlow<CloudSyncInvalidation> = _events.asSharedFlow()

    private val restoring = ThreadLocal<Boolean>()

    /** Asked from inside a remote restore. What the user does meanwhile, elsewhere, is not part of it. */
    val isApplyingRemoteState: Boolean
        get() = restoring.get() == true

    fun markDirty(scope: CloudSyncScope, profileId: String? = null, reason: String = "") {
        if (isApplyingRemoteState) return
        markUserDirty(scope, profileId, reason)
    }

    /** Explicit user edits must not be swallowed by an unrelated in-flight remote restore. */
    fun markUserDirty(scope: CloudSyncScope, profileId: String? = null, reason: String = "") {
        _events.tryEmit(
            CloudSyncInvalidation(
                scope = scope,
                profileId = profileId?.trim()?.takeIf { it.isNotBlank() },
                reason = reason
            )
        )
    }

    suspend fun <T> suppressDuringRemoteApply(block: suspend () -> T): T =
        withContext(restoring.asContextElement(true)) { block() }
}
