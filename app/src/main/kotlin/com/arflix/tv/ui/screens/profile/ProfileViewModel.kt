package com.arflix.tv.ui.screens.profile

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arflix.tv.R
import com.arflix.tv.data.model.KidsAgeLevel
import com.arflix.tv.data.model.Profile
import com.arflix.tv.data.model.ProfileColors
import com.arflix.tv.data.repository.CloudSyncRepository
import com.arflix.tv.data.repository.AuthRepository
import com.arflix.tv.data.repository.AuthState
import com.arflix.tv.data.repository.ProfileManager
import com.arflix.tv.data.repository.ProfileAvatarImageManager
import com.arflix.tv.data.repository.ProfileRepository
import com.arflix.tv.data.repository.TraktRepository
import com.arflix.tv.data.repository.WatchHistoryRepository
import com.arflix.tv.data.repository.WatchlistRepository
import com.arflix.tv.data.repository.IptvRepository
import com.arflix.tv.data.repository.TvDeviceAuthRepository
import com.arflix.tv.data.repository.TvDeviceAuthSession
import com.arflix.tv.data.repository.TvDeviceAuthStatusType
import com.arflix.tv.ui.components.ToastType
import com.arflix.tv.util.AuthEmailValidator
import com.arflix.tv.util.AppLogger
import com.arflix.tv.util.KidsGate
import com.arflix.tv.util.PinAttempts
import com.arflix.tv.util.PinUtil
import com.arflix.tv.util.appString
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

data class ProfileUiState(
    val profiles: List<Profile> = emptyList(),
    val activeProfile: Profile? = null,
    val isLoading: Boolean = true,
    val isSwitchingProfile: Boolean = false,
    val isManageMode: Boolean = false,
    // The profile being opened: set once every PIN is given, starts the choose animation.
    val selectingProfile: Profile? = null,
    // Chosen last on this device (ProfileRepository.lastProfileId): where the picker starts, and
    // the profile whose parent PIN guards the way out when it is a kids profile.
    val lastProfileId: String? = null,
    // The kids profile whose parent PIN was given: not asked again for it until the parent is done
    // managing or adding, because then the phone or the remote goes back to the child.
    val parentUnlockedId: String? = null,
    // What waits for the parent PIN of a kids profile that is being left.
    val pendingGateAction: ProfileGateAction? = null,
    // The profile that was just added: the picker moves to it.
    val createdProfileId: String? = null,
    // Add / edit profile state
    val editorPage: ProfileEditorPage = ProfileEditorPage.NAME,
    val isSavingProfile: Boolean = false,
    val showAddDialog: Boolean = false,
    val newProfileName: String = "",
    val selectedColorIndex: Int = 0,
    val selectedAvatarId: Int = 0, // 0 = letter, 1-84 = older icons, 85+ = ProfilePictures
    val selectedAvatarImageUri: String? = null,
    val useCustomAvatarImage: Boolean = false,
    val isKidsProfile: Boolean = false,
    val kidsAgeLevel: KidsAgeLevel = KidsAgeLevel.DEFAULT,
    // Hashed parent PIN chosen in this dialog, before the profile is saved with it.
    val pendingParentPin: String? = null,
    // Edit profile dialog state
    val editingProfile: Profile? = null,
    // Toast state
    val toastMessage: String? = null,
    val toastType: ToastType = ToastType.SUCCESS,
    val showToast: Boolean = false,
    // PIN dialog state
    val showPinDialog: Boolean = false,
    val pinDialogMode: String = "", // "verify" or "setup"
    val pendingProfileForPin: Profile? = null,
    val pinContext: String = "", // "select", "edit" or one of ProfileViewModel.PIN_CONTEXT_*
    val pinError: String = "", // Error message for wrong PIN
    // "Forgot PIN?": the account sign-in that lets someone choose a new one.
    val pinRecovery: PinRecovery? = null,
    // Cloud auth state
    val showCloudPairDialog: Boolean = false,
    val showCloudEmailPasswordDialog: Boolean = false,
    val cloudVerificationUrl: String? = null,
    val cloudUserCode: String? = null,
    val isCloudAuthWorking: Boolean = false,
    val isCloudConnected: Boolean = false,
    val cloudRestoreFailed: Boolean = false
)

/** The pages of adding a profile (in this order) and of editing one (from [LIST] and back). */
enum class ProfileEditorPage { LIST, NAME, PICTURE, KIDS }

/** What was asked while a kids profile was guarding the picker. */
sealed interface ProfileGateAction {
    data class Open(val profile: Profile) : ProfileGateAction
    data object Add : ProfileGateAction
    data object Manage : ProfileGateAction
}

/** A forgotten PIN of [profile], and what asked for it. */
data class PinRecovery(val profile: Profile, val isParentPin: Boolean, val pinContext: String)

/** The kids profile whose parent PIN is needed to get out of it, unless it was just given. */
internal val ProfileUiState.guard: Profile?
    get() = KidsGate.guarding(profiles, lastProfileId)?.takeIf { it.id != parentUnlockedId }

/** The parent PIN counts for one job: once that is done, it is asked again. */
private fun ProfileUiState.lockedUnlessManaging(): ProfileUiState = if (isManageMode) this else copy(parentUnlockedId = null)

/** The stored PIN the open pad asks for. */
internal val ProfileUiState.expectedPin: String?
    get() = pendingProfileForPin?.let {
        if (pinContext.startsWith(ProfileViewModel.PIN_CONTEXT_PARENT_PREFIX)) it.parentPin else it.pin
    }

internal val ProfileUiState.isAddingProfile: Boolean get() = editingProfile == null

internal fun ProfileUiState.canFinishSelection(targetProfileId: String?): Boolean =
    targetProfileId != null && activeProfile?.id == targetProfileId &&
        !isSwitchingProfile && !isManageMode && !showPinDialog

@HiltViewModel
class ProfileViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val authRepository: AuthRepository,
    private val profileRepository: ProfileRepository,
    private val profileManager: ProfileManager,
    private val traktRepository: TraktRepository,
    private val watchHistoryRepository: WatchHistoryRepository,
    private val watchlistRepository: WatchlistRepository,
    private val iptvRepository: IptvRepository,
    private val profileAvatarImageManager: ProfileAvatarImageManager,
    private val cloudSyncRepository: CloudSyncRepository,
    private val tvDeviceAuthRepository: TvDeviceAuthRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(ProfileUiState())
    val uiState: StateFlow<ProfileUiState> = _uiState.asStateFlow()
    private var lastInitialRestoreUserId: String? = null

    private var cloudDeviceCode: String? = null
    private var cloudUserCode: String? = null
    private var cloudVerificationUrl: String? = null
    private var cloudPollIntervalMs: Long = 800L
    private var cloudExpiresAtMs: Long = 0L
    private var cloudPollingJob: Job? = null
    private var cloudAuthJob: Job? = null

    init {
        loadProfiles()
        observeProfiles()
        observeAuthState()
        restoreCloudProfilesForFreshLogin()
    }

    private fun loadProfiles() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true)
            val profiles = profileRepository.getProfiles()
            val activeProfile = profileRepository.getActiveProfile()
            val lastProfileId = profileRepository.lastProfileId.first()
            _uiState.value = _uiState.value.copy(
                profiles = profiles,
                activeProfile = activeProfile,
                lastProfileId = lastProfileId,
                isLoading = false
            )
        }
    }

    private fun observeProfiles() {
        viewModelScope.launch {
            // Together, so the picker never shows profiles before it knows whether one guards them.
            combine(profileRepository.profiles, profileRepository.lastProfileId, ::Pair).collect { (profiles, lastId) ->
                _uiState.value = _uiState.value.copy(
                    profiles = profiles,
                    lastProfileId = lastId,
                    isLoading = _uiState.value.isLoading && profiles.isEmpty()
                )
            }
        }
        viewModelScope.launch {
            profileRepository.activeProfile.collect { profile ->
                _uiState.value = _uiState.value.copy(activeProfile = profile)
            }
        }
    }

    private fun restoreCloudProfilesForFreshLogin() {
        viewModelScope.launch {
            authRepository.authState.collect { state ->
                if (state !is AuthState.Authenticated) {
                    lastInitialRestoreUserId = null
                    if (_uiState.value.isLoading) {
                        loadProfiles()
                    }
                    return@collect
                }

                val userId = state.userId
                if (lastInitialRestoreUserId == userId) {
                    return@collect
                }
                // The explicit login flow owns its restore and reports its result.
                if (_uiState.value.isCloudAuthWorking) {
                    lastInitialRestoreUserId = userId
                    return@collect
                }
                if (cloudSyncRepository.hasMeaningfulLocalProfiles()) {
                    return@collect
                }

                lastInitialRestoreUserId = userId
                // Keep profile selector responsive while cloud restore runs. If we
                // already have local profiles, only show them first and restore in
                // the background.
                val hasLocalProfiles = runCatching { profileRepository.getProfiles() }
                    .getOrNull()
                    ?.isNotEmpty() == true
                if (!hasLocalProfiles) {
                    _uiState.value = _uiState.value.copy(isLoading = true)
                }

                val restoreResult = pullCloudProfilesWithRetry(timeoutMs = 18_000L)

                val profiles = profileRepository.getProfiles()
                val activeProfile = profileRepository.getActiveProfile()
                _uiState.value = _uiState.value.copy(
                    profiles = profiles,
                    activeProfile = activeProfile,
                    isLoading = false,
                    cloudRestoreFailed = restoreResult == CloudSyncRepository.RestoreResult.FAILED
                )
            }
        }
    }

    private fun showToast(message: String, type: ToastType = ToastType.SUCCESS) {
        _uiState.value = _uiState.value.copy(
            toastMessage = message,
            toastType = type,
            showToast = true
        )
        viewModelScope.launch {
            delay(3500)
            _uiState.value = _uiState.value.copy(showToast = false)
        }
    }

    fun dismissToast() {
        _uiState.value = _uiState.value.copy(showToast = false)
    }

    /**
     * Preload Continue Watching data when a profile is focused (before selection).
     * This enables instant display when the user actually selects the profile.
     */
    fun preloadForProfile(profile: Profile) {
        viewModelScope.launch {
            traktRepository.preloadContinueWatchingForProfile(profile.id)
        }
    }

    /** The profile did not open in time: the picker can be used again. */
    fun openingFailed() {
        _uiState.value = _uiState.value.copy(selectingProfile = null).lockedUnlessManaging()
    }

    private fun selectProfile(profile: Profile) {
        if (_uiState.value.isSwitchingProfile) return

        _uiState.value = _uiState.value.copy(isSwitchingProfile = true, selectingProfile = profile)
        viewModelScope.launch {
            try {
                val previousProfileId = withContext(Dispatchers.IO) {
                    profileRepository.getActiveProfileId()
                }
                val isSameProfile = previousProfileId == profile.id
                withContext(Dispatchers.Default) {
                    // CRITICAL: Clear ALL profile caches BEFORE switching to ensure complete isolation.
                    // Keep this off the main thread; some profiles carry enough data here to stall
                    // touch devices during the profile tap transition.
                    if (!isSameProfile) {
                        traktRepository.clearAllProfileCaches()
                        watchHistoryRepository.clearProfileCaches()
                        watchlistRepository.clearWatchlistCache()
                        iptvRepository.invalidateCache()
                    }
                }

                // Update ProfileManager cache immediately so profile-scoped keys are correct
                // for any work started after selection.
                profileManager.setCurrentProfileId(profile.id)
                profileManager.setCurrentProfileName(profile.name)

                // Activate any preloaded Continue Watching cache for instant Home population.
                traktRepository.activatePreloadedCache(profile.id)

                // Persist only actual profile changes. Re-selecting the current
                // profile used to mark the full cloud payload dirty on every launch.
                if (!isSameProfile) {
                    withContext(Dispatchers.IO) {
                        profileRepository.setActiveProfile(profile.id)
                    }
                } else {
                    // The cloud can have made it the active one already.
                    withContext(Dispatchers.IO) { profileRepository.rememberLastProfile(profile.id) }
                }

                _uiState.value = _uiState.value.copy(activeProfile = profile)

                viewModelScope.launch(Dispatchers.IO) {
                    if (profileRepository.getActiveProfileId() != profile.id) return@launch
                    runCatching { iptvRepository.warmupFromCacheOnly() }
                }

                // Home performs one throttled cloud pull after its local snapshot is
                // visible. Doing two pulls plus a forced megabyte-sized push here made
                // catalog loading compete with cloud serialization and network traffic.

                // Defer network parsing to keep initial Home navigation smooth. The
                // cache-only warmup above is safe to run immediately because it never
                // touches the provider.
                viewModelScope.launch(Dispatchers.IO) {
                    delay(45_000L)
                    if (profileRepository.getActiveProfileId() != profile.id) return@launch
                    runCatching {
                        iptvRepository.prefetchFreshStartupData()
                    }
                }
            } finally {
                _uiState.value = _uiState.value.copy(isSwitchingProfile = false)
            }
        }
    }

    fun switchProfile() {
        // Clear all caches when leaving a profile to prevent data leakage
        traktRepository.clearAllProfileCaches()
        watchHistoryRepository.clearProfileCaches()
        watchlistRepository.clearWatchlistCache()
        iptvRepository.invalidateCache()

        viewModelScope.launch {
            profileRepository.clearActiveProfile()
        }
    }

    // ========== Add Profile ==========

    fun showAddDialog() {
        if (askParentFirst(ProfileGateAction.Add)) return
        openAddProfile()
    }

    private fun openAddProfile() {
        _uiState.value = _uiState.value.copy(
            showAddDialog = true,
            editingProfile = null,
            editorPage = ProfileEditorPage.NAME,
            newProfileName = "",
            selectedColorIndex = (_uiState.value.profiles.size) % ProfileColors.colors.size,
            selectedAvatarId = 0,
            selectedAvatarImageUri = null,
            useCustomAvatarImage = false,
            isKidsProfile = false,
            kidsAgeLevel = KidsAgeLevel.DEFAULT,
            pendingParentPin = null
        )
    }

    fun hideAddDialog() {
        _uiState.value = _uiState.value.copy(showAddDialog = false).lockedUnlessManaging()
    }

    fun setNewProfileName(name: String) {
        _uiState.value = _uiState.value.copy(newProfileName = name)
    }

    fun setSelectedColorIndex(index: Int) {
        _uiState.value = _uiState.value.copy(
            selectedColorIndex = index,
            selectedAvatarId = 0,
            selectedAvatarImageUri = null,
            useCustomAvatarImage = false
        )
    }

    fun setSelectedAvatarId(id: Int) {
        _uiState.value = _uiState.value.copy(
            selectedAvatarId = id,
            selectedAvatarImageUri = null,
            useCustomAvatarImage = false
        )
    }

    fun setSelectedAvatarImage(uri: String) {
        _uiState.value = _uiState.value.copy(
            selectedAvatarImageUri = uri,
            useCustomAvatarImage = true,
            selectedAvatarId = 0
        )
    }

    fun removeSelectedAvatarImage() {
        _uiState.value = _uiState.value.copy(
            selectedAvatarImageUri = null,
            useCustomAvatarImage = false
        )
    }

    /** Who the profile is for: everything, or a kids profile up to [level]. */
    fun setKidsLevel(level: KidsAgeLevel?) {
        _uiState.value = _uiState.value.copy(
            isKidsProfile = level != null,
            kidsAgeLevel = level ?: _uiState.value.kidsAgeLevel
        )
    }

    fun openEditorPage(page: ProfileEditorPage) {
        _uiState.value = _uiState.value.copy(editorPage = page)
    }

    /** Back: one page earlier. Leaving a page of an existing profile drops what was not saved. */
    fun editorBack() {
        val state = _uiState.value
        if (state.isSavingProfile) return
        val editing = state.editingProfile
        when {
            editing != null && state.editorPage != ProfileEditorPage.LIST -> openEditor(editing)
            editing != null -> hideEditDialog()
            state.editorPage == ProfileEditorPage.KIDS -> openEditorPage(ProfileEditorPage.PICTURE)
            state.editorPage == ProfileEditorPage.PICTURE -> openEditorPage(ProfileEditorPage.NAME)
            else -> hideAddDialog()
        }
    }

    /** This page is done: the next step of a new profile, or save the change to an existing one. */
    fun editorDone() {
        val state = _uiState.value
        if (state.isSavingProfile || state.newProfileName.isBlank()) return
        when {
            state.editingProfile != null -> updateProfile()
            state.editorPage == ProfileEditorPage.NAME -> openEditorPage(ProfileEditorPage.PICTURE)
            state.editorPage == ProfileEditorPage.PICTURE -> openEditorPage(ProfileEditorPage.KIDS)
            else -> createProfile()
        }
    }

    private fun createProfile() {
        val state = _uiState.value
        if (state.newProfileName.isBlank() || state.isSavingProfile) return
        if (state.isKidsProfile && state.pendingParentPin == null) {
            requestParentPinSetup(PIN_CONTEXT_PARENT_SETUP_CREATE)
            return
        }

        _uiState.value = state.copy(isSavingProfile = true)
        viewModelScope.launch {
            val profile = profileRepository.createProfile(
                name = state.newProfileName.trim(),
                avatarColor = ProfileColors.getByIndex(state.selectedColorIndex),
                avatarId = state.selectedAvatarId,
                isKidsProfile = state.isKidsProfile,
                kidsAgeLevel = state.kidsAgeLevel.name.takeIf { state.isKidsProfile },
                parentPin = state.pendingParentPin.takeIf { state.isKidsProfile }
            )
            val selectedImage = state.selectedAvatarImageUri
            if (state.useCustomAvatarImage && !selectedImage.isNullOrBlank()) {
                runCatching {
                    profileAvatarImageManager.importAvatar(profile.id, selectedImage)
                }.onSuccess { imported ->
                    profileRepository.updateProfile(
                        profile.copy(
                            avatarId = 0,
                            avatarImageVersion = imported.version,
                            avatarImageStoragePath = imported.storagePath
                        )
                    )
                }.onFailure {
                    showToast(context.appString(R.string.profile_avatar_import_failed), ToastType.ERROR)
                }
            }
            _uiState.value = _uiState.value.copy(
                showAddDialog = false,
                pendingParentPin = null,
                isSavingProfile = false,
                createdProfileId = profile.id
            ).lockedUnlessManaging()
            showToast(context.appString(R.string.profile_created_success), ToastType.SUCCESS)
            runCatching { cloudSyncRepository.pushToCloud(force = true) }
        }
    }

    // ========== Edit Profile ==========

    fun showEditDialog(profile: Profile) {
        // A kids profile's restrictions belong to the parent: its parent PIN, not access to the
        // profile itself, opens the editor (where kids mode and the age limit can change).
        when {
            KidsGate.isGuarded(profile) && profile.id != _uiState.value.parentUnlockedId ->
                askPin(profile, PIN_CONTEXT_PARENT_EDIT)
            !KidsGate.isGuarded(profile) && profile.isLocked && !profile.pin.isNullOrEmpty() -> askPin(profile, "edit")
            else -> openEditor(profile)
        }
    }

    private fun openEditor(profile: Profile) {
        _uiState.value = _uiState.value.copy(
            editingProfile = profile,
            editorPage = ProfileEditorPage.LIST,
            newProfileName = profile.name,
            selectedColorIndex = ProfileColors.colors.indexOf(profile.avatarColor).takeIf { it >= 0 } ?: 0,
            selectedAvatarId = profile.avatarId,
            selectedAvatarImageUri = null,
            useCustomAvatarImage = profile.avatarImageVersion > 0L,
            isKidsProfile = profile.isKidsProfile,
            kidsAgeLevel = KidsAgeLevel.fromName(profile.kidsAgeLevel),
            pendingParentPin = null
        )
    }

    fun hideEditDialog() {
        _uiState.value = _uiState.value.copy(editingProfile = null)
    }

    /** Saves the change and goes back to the list of the profile that is being edited. */
    private fun updateProfile() {
        val state = _uiState.value
        val editing = state.editingProfile ?: return
        if (state.newProfileName.isBlank() || state.isSavingProfile) return
        if (state.isKidsProfile && editing.parentPin.isNullOrEmpty() && state.pendingParentPin == null) {
            requestParentPinSetup(PIN_CONTEXT_PARENT_SETUP_EDIT)
            return
        }

        _uiState.value = state.copy(isSavingProfile = true)
        viewModelScope.launch {
            var updatedProfile = editing.copy(
                name = state.newProfileName.trim(),
                avatarColor = ProfileColors.getByIndex(state.selectedColorIndex),
                avatarId = state.selectedAvatarId,
                isKidsProfile = state.isKidsProfile,
                kidsAgeLevel = state.kidsAgeLevel.name.takeIf { state.isKidsProfile },
                // Turning kids mode off (reachable only through the parent PIN) drops the PIN.
                parentPin = if (state.isKidsProfile) state.pendingParentPin ?: editing.parentPin else null
            )
            val selectedImage = state.selectedAvatarImageUri
            if (state.useCustomAvatarImage && !selectedImage.isNullOrBlank()) {
                runCatching {
                    profileAvatarImageManager.importAvatar(editing.id, selectedImage)
                }.onSuccess { imported ->
                    updatedProfile = updatedProfile.copy(
                        avatarId = 0,
                        avatarImageVersion = imported.version,
                        avatarImageStoragePath = imported.storagePath
                    )
                }.onFailure {
                    _uiState.value = _uiState.value.copy(isSavingProfile = false)
                    showToast(context.appString(R.string.profile_avatar_import_failed), ToastType.ERROR)
                    return@launch
                }
            } else if (!state.useCustomAvatarImage) {
                profileAvatarImageManager.clearLocalAvatar(editing.id)
                updatedProfile = updatedProfile.copy(
                    avatarImageVersion = 0L,
                    avatarImageStoragePath = null
                )
            }

            profileRepository.updateProfile(updatedProfile)
            val updatedProfiles = _uiState.value.profiles.map {
                if (it.id == updatedProfile.id) updatedProfile else it
            }
            _uiState.value = _uiState.value.copy(profiles = updatedProfiles, isSavingProfile = false)
            openEditor(updatedProfile)
            runCatching { cloudSyncRepository.pushToCloud(force = true) }
        }
    }

    // ========== Manage Mode ==========

    fun toggleManageMode() {
        if (!_uiState.value.isManageMode && askParentFirst(ProfileGateAction.Manage)) return
        _uiState.value = _uiState.value.copy(isManageMode = !_uiState.value.isManageMode).lockedUnlessManaging()
    }

    fun exitManageMode() {
        _uiState.value = _uiState.value.copy(isManageMode = false).lockedUnlessManaging()
    }

    /** Deletes the profile that is being edited. Its PIN was asked to open the editor. */
    fun deleteEditedProfile() {
        val profile = _uiState.value.editingProfile ?: return
        // Without any profile the app has nobody to keep settings for.
        if (_uiState.value.profiles.size <= 1) return
        hideEditDialog()
        performDeleteProfile(profile)
    }

    private fun performDeleteProfile(profile: Profile) {
        viewModelScope.launch {
            val activeId = _uiState.value.activeProfile?.id
            profileRepository.deleteProfile(profile.id)
            showToast(context.appString(R.string.profile_deleted), ToastType.SUCCESS)
            if (activeId == profile.id) {
                traktRepository.clearAllProfileCaches()
                watchHistoryRepository.clearProfileCaches()
                watchlistRepository.clearWatchlistCache()
                iptvRepository.invalidateCache()
                profileManager.setCurrentProfileId("default")
                profileManager.setCurrentProfileName("default")
            }
            runCatching { cloudSyncRepository.pushToCloud(force = true) }
        }
    }

    // ========== PIN Management ==========

    fun openProfile(profile: Profile) {
        when {
            KidsGate.needsParent(_uiState.value.guard, profile) -> askParentFirst(ProfileGateAction.Open(profile))
            profile.isLocked && !profile.pin.isNullOrEmpty() -> askPin(profile, "select")
            else -> selectProfile(profile)
        }
    }

    private fun askPin(profile: Profile, context: String) {
        _uiState.value = _uiState.value.copy(
            showPinDialog = true,
            pinDialogMode = "verify",
            pendingProfileForPin = profile,
            pinContext = context,
            pinError = ""
        )
    }

    /** True when the last used kids profile asks for its parent PIN before [action]. */
    private fun askParentFirst(action: ProfileGateAction): Boolean {
        val guard = _uiState.value.guard ?: return false
        askPin(guard, PIN_CONTEXT_PARENT_LEAVE)
        _uiState.value = _uiState.value.copy(pendingGateAction = action)
        return true
    }

    fun showPinSetupDialog() {
        _uiState.value = _uiState.value.copy(
            showPinDialog = true,
            pinDialogMode = "setup"
        )
    }

    fun hidePinDialog() {
        _uiState.value = _uiState.value.copy(
            showPinDialog = false,
            pendingGateAction = null,
            pinRecovery = null,
            pinDialogMode = "",
            pendingProfileForPin = null,
            pinContext = "",
            pinError = ""
        )
    }

    /** A PIN from the pad. The pad has checked it and counts wrong ones; this decides what it opens. */
    fun confirmPin(enteredPin: String) {
        val state = _uiState.value
        val profile = state.pendingProfileForPin ?: return
        if (!PinUtil.verifyPin(enteredPin, state.expectedPin)) {
            _uiState.value = state.copy(pinError = context.appString(R.string.live_group_pin_incorrect))
            return
        }
        onPinAccepted(profile, state.pinContext)
    }

    private fun onPinAccepted(profile: Profile, pinContext: String) {
        val action = _uiState.value.pendingGateAction
        hidePinDialog()
        if (pinContext.startsWith(PIN_CONTEXT_PARENT_PREFIX)) {
            _uiState.value = _uiState.value.copy(parentUnlockedId = profile.id)
        }
        when (pinContext) {
            "edit", PIN_CONTEXT_PARENT_EDIT -> openEditor(profile)
            PIN_CONTEXT_PARENT_LEAVE -> when (action) {
                is ProfileGateAction.Open -> openProfile(action.profile)
                ProfileGateAction.Add -> openAddProfile()
                ProfileGateAction.Manage -> toggleManageMode()
                null -> Unit
            }
            else -> selectProfile(profile)
        }
    }

    /**
     * "Forgot PIN?": signing in to the account this device uses proves that it is the owner, who may
     * then choose a new PIN. On a TV that goes with a code on the phone, on a phone with the password.
     */
    fun startPinRecovery(withPassword: Boolean) {
        val state = _uiState.value
        val profile = state.pendingProfileForPin ?: return
        if (!state.isCloudConnected) return
        val action = state.pendingGateAction
        hidePinDialog()
        _uiState.value = _uiState.value.copy(
            pinRecovery = PinRecovery(profile, state.pinContext.startsWith(PIN_CONTEXT_PARENT_PREFIX), state.pinContext),
            pendingGateAction = action,
            showCloudEmailPasswordDialog = withPassword
        )
        if (!withPassword) startCloudAuth()
    }

    /** The account sign-in for [PinRecovery] is done; the session it gave is not used. */
    private fun finishPinRecoverySignIn(sameAccount: Boolean) {
        clearCloudAuthSession(cancelPolling = false)
        _uiState.update {
            it.copy(
                isCloudAuthWorking = false,
                showCloudPairDialog = false,
                showCloudEmailPasswordDialog = false,
                cloudUserCode = null,
                cloudVerificationUrl = null,
                showPinDialog = sameAccount,
                pinDialogMode = if (sameAccount) "setup" else "",
                pinContext = if (sameAccount) PIN_CONTEXT_RECOVER else "",
                pinRecovery = it.pinRecovery.takeIf { sameAccount }
            )
        }
        if (!sameAccount) showToast(context.appString(R.string.profile_pin_other_account), ToastType.ERROR)
    }

    private fun saveRecoveredPin(pin: String) {
        val recovery = _uiState.value.pinRecovery ?: return
        val hashed = PinUtil.hashPin(pin)
        val old = if (recovery.isParentPin) recovery.profile.parentPin else recovery.profile.pin
        viewModelScope.launch {
            val current = profileRepository.getProfiles().firstOrNull { it.id == recovery.profile.id } ?: recovery.profile
            val updated = if (recovery.isParentPin) current.copy(parentPin = hashed) else current.copy(pin = hashed, isLocked = true)
            profileRepository.updateProfile(updated)
            runCatching { PinAttempts.of(context).clear(old) }
            _uiState.update { state ->
                state.copy(pinRecovery = null, profiles = state.profiles.map { if (it.id == updated.id) updated else it })
            }
            onPinAccepted(updated, recovery.pinContext)
            runCatching { cloudSyncRepository.pushToCloud(force = true) }
        }
    }

    private fun requestParentPinSetup(context: String) {
        _uiState.value = _uiState.value.copy(
            showPinDialog = true,
            pinDialogMode = "setup",
            pinContext = context
        )
    }

    /** A new parent PIN for the kids profile that is being edited. */
    fun changeParentPin() = requestParentPinSetup(PIN_CONTEXT_PARENT_SETUP_EDIT)

    /** A new PIN from the pad: for the profile, for its parent, or in place of a forgotten one. */
    fun setNewPin(pin: String) {
        val pinContext = _uiState.value.pinContext
        when {
            pinContext == PIN_CONTEXT_RECOVER -> saveRecoveredPin(pin)
            pinContext.startsWith(PIN_CONTEXT_PARENT_PREFIX) -> setupParentPin(pin)
            else -> setupProfilePin(pin)
        }
    }

    /** Parent PIN chosen while saving a kids profile; the save then continues with it. */
    private fun setupParentPin(pin: String) {
        val context = _uiState.value.pinContext
        hidePinDialog()
        _uiState.value = _uiState.value.copy(pendingParentPin = PinUtil.hashPin(pin))
        when (context) {
            PIN_CONTEXT_PARENT_SETUP_CREATE -> createProfile()
            PIN_CONTEXT_PARENT_SETUP_EDIT -> updateProfile()
        }
    }

    private fun setupProfilePin(pin: String) {
        val profile = _uiState.value.editingProfile ?: return
        // Hash the PIN before storing
        val hashedPin = PinUtil.hashPin(pin)
        val updatedProfile = profile.copy(pin = hashedPin, isLocked = true)
        viewModelScope.launch {
            profileRepository.updateProfile(updatedProfile)
            val updatedProfiles = _uiState.value.profiles.map {
                if (it.id == updatedProfile.id) updatedProfile else it
            }
            _uiState.value = _uiState.value.copy(
                editingProfile = updatedProfile,
                profiles = updatedProfiles
            )
            hidePinDialog()
            runCatching { cloudSyncRepository.pushToCloud(force = true) }
        }
    }

    fun removeProfilePin() {
        val profile = _uiState.value.editingProfile ?: return
        val updatedProfile = profile.copy(pin = null, isLocked = false)
        viewModelScope.launch {
            profileRepository.updateProfile(updatedProfile)
            val updatedProfiles = _uiState.value.profiles.map {
                if (it.id == updatedProfile.id) updatedProfile else it
            }
            _uiState.value = _uiState.value.copy(
                editingProfile = updatedProfile,
                profiles = updatedProfiles
            )
            runCatching { cloudSyncRepository.pushToCloud(force = true) }
        }
    }

    private fun observeAuthState() {
        viewModelScope.launch {
            authRepository.authState.collect { authState ->
                val isAuth = authState is AuthState.Authenticated
                _uiState.update {
                    it.copy(isCloudConnected = isAuth, cloudRestoreFailed = it.cloudRestoreFailed && isAuth)
                }
            }
        }
    }

    fun startCloudAuth() {
        if (_uiState.value.isCloudAuthWorking || cloudAuthJob?.isActive == true) return
        if (_uiState.value.isCloudConnected && _uiState.value.pinRecovery == null) return
        _uiState.update { it.copy(isCloudAuthWorking = true, showToast = false) }
        cloudAuthJob = viewModelScope.launch {
            val result = ensureCloudAuthSession(startPolling = true)
            currentCoroutineContext().ensureActive()
            result
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            isCloudAuthWorking = false,
                            showCloudPairDialog = true,
                            cloudUserCode = cloudUserCode,
                            cloudVerificationUrl = cloudVerificationUrl
                        )
                    }
                }
                .onFailure { error ->
                    clearCloudAuthSession()
                    _uiState.update {
                        it.copy(
                            isCloudAuthWorking = false,
                            pinRecovery = null,
                            pendingGateAction = null,
                            toastMessage = error.message ?: context.appString(R.string.cloud_login_failed_start),
                            toastType = ToastType.ERROR,
                            showToast = true
                        )
                    }
                }
        }
    }

    fun openCloudEmailPasswordDialog() {
        if (_uiState.value.isCloudConnected && _uiState.value.pinRecovery == null) return
        _uiState.update {
            it.copy(
                showCloudPairDialog = false,
                showCloudEmailPasswordDialog = true,
                isCloudAuthWorking = false
            )
        }
    }

    fun closeCloudEmailPasswordDialog() {
        cancelCloudAuth()
    }

    fun cancelCloudAuth() {
        cloudAuthJob?.cancel()
        cloudAuthJob = null
        clearCloudAuthSession()
        _uiState.update {
            it.copy(
                showCloudPairDialog = false,
                cloudUserCode = null,
                cloudVerificationUrl = null,
                showCloudEmailPasswordDialog = false,
                isCloudAuthWorking = false,
                pinRecovery = null,
                pendingGateAction = null
            )
        }
    }

    fun completeCloudAuthWithEmailPassword(
        email: String,
        password: String,
        createAccount: Boolean
    ) {
        if (cloudAuthJob?.isActive == true) return
        val trimmedEmail = AuthEmailValidator.normalize(email)
        AuthEmailValidator.validate(trimmedEmail, rejectDisposable = createAccount)?.let { messageRes ->
            showToast(context.appString(messageRes), ToastType.ERROR)
            return
        }
        if (password.isBlank()) {
            showToast(context.appString(R.string.settings_cloud_password_required), ToastType.ERROR)
            return
        }

        _uiState.update { it.copy(isCloudAuthWorking = true, showToast = false) }
        cloudAuthJob = viewModelScope.launch {
            // With a code the app signs itself in once the link in the email of a new account is opened.
            if (createAccount && !hasActiveCloudAuthSession()) {
                tvDeviceAuthRepository.startSession().onSuccess(::applyCloudAuthSession)
                currentCoroutineContext().ensureActive()
            }
            val userCode = cloudUserCode.takeIf { hasActiveCloudAuthSession() }
            if (!userCode.isNullOrBlank()) {
                val result = tvDeviceAuthRepository.completeWithEmailPassword(
                    userCode = userCode,
                    email = trimmedEmail,
                    password = password,
                    intent = if (createAccount) "signup" else "signin"
                )
                currentCoroutineContext().ensureActive()
                result.onSuccess { answer ->
                    showToast(answer.message ?: context.appString(R.string.settings_waiting_for_approval), ToastType.INFO)
                    _uiState.update {
                        it.copy(
                            showCloudEmailPasswordDialog = false,
                            isCloudAuthWorking = true
                        )
                    }
                    startCloudPolling()
                }.onFailure { error ->
                    showToast(error.message ?: context.appString(R.string.tv_link_failed), ToastType.ERROR)
                    _uiState.update { it.copy(isCloudAuthWorking = false) }
                }
            } else if (_uiState.value.pinRecovery != null) {
                val result = authRepository.verifyCurrentAccount(trimmedEmail, password)
                currentCoroutineContext().ensureActive()
                result.onSuccess { finishPinRecoverySignIn(sameAccount = it) }.onFailure { error ->
                    showToast(error.message ?: context.appString(R.string.auth_signin_failed), ToastType.ERROR)
                    _uiState.update { it.copy(isCloudAuthWorking = false) }
                }
            } else {
                val result = if (createAccount) {
                    authRepository.signUp(trimmedEmail, password)
                } else {
                    authRepository.signIn(trimmedEmail, password)
                }
                currentCoroutineContext().ensureActive()
                if (result.isSuccess) {
                    onCloudAuthSuccessful()
                } else {
                    showToast(
                        result.exceptionOrNull()?.message ?: context.appString(R.string.auth_signin_failed),
                        ToastType.ERROR
                    )
                    _uiState.update { it.copy(isCloudAuthWorking = false) }
                }
            }
        }
    }

    private fun startCloudPolling() {
        val deviceCode = cloudDeviceCode ?: return
        cloudPollingJob?.cancel()
        cloudPollingJob = viewModelScope.launch {
            _uiState.update { it.copy(isCloudAuthWorking = true) }
            val now = System.currentTimeMillis()
            val intervalMs = cloudPollIntervalMs.coerceIn(500L, 3_000L)
            val hardDeadline = now + 10 * 60_000L
            val deadline = listOf(
                cloudExpiresAtMs.takeIf { it > 0L } ?: (now + 60_000L),
                hardDeadline
            ).minOrNull() ?: hardDeadline

            while (System.currentTimeMillis() < deadline) {
                val status = tvDeviceAuthRepository.pollStatus(deviceCode).getOrNull()
                currentCoroutineContext().ensureActive()
                when (status?.status) {
                    TvDeviceAuthStatusType.PENDING -> Unit
                    TvDeviceAuthStatusType.APPROVED -> {
                        _uiState.update { it.copy(isCloudAuthWorking = true) }
                        val access = status.accessToken
                        val refresh = status.refreshToken
                        if (access.isNullOrBlank() || refresh.isNullOrBlank()) {
                            showToast(
                                status.message ?: context.appString(R.string.tv_link_approved_no_tokens),
                                ToastType.ERROR
                            )
                            _uiState.update { it.copy(isCloudAuthWorking = false) }
                            return@launch
                        }

                        if (_uiState.value.pinRecovery != null) {
                            finishPinRecoverySignIn(sameAccount = authRepository.isCurrentAccount(access))
                            return@launch
                        }

                        val tokenImport = authRepository.signInWithSessionTokens(access, refresh)
                        currentCoroutineContext().ensureActive()
                        if (tokenImport.isSuccess) {
                            onCloudAuthSuccessful()
                        } else {
                            showToast(context.appString(R.string.tv_link_failed), ToastType.ERROR)
                            _uiState.update { it.copy(isCloudAuthWorking = false) }
                        }
                        return@launch
                    }
                    TvDeviceAuthStatusType.EXPIRED,
                    TvDeviceAuthStatusType.ERROR -> {
                        clearCloudAuthSession()
                        showToast(
                            status.message ?: context.appString(R.string.tv_link_failed),
                            ToastType.ERROR
                        )
                        _uiState.update {
                            it.copy(
                                isCloudAuthWorking = false,
                                showCloudPairDialog = false,
                                showCloudEmailPasswordDialog = false,
                                cloudUserCode = null,
                                cloudVerificationUrl = null,
                                pinRecovery = null,
                                pendingGateAction = null
                            )
                        }
                        return@launch
                    }
                    null -> Unit
                }
                delay(intervalMs)
            }

            clearCloudAuthSession()
            showToast(context.appString(R.string.settings_cloud_signin_incomplete), ToastType.ERROR)
            _uiState.update {
                it.copy(
                    isCloudAuthWorking = false,
                    showCloudPairDialog = false,
                    showCloudEmailPasswordDialog = false,
                    cloudUserCode = null,
                    cloudVerificationUrl = null,
                    pinRecovery = null,
                    pendingGateAction = null
                )
            }
        }
    }

    fun retryCloudRestore() {
        if (!_uiState.value.isCloudConnected || _uiState.value.isCloudAuthWorking || cloudAuthJob?.isActive == true) return
        _uiState.update { it.copy(isCloudAuthWorking = true, showToast = false) }
        cloudAuthJob = viewModelScope.launch { onCloudAuthSuccessful() }
    }

    private suspend fun pullCloudProfilesWithRetry(timeoutMs: Long = 15_000L): CloudSyncRepository.RestoreResult =
        withContext(Dispatchers.IO) {
            repeat(2) { attempt ->
                val result = try {
                    withTimeoutOrNull(timeoutMs) {
                        cloudSyncRepository.pullFromCloud(pushPendingLocalFirst = false)
                    } ?: CloudSyncRepository.RestoreResult.FAILED
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    AppLogger.e("ProfileViewModel", "Cloud restore failed", error)
                    CloudSyncRepository.RestoreResult.FAILED
                }
                if (result != CloudSyncRepository.RestoreResult.FAILED) return@withContext result
                if (attempt == 0) delay(1_200L)
            }
            CloudSyncRepository.RestoreResult.FAILED
        }

    private suspend fun onCloudAuthSuccessful() {
        currentCoroutineContext().ensureActive()
        val restoreResult = pullCloudProfilesWithRetry()
        currentCoroutineContext().ensureActive()
        clearCloudAuthSession(cancelPolling = false)
        val profiles = profileRepository.getProfiles()
        val activeProfile = profileRepository.getActiveProfile()
        currentCoroutineContext().ensureActive()
        _uiState.update {
            it.copy(
                isCloudAuthWorking = false,
                showCloudPairDialog = false,
                showCloudEmailPasswordDialog = false,
                cloudUserCode = null,
                cloudVerificationUrl = null,
                profiles = profiles,
                activeProfile = activeProfile,
                isCloudConnected = true,
                cloudRestoreFailed = restoreResult == CloudSyncRepository.RestoreResult.FAILED
            )
        }
        when (restoreResult) {
            CloudSyncRepository.RestoreResult.RESTORED ->
                showToast(context.appString(R.string.settings_cloud_sync_complete), ToastType.SUCCESS)
            CloudSyncRepository.RestoreResult.NO_BACKUP ->
                showToast(context.appString(R.string.settings_cloud_sync_complete_no_backup_toast), ToastType.SUCCESS)
            CloudSyncRepository.RestoreResult.FAILED ->
                showToast(context.appString(R.string.settings_cloud_signed_in_restore_failed), ToastType.ERROR)
        }
    }

    private fun hasActiveCloudAuthSession(): Boolean {
        val hasCodes = !cloudDeviceCode.isNullOrBlank() && !cloudUserCode.isNullOrBlank()
        if (!hasCodes) return false
        return cloudExpiresAtMs <= 0L || System.currentTimeMillis() < cloudExpiresAtMs
    }

    private fun applyCloudAuthSession(session: TvDeviceAuthSession) {
        cloudDeviceCode = session.deviceCode
        cloudUserCode = session.userCode
        cloudVerificationUrl = session.verificationUrl
        cloudPollIntervalMs = (session.intervalSeconds.coerceIn(1, 10) * 1000L)
        cloudExpiresAtMs = System.currentTimeMillis() + (session.expiresInSeconds.coerceAtLeast(30) * 1000L)
    }

    private fun clearCloudAuthSession(cancelPolling: Boolean = true) {
        cloudDeviceCode = null
        cloudUserCode = null
        cloudVerificationUrl = null
        cloudPollIntervalMs = 800L
        cloudExpiresAtMs = 0L
        if (cancelPolling) {
            cloudPollingJob?.cancel()
        }
        cloudPollingJob = null
    }

    private suspend fun ensureCloudAuthSession(startPolling: Boolean): Result<Unit> {
        if (hasActiveCloudAuthSession()) {
            if (startPolling && cloudPollingJob?.isActive != true) {
                startCloudPolling()
            }
            return Result.success(Unit)
        }

        clearCloudAuthSession()
        val result = tvDeviceAuthRepository.startSession()
        currentCoroutineContext().ensureActive()
        return result.map { session ->
            applyCloudAuthSession(session)
            if (startPolling) {
                startCloudPolling()
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        cloudAuthJob?.cancel()
        clearCloudAuthSession()
    }

    companion object {
        const val PIN_CONTEXT_PARENT_PREFIX = "parent_"
        const val PIN_CONTEXT_PARENT_EDIT = "parent_edit"
        const val PIN_CONTEXT_PARENT_LEAVE = "parent_leave"
        const val PIN_CONTEXT_PARENT_SETUP_CREATE = "parent_setup_create"
        const val PIN_CONTEXT_PARENT_SETUP_EDIT = "parent_setup_edit"
        const val PIN_CONTEXT_RECOVER = "recover"
    }
}
