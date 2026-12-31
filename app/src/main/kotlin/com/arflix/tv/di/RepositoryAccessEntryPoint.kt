package com.arflix.tv.di

import com.arflix.tv.data.api.TmdbApi
import com.arflix.tv.data.repository.CloudSyncInvalidationBus
import com.arflix.tv.data.repository.KidsContentFilter
import com.arflix.tv.data.repository.MediaRepository
import com.arflix.tv.data.repository.ProfileManager
import com.arflix.tv.data.repository.ProfileRepository
import com.arflix.tv.data.repository.ReleaseCalendarRepository
import com.arflix.tv.data.repository.StreamRepository
import com.arflix.tv.data.repository.TraktRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@EntryPoint
@InstallIn(SingletonComponent::class)
interface RepositoryAccessEntryPoint {
    fun streamRepository(): StreamRepository
    fun mediaRepository(): MediaRepository
    fun profileRepository(): ProfileRepository
    fun profileManager(): ProfileManager
    fun cloudSyncInvalidationBus(): CloudSyncInvalidationBus
    fun tmdbApi(): TmdbApi
    fun releaseCalendarRepository(): ReleaseCalendarRepository

    /** The discover filter "hide watched" reads the watched lists from here. */
    fun traktRepository(): TraktRepository
    fun weTrakrRepository(): com.arflix.tv.data.repository.wetrakr.WeTrakrRepository

    fun kidsContentFilter(): KidsContentFilter

    /** AI dubbing of a live channel ends when nobody has pressed anything for long. */
    fun idleReturnCoordinator(): com.arflix.tv.data.repository.IdleReturnCoordinator
}
