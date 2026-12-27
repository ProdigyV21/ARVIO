package com.arflix.tv.data.repository

import com.arflix.tv.ui.screens.home.TvHomeStyle
import com.arflix.tv.ui.screens.home.storeTvHomeStyle
import com.arflix.tv.util.AppLogger

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.arflix.tv.data.model.Profile
import com.arflix.tv.data.model.ProfileColors
import com.arflix.tv.util.profilesDataStore
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ProfileRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val authRepository: AuthRepository,
    private val profileAvatarImageManager: ProfileAvatarImageManager,
    private val invalidationBus: CloudSyncInvalidationBus
) {
    private val gson = Gson()
    private val profileListType = TypeToken.getParameterized(List::class.java, Profile::class.java).type

    companion object {
        private val PROFILES_KEY = stringPreferencesKey("profiles")
        private val ACTIVE_PROFILE_KEY = stringPreferencesKey("active_profile_id")
        // The profile chosen last on this device. Unlike the active one it survives "switch profile"
        // and is never taken from the cloud: the picker starts on it and a kids profile guards it.
        private val LAST_PROFILE_KEY = stringPreferencesKey("last_profile_id")
        // Profiles deleted on this device; the cloud merge removes only these (ProfileListMerge).
        private val DELETED_PROFILE_IDS_KEY = stringSetPreferencesKey("deleted_profile_ids")
    }

    /** Ids of the profiles the user deleted on this device. */
    suspend fun getDeletedProfileIds(): Set<String> =
        context.profilesDataStore.data.first()[DELETED_PROFILE_IDS_KEY].orEmpty()

    /**
     * Flow of all profiles
     */
    val profiles: Flow<List<Profile>> = context.profilesDataStore.data.map { prefs ->
        decodeProfiles(prefs[PROFILES_KEY])
    }

    /**
     * Flow of the active profile ID
     */
    val activeProfileId: Flow<String?> = context.profilesDataStore.data.map { prefs ->
        prefs[ACTIVE_PROFILE_KEY]
    }

    /** The profile chosen last on this device, also after "switch profile". */
    val lastProfileId: Flow<String?> = context.profilesDataStore.data.map { prefs ->
        prefs[LAST_PROFILE_KEY] ?: prefs[ACTIVE_PROFILE_KEY]
    }

    suspend fun rememberLastProfile(profileId: String) {
        context.profilesDataStore.edit { prefs -> prefs[LAST_PROFILE_KEY] = profileId }
    }

    /**
     * Flow of the active profile
     */
    val activeProfile: Flow<Profile?> = context.profilesDataStore.data.map { prefs ->
        val activeId = prefs[ACTIVE_PROFILE_KEY] ?: return@map null
        decodeProfiles(prefs[PROFILES_KEY]).find { it.id == activeId }
    }

    /**
     * Get all profiles (one-shot)
     */
    suspend fun getProfiles(): List<Profile> = profiles.first()

    /**
     * Get active profile ID (one-shot)
     */
    suspend fun getActiveProfileId(): String? = activeProfileId.first()

    /**
     * Get active profile (one-shot)
     */
    suspend fun getActiveProfile(): Profile? = activeProfile.first()

    /**
     * Check if profiles exist
     */
    suspend fun hasProfiles(): Boolean = getProfiles().isNotEmpty()

    /**
     * Create a new profile
     */
    suspend fun createProfile(
        name: String,
        avatarColor: Long,
        avatarId: Int = 0,
        isKidsProfile: Boolean = false,
        kidsAgeLevel: String? = null,
        parentPin: String? = null
    ): Profile {
        val profile = Profile(
            name = name,
            avatarColor = avatarColor,
            avatarId = avatarId,
            isKidsProfile = isKidsProfile,
            kidsAgeLevel = kidsAgeLevel,
            parentPin = parentPin,
            updatedAt = System.currentTimeMillis()
        )

        // Written down rather than left to the default: an older app on the account can drop the
        // field from the cloud, and a profile without it is taken for one from before Cards + hero.
        context.effectiveSettingsDataStore.edit { it.storeTvHomeStyle(profile.id, TvHomeStyle.CARDS_HERO) }

        context.profilesDataStore.edit { prefs ->
            val currentList = decodeProfiles(prefs[PROFILES_KEY]).toMutableList()
            currentList.add(profile)
            prefs[PROFILES_KEY] = encodeProfiles(currentList)
        }
        invalidationBus.markDirty(CloudSyncScope.PROFILES, profile.id, "create profile")
        pushProfilesStateToCloud()

        return profile
    }

    /**
     * Update an existing profile
     */
    suspend fun updateProfile(profile: Profile) {
        // Every call is a user edit; selecting a profile goes through setActiveProfile instead.
        val profile = profile.copy(updatedAt = System.currentTimeMillis())
        context.profilesDataStore.edit { prefs ->
            val currentList = decodeProfiles(prefs[PROFILES_KEY]).toMutableList()
            val index = currentList.indexOfFirst { it.id == profile.id }
            if (index >= 0) {
                currentList[index] = profile
                prefs[PROFILES_KEY] = encodeProfiles(currentList)
            }
        }
        invalidationBus.markDirty(CloudSyncScope.PROFILES, profile.id, "update profile")
        pushProfilesStateToCloud()
    }

    /**
     * Delete a profile
     */
    suspend fun deleteProfile(profileId: String) {
        context.profilesDataStore.edit { prefs ->
            val currentList = decodeProfiles(prefs[PROFILES_KEY]).toMutableList()
            currentList.removeAll { it.id == profileId }
            prefs[PROFILES_KEY] = encodeProfiles(currentList)
            prefs[DELETED_PROFILE_IDS_KEY] = prefs[DELETED_PROFILE_IDS_KEY].orEmpty() + profileId

            // If we deleted the active profile, clear it
            if (prefs[ACTIVE_PROFILE_KEY] == profileId) {
                prefs.remove(ACTIVE_PROFILE_KEY)
            }
        }
        profileAvatarImageManager.clearLocalAvatar(profileId)
        invalidationBus.markDirty(CloudSyncScope.PROFILES, profileId, "delete profile")
        pushProfilesStateToCloud()
    }

    /**
     * Set the active profile
     */
    suspend fun setActiveProfile(profileId: String) {
        context.profilesDataStore.edit { prefs ->
            prefs[ACTIVE_PROFILE_KEY] = profileId
            prefs[LAST_PROFILE_KEY] = profileId

            // Update lastUsedAt
            val currentList = decodeProfiles(prefs[PROFILES_KEY]).toMutableList()
            val index = currentList.indexOfFirst { it.id == profileId }
            if (index >= 0) {
                currentList[index] = currentList[index].copy(lastUsedAt = System.currentTimeMillis())
                prefs[PROFILES_KEY] = encodeProfiles(currentList)
            }
        }
        invalidationBus.markDirty(CloudSyncScope.PROFILES, profileId, "set active profile")
        pushProfilesStateToCloud()
    }

    /**
     * Clear active profile (for switching)
     */
    suspend fun clearActiveProfile() {
        context.profilesDataStore.edit { prefs ->
            if (prefs[LAST_PROFILE_KEY] == null) prefs[ACTIVE_PROFILE_KEY]?.let { prefs[LAST_PROFILE_KEY] = it }
            prefs.remove(ACTIVE_PROFILE_KEY)
        }
        invalidationBus.markDirty(CloudSyncScope.PROFILES, reason = "clear active profile")
        pushProfilesStateToCloud()
    }

    suspend fun replaceProfilesFromCloud(
        profiles: List<Profile>,
        activeProfileId: String?
    ) {
        val localProfilesById = getProfiles().associateBy { it.id }
        val mergedProfiles = profiles.map { cloudProfile ->
            val localProfile = localProfilesById[cloudProfile.id]
            if (localProfile != null && ProfileListMerge.keepsLocalPhoto(localProfile, cloudProfile)) {
                cloudProfile.copy(
                    avatarId = 0,
                    avatarImageVersion = localProfile.avatarImageVersion,
                    avatarImageStoragePath = localProfile.avatarImageStoragePath
                )
            } else {
                cloudProfile
            }
        }

        context.profilesDataStore.edit { prefs ->
            prefs[PROFILES_KEY] = gson.toJson(mergedProfiles)
            if (!activeProfileId.isNullOrBlank() && mergedProfiles.any { it.id == activeProfileId }) {
                prefs[ACTIVE_PROFILE_KEY] = activeProfileId
            } else if (mergedProfiles.isNotEmpty()) {
                prefs[ACTIVE_PROFILE_KEY] = mergedProfiles.first().id
            } else {
                prefs.remove(ACTIVE_PROFILE_KEY)
            }
        }
        if (!invalidationBus.isApplyingRemoteState) {
            pushProfilesStateToCloud()
        }
    }

    private suspend fun pushProfilesStateToCloud() {
        val userId = authRepository.getCurrentUserIdForSync() ?: return
        val profiles = getProfiles()
        val activeProfileId = getActiveProfileId()
        val deletedIds = getDeletedProfileIds()
        authRepository.mutateAccountSyncPayload { root ->
            // Merged into the account's list, not replacing it: see ProfileListMerge.
            val merged = ProfileListMerge.merge(
                local = JSONObject()
                    .put("activeProfileId", activeProfileId ?: JSONObject.NULL)
                    .put("profiles", JSONArray(gson.toJson(profiles))),
                remote = root,
                localDeleted = deletedIds
            )
            root.put("activeProfileId", merged.opt("activeProfileId") ?: JSONObject.NULL)
            root.put("profiles", merged.getJSONArray("profiles"))
            merged.optJSONArray(ProfileListMerge.DELETED_KEY)?.let { root.put(ProfileListMerge.DELETED_KEY, it) }
            root.put(
                "profileAvatarImagesById",
                profileAvatarImageManager.buildInlineAvatarImagesJson(
                    decodeProfiles(merged.getJSONArray("profiles").toString()),
                    root.optJSONObject("profileAvatarImagesById")
                )
            )
            root.put("userId", userId)
        }
    }

    /**
     * Create a default profile if none exist
     */
    suspend fun createDefaultProfileIfNeeded(): Profile? {
        if (hasProfiles()) return null
        return createProfile(
            name = "Profile 1",
            avatarColor = ProfileColors.colors[0]
        )
    }

    private fun decodeProfiles(json: String?): List<Profile> {
        if (json.isNullOrBlank()) return emptyList()
        return try {
            gson.fromJson<List<Profile>>(json, profileListType) ?: emptyList()
        } catch (e: Exception) {
            AppLogger.e("ProfileRepository", "Error getting profiles from network", e)
            emptyList()
        }
    }

    private fun encodeProfiles(profiles: List<Profile>): String {
        return gson.toJson(profiles, profileListType)
    }
}
