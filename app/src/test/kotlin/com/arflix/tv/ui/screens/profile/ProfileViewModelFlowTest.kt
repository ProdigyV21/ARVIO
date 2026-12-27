package com.arflix.tv.ui.screens.profile

import android.content.Context
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewModelScope
import com.arflix.tv.data.model.KidsAgeLevel
import com.arflix.tv.data.model.Profile
import com.arflix.tv.data.repository.AuthRepository
import com.arflix.tv.data.repository.AuthState
import com.arflix.tv.data.repository.CloudSyncRepository
import com.arflix.tv.data.repository.ProfileRepository
import com.arflix.tv.util.PinUtil
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Choosing, adding and changing profiles, and which PIN each of those asks for. */
@OptIn(ExperimentalCoroutinesApi::class)
class ProfileViewModelFlowTest {
    private val parentPin = PinUtil.hashPin("1111")
    private val ownPin = PinUtil.hashPin("2222")
    private val adult = Profile(id = "adult", name = "Adult", updatedAt = 1L)
    private val locked = Profile(id = "locked", name = "Locked", pin = ownPin, isLocked = true)
    private val kids = Profile(
        id = "kids", name = "Kids", isKidsProfile = true, kidsAgeLevel = KidsAgeLevel.LITTLE_KIDS.name, parentPin = parentPin
    )

    private val context = mockk<Context>(relaxed = true)
    private val authRepository = mockk<AuthRepository>(relaxed = true)
    private val repository = mockk<ProfileRepository>(relaxed = true)
    private val cloudSync = mockk<CloudSyncRepository>(relaxed = true)
    private val auth = MutableStateFlow<AuthState>(AuthState.NotAuthenticated)
    private val profiles = MutableStateFlow(listOf(adult, locked, kids))
    private val lastProfile = MutableStateFlow<String?>(null)
    private val store = ViewModelStore()
    private val jobs = mutableListOf<Job>()

    @Before fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        every { authRepository.authState } returns auth
        every { repository.profiles } returns profiles
        every { repository.activeProfile } returns MutableStateFlow(null)
        every { repository.lastProfileId } returns lastProfile
        coEvery { repository.getProfiles() } answers { profiles.value }
        coEvery { repository.getActiveProfile() } returns null
        coEvery { repository.updateProfile(any()) } answers {
            val updated = firstArg<Profile>()
            profiles.value = profiles.value.map { if (it.id == updated.id) updated else it }
        }
        coEvery { cloudSync.hasMeaningfulLocalProfiles() } returns true
        every { context.getString(any()) } answers { "message-${firstArg<Int>()}" }
    }

    @After fun tearDown() {
        try {
            store.clear()
            // Choosing a profile works on other threads and then returns to Main, which is gone after this.
            runBlocking { withTimeout(5_000) { jobs.joinAll() } }
        } finally {
            Dispatchers.resetMain()
        }
    }

    private fun viewModel(last: String? = null): ProfileViewModel {
        lastProfile.value = last
        return ProfileViewModel(
            context, authRepository, repository, mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true),
            mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), cloudSync, mockk(relaxed = true)
        ).also {
            store.put("profile", it)
            jobs += it.viewModelScope.coroutineContext.job
        }
    }

    private val ProfileViewModel.state get() = uiState.value

    @Test fun `without a kids profile in use nothing asks for a parent`() {
        val model = viewModel(last = "adult")
        model.openProfile(kids)
        assertEquals(kids, model.state.selectingProfile)
        assertFalse(model.state.showPinDialog)
    }

    @Test fun `a child cannot open a normal profile`() {
        val model = viewModel(last = "kids")
        model.openProfile(adult)
        assertNull(model.state.selectingProfile)
        assertTrue(model.state.showPinDialog)
        assertEquals(parentPin, model.state.expectedPin)

        model.confirmPin("9999")
        assertNull(model.state.selectingProfile)
        model.confirmPin("1111")
        assertEquals(adult, model.state.selectingProfile)
        assertFalse(model.state.showPinDialog)
    }

    @Test fun `a child cannot add or manage profiles, and the parent is asked once per job`() {
        val model = viewModel(last = "kids")
        model.showAddDialog()
        assertFalse(model.state.showAddDialog)
        model.hidePinDialog()
        model.toggleManageMode()
        assertFalse(model.state.isManageMode)
        model.confirmPin("1111")
        assertTrue(model.state.isManageMode)

        // Still managing: not asked again.
        model.showAddDialog()
        assertTrue(model.state.showAddDialog)
        assertFalse(model.state.showPinDialog)
        model.hideAddDialog()

        // Done: the child has the remote again.
        model.toggleManageMode()
        model.openProfile(adult)
        assertNull(model.state.selectingProfile)
        assertEquals(parentPin, model.state.expectedPin)
        model.hidePinDialog()

        model.showAddDialog()
        model.confirmPin("1111")
        assertTrue(model.state.showAddDialog)
        model.hideAddDialog()
        model.openProfile(adult)
        assertNull(model.state.selectingProfile)
    }

    @Test fun `a locked profile asks its own PIN only`() {
        val model = viewModel(last = "kids")
        model.openProfile(locked)
        assertEquals(ownPin, model.state.expectedPin)
        model.confirmPin("2222")
        assertEquals(locked, model.state.selectingProfile)
    }

    @Test fun `closing the pad forgets what it was for`() {
        val model = viewModel(last = "kids")
        model.openProfile(adult)
        model.hidePinDialog()
        assertNull(model.state.pendingGateAction)
        assertNull(model.state.expectedPin)
        model.confirmPin("1111")
        assertNull(model.state.selectingProfile)
    }

    @Test fun `adding goes name, picture, kids and only then saves`() {
        val created = slot<String>()
        coEvery { repository.createProfile(capture(created), any(), any(), any(), any(), any()) } returns
            Profile(id = "new", name = "Noa", avatarId = 101)
        val model = viewModel()
        model.showAddDialog()
        assertEquals(ProfileEditorPage.NAME, model.state.editorPage)
        model.editorDone()
        assertEquals("A name is needed first", ProfileEditorPage.NAME, model.state.editorPage)
        model.setNewProfileName(" Noa ")
        model.editorDone()
        assertEquals(ProfileEditorPage.PICTURE, model.state.editorPage)
        model.setSelectedAvatarId(101)
        model.editorDone()
        assertEquals(ProfileEditorPage.KIDS, model.state.editorPage)
        model.editorBack()
        assertEquals(ProfileEditorPage.PICTURE, model.state.editorPage)
        model.editorDone()
        coVerify(exactly = 0) { repository.createProfile(any(), any(), any(), any(), any(), any()) }

        model.setKidsLevel(null)
        model.editorDone()
        assertEquals("Noa", created.captured)
        assertFalse(model.state.showAddDialog)
        assertEquals("new", model.state.createdProfileId)
    }

    @Test fun `a new kids profile needs a parent PIN before it is saved`() {
        val pin = slot<String>()
        coEvery { repository.createProfile(any(), any(), any(), true, KidsAgeLevel.TEENS.name, capture(pin)) } returns
            Profile(id = "new", name = "Noa")
        val model = viewModel()
        model.showAddDialog()
        model.setNewProfileName("Noa")
        model.openEditorPage(ProfileEditorPage.KIDS)
        model.setKidsLevel(KidsAgeLevel.TEENS)
        model.editorDone()
        assertTrue(model.state.showPinDialog)
        assertEquals("setup", model.state.pinDialogMode)
        model.setNewPin("4321")
        assertTrue(PinUtil.verifyPin("4321", pin.captured))
        assertFalse(model.state.showAddDialog)
    }

    @Test fun `a change is saved from its own page and Back drops it`() {
        val model = viewModel()
        model.showEditDialog(adult)
        assertEquals(ProfileEditorPage.LIST, model.state.editorPage)
        model.openEditorPage(ProfileEditorPage.NAME)
        model.setNewProfileName("Other")
        model.editorBack()
        assertEquals("Adult", model.state.newProfileName)
        assertEquals(ProfileEditorPage.LIST, model.state.editorPage)

        model.openEditorPage(ProfileEditorPage.PICTURE)
        model.setSelectedAvatarId(90)
        model.editorDone()
        assertEquals(90, profiles.value.first { it.id == "adult" }.avatarId)
        assertEquals(ProfileEditorPage.LIST, model.state.editorPage)
        assertNotNull(model.state.editingProfile)
        model.editorBack()
        assertNull(model.state.editingProfile)
    }

    @Test fun `the parent PIN of a kids profile can be changed`() {
        val model = viewModel()
        model.showEditDialog(kids)
        assertEquals(parentPin, model.state.expectedPin)
        model.confirmPin("1111")
        assertEquals("kids", model.state.editingProfile?.id)
        model.changeParentPin()
        model.setNewPin("8888")
        assertTrue(PinUtil.verifyPin("8888", profiles.value.first { it.id == "kids" }.parentPin))
    }

    @Test fun `the last profile cannot be deleted`() {
        profiles.value = listOf(adult)
        val model = viewModel()
        model.showEditDialog(adult)
        model.deleteEditedProfile()
        coVerify(exactly = 0) { repository.deleteProfile(any()) }
        profiles.value = listOf(adult, locked)
        model.deleteEditedProfile()
        coVerify(exactly = 1) { repository.deleteProfile("adult") }
        assertNull(model.state.editingProfile)
    }

    @Test fun `a forgotten PIN can be replaced by the owner of the account only`() = runBlocking<Unit> {
        auth.value = AuthState.Authenticated("user", "me@example.com", null)
        val model = viewModel()
        model.openProfile(locked)
        model.startPinRecovery(withPassword = true)
        assertTrue(model.state.showCloudEmailPasswordDialog)

        coEvery { authRepository.verifyCurrentAccount(any(), any()) } returns Result.success(false)
        model.completeCloudAuthWithEmailPassword("other@example.com", "secret", false)
        withTimeout(5_000) { model.uiState.first { it.pinRecovery == null } }
        assertFalse(model.state.showPinDialog)

        coEvery { authRepository.verifyCurrentAccount(any(), any()) } returns Result.success(true)
        model.openProfile(locked)
        model.startPinRecovery(withPassword = true)
        model.completeCloudAuthWithEmailPassword("me@example.com", "secret", false)
        withTimeout(5_000) { model.uiState.first { it.showPinDialog } }
        assertEquals("setup", model.state.pinDialogMode)
        model.setNewPin("7777")
        assertTrue(PinUtil.verifyPin("7777", profiles.value.first { it.id == "locked" }.pin))
        assertEquals("locked", model.state.selectingProfile?.id)
        coVerify(exactly = 0) { authRepository.signIn(any(), any()) }
    }
}
