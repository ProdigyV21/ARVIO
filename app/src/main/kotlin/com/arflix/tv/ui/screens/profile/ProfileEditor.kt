package com.arflix.tv.ui.screens.profile

import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.DialogProperties
import androidx.core.widget.doAfterTextChanged
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.arflix.tv.R
import com.arflix.tv.data.model.KidsAgeLevel
import com.arflix.tv.data.model.Profile
import com.arflix.tv.data.model.ProfileColors
import com.arflix.tv.ui.components.ProfileAvatarVisual
import com.arflix.tv.ui.components.ProfilePictureGroup
import com.arflix.tv.ui.components.ProfilePictureImage
import com.arflix.tv.ui.components.ProfilePictures
import com.arflix.tv.ui.theme.InterHeadingFontFamily
import com.arflix.tv.ui.theme.Motion
import com.arflix.tv.ui.theme.MotionDialog
import com.arflix.tv.util.LocalDeviceType
import kotlinx.coroutines.delay

internal data class ProfileEditorActions(
    val back: () -> Unit = { },
    val done: () -> Unit = { },
    val openPage: (ProfileEditorPage) -> Unit = { _ -> },
    val setName: (String) -> Unit = { _ -> },
    val setLetterColor: (Int) -> Unit = { _ -> },
    val setPicture: (Int) -> Unit = { _ -> },
    val setPhoto: (String) -> Unit = { _ -> },
    val setKidsLevel: (KidsAgeLevel?) -> Unit = { _ -> },
    val setPin: () -> Unit = { },
    val removePin: () -> Unit = { },
    val changeParentPin: () -> Unit = { },
    val delete: () -> Unit = { }
)

/**
 * Adding a profile (name, picture, who it is for: one question per page) and changing one (a list
 * whose rows open the same pages). A change is saved as soon as its page is done.
 */
@Composable
internal fun ProfileEditor(uiState: ProfileUiState, actions: ProfileEditorActions) {
    val touch = LocalDeviceType.current.isTouchDevice()
    // The row to come back to after one of its pages.
    var lastRow by remember { mutableStateOf(ROW_NAME) }
    MotionDialog(
        onDismissRequest = actions.back,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = !touch)
    ) {
        Box(Modifier.fillMaxSize().background(ProfileBackground)) {
            key(uiState.editorPage) {
                Box(Modifier.fillMaxSize().pageEnter()) {
                    when (uiState.editorPage) {
                        ProfileEditorPage.LIST -> ListPage(uiState, actions, lastRow) { lastRow = it }
                        ProfileEditorPage.NAME -> NamePage(uiState, actions)
                        ProfileEditorPage.PICTURE -> PicturePage(uiState, actions)
                        ProfileEditorPage.KIDS -> KidsPage(uiState, actions)
                    }
                }
            }
        }
    }
}

@Composable
private fun Modifier.pageEnter(): Modifier {
    val off = profileMotionOff()
    val progress = remember { Animatable(if (off) 1f else 0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, Motion.enter(Motion.STANDARD)) }
    return graphicsLayer {
        alpha = progress.value
        translationX = (1f - progress.value) * 18.dp.toPx()
    }
}

/** The profile as it would look with what is filled in now. */
private fun ProfileUiState.draft(avatarId: Int = selectedAvatarId, colorIndex: Int = selectedColorIndex, photo: Boolean = useCustomAvatarImage): Profile {
    val base = editingProfile ?: Profile(id = "draft", name = "")
    return base.copy(
        name = newProfileName.trim(),
        avatarColor = ProfileColors.getByIndex(colorIndex),
        avatarId = if (photo) 0 else avatarId,
        avatarImageVersion = if (photo) base.avatarImageVersion else 0L
    )
}

@Composable
private fun DraftPicture(draft: Profile, photoUri: String?, size: Dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).clip(RoundedCornerShape(size * 0.16f))) {
        if (photoUri != null) {
            AsyncImage(photoUri, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            ProfileAvatarVisual(draft, letterFontSize = (size.value * 0.42f).sp, iconPadding = size * 0.1f)
        }
    }
}

/** Phone: a bar with Back, the page, and [bottom] always in reach above the keyboard. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PhonePage(
    title: String,
    onBack: () -> Unit,
    bottom: (@Composable () -> Unit)? = null,
    maxWidth: Dp = 560.dp,
    scrolls: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().systemBarsPadding().imePadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ProfilePressable(onClick = onBack, shape = CircleShape, modifier = Modifier.size(48.dp), color = Color.Transparent) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.back),
                    tint = Color.White,
                    modifier = Modifier.size(24.dp)
                )
            }
            Spacer(Modifier.width(4.dp))
            Text(
                text = title,
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = InterHeadingFontFamily,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Column(
            modifier = Modifier.weight(1f).widthIn(max = maxWidth).fillMaxWidth()
                .then(if (scrolls) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            content = content
        )
        if (bottom != null) Box(Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(20.dp)) { bottom() }
    }
}

@Composable
private fun doneLabel(uiState: ProfileUiState): String =
    stringResource(if (uiState.isAddingProfile) R.string.next else R.string.save)

/** Gives [requester] the focus when a page opens on a TV. */
@Composable
private fun InitialFocus(requester: FocusRequester) {
    if (LocalDeviceType.current.isTouchDevice()) return
    LaunchedEffect(requester) {
        repeat(4) {
            delay(50)
            if (runCatching { requester.requestFocus() }.isSuccess) return@LaunchedEffect
        }
    }
}

// ---- The list of an existing profile ----

private const val ROW_NAME = "name"
private const val ROW_PICTURE = "picture"
private const val ROW_KIDS = "kids"
private const val ROW_PIN = "pin"
private const val ROW_REMOVE_PIN = "remove-pin"
private const val ROW_PARENT_PIN = "parent-pin"
private const val ROW_DELETE = "delete"

@Composable
private fun ListPage(uiState: ProfileUiState, actions: ProfileEditorActions, lastRow: String, onRow: (String) -> Unit) {
    val profile = uiState.editingProfile ?: return
    val touch = LocalDeviceType.current.isTouchDevice()
    val draft = uiState.draft()
    var askDelete by remember { mutableStateOf(false) }
    val hasPin = !profile.pin.isNullOrEmpty()

    fun row(key: String, title: String, value: String = "", hint: String? = null, danger: Boolean = false, onClick: () -> Unit) =
        ProfileRow(key, title, value, hint, danger) {
            onRow(key)
            onClick()
        }

    val groups = listOf(
        listOf(
            row(ROW_NAME, stringResource(R.string.profile_name_hint), profile.name) { actions.openPage(ProfileEditorPage.NAME) },
            row(ROW_PICTURE, stringResource(R.string.profile_picture)) { actions.openPage(ProfileEditorPage.PICTURE) },
            row(
                ROW_KIDS,
                stringResource(R.string.profile_kids),
                profile.kidsLevel?.let { stringResource(kidsAgeLevelLabel(it)) } ?: stringResource(R.string.profile_kids_off)
            ) { actions.openPage(ProfileEditorPage.KIDS) }
        ),
        listOfNotNull(
            row(
                ROW_PIN,
                stringResource(if (hasPin) R.string.profile_change_pin else R.string.profile_lock),
                stringResource(if (hasPin) R.string.on else R.string.off),
                stringResource(R.string.profile_lock_desc)
            ) { actions.setPin() },
            if (!hasPin) null else row(ROW_REMOVE_PIN, stringResource(R.string.profile_remove_pin)) { actions.removePin() },
            if (!profile.isKidsProfile) null else row(
                ROW_PARENT_PIN,
                stringResource(R.string.profile_parent_pin_change),
                hint = stringResource(R.string.profile_parent_pin_use)
            ) { actions.changeParentPin() }
        ),
        // The last one stays: the app always keeps its settings on a profile.
        if (uiState.profiles.size <= 1) emptyList() else listOf(
            row(ROW_DELETE, stringResource(R.string.profile_delete), danger = true) { askDelete = true }
        )
    ).filter { it.isNotEmpty() }

    val requesters = remember { mutableMapOf<String, FocusRequester>() }
    fun requester(key: String) = requesters.getOrPut(key) { FocusRequester() }
    val keys = groups.flatten().map { it.key }
    if (!touch) LaunchedEffect(keys) {
        // Also when the row itself is gone, like Remove PIN after it did its work.
        delay(60)
        runCatching { requester(if (lastRow in keys) lastRow else ROW_PIN).requestFocus() }
    }

    val rows: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(if (touch) 20.dp else 14.dp)) {
            groups.forEach { group -> ProfileRowGroup(group, { Modifier.focusRequester(requester(it)) }) }
        }
    }
    if (touch) {
        PhonePage(stringResource(R.string.profile_edit_title), actions.back) {
            DraftPicture(draft, null, 116.dp)
            Spacer(Modifier.height(14.dp))
            ProfileHeading(profile.name, align = TextAlign.Center)
            Spacer(Modifier.height(24.dp))
            rows()
        }
    } else {
        ProfileGlow(ProfilePictures.glowOf(draft), x = 0.24f, y = 0.45f, strength = 0.45f)
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 56.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(0.8f), horizontalAlignment = Alignment.CenterHorizontally) {
                DraftPicture(draft, null, 190.dp)
                Spacer(Modifier.height(20.dp))
                ProfileHeading(profile.name, align = TextAlign.Center)
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 28.dp)) { rows() }
        }
    }

    if (askDelete) DeleteQuestion(profile, onDelete = actions.delete, onDismiss = { askDelete = false })
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun DeleteQuestion(profile: Profile, onDelete: () -> Unit, onDismiss: () -> Unit) {
    val touch = LocalDeviceType.current.isTouchDevice()
    val cancel = remember { FocusRequester() }
    InitialFocus(cancel)
    MotionDialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            modifier = Modifier.padding(24.dp).widthIn(max = 420.dp).clip(RoundedCornerShape(22.dp))
                .background(Color(0xFF1B1D22)).padding(26.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            DraftPicture(profile, null, 84.dp)
            Spacer(Modifier.height(18.dp))
            Text(
                text = stringResource(R.string.profile_delete_question, profile.name),
                color = Color.White,
                fontSize = 20.sp,
                lineHeight = 25.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = InterHeadingFontFamily,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.profile_delete_explain),
                color = Color.White.copy(alpha = 0.7f),
                fontSize = if (touch) 15.sp else 13.sp,
                lineHeight = if (touch) 21.sp else 18.sp,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(22.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ProfileButton(stringResource(R.string.cancel), onDismiss, Modifier.weight(1f).focusRequester(cancel))
                ProfileButton(stringResource(R.string.delete), onDelete, Modifier.weight(1f), danger = true)
            }
        }
    }
}

// ---- Name ----

@Composable
private fun NamePage(uiState: ProfileUiState, actions: ProfileEditorActions) {
    val touch = LocalDeviceType.current.isTouchDevice()
    val title = stringResource(if (uiState.isAddingProfile) R.string.add_profile else R.string.profile_name_hint)
    val canGoOn = uiState.newProfileName.isNotBlank() && !uiState.isSavingProfile
    val draft = uiState.draft()
    if (touch) {
        PhonePage(title, actions.back, bottom = {
            ProfileButton(doneLabel(uiState), actions.done, Modifier.fillMaxWidth(), primary = true, enabled = canGoOn)
        }) {
            DraftPicture(draft, uiState.selectedAvatarImageUri, 108.dp)
            Spacer(Modifier.height(24.dp))
            NameField(uiState.newProfileName, actions.setName, onDone = { if (canGoOn) actions.done() }, onLeave = { })
        }
        return
    }
    val button = remember { FocusRequester() }
    ProfileGlow(ProfilePictures.glowOf(draft), x = 0.5f, y = 0.2f, strength = 0.45f)
    // At the top: the keyboard of a TV covers the lower half.
    Column(
        modifier = Modifier.fillMaxSize().padding(top = 30.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        ProfileHeading(title, align = TextAlign.Center)
        Spacer(Modifier.height(14.dp))
        DraftPicture(draft, uiState.selectedAvatarImageUri, 72.dp)
        Spacer(Modifier.height(14.dp))
        Box(Modifier.width(400.dp)) {
            NameField(
                uiState.newProfileName,
                actions.setName,
                onDone = { if (canGoOn) actions.done() else runCatching { button.requestFocus() } },
                onLeave = { runCatching { button.requestFocus() } }
            )
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ProfileButton(doneLabel(uiState), actions.done, Modifier.focusRequester(button), primary = true, enabled = canGoOn)
            ProfileButton(stringResource(R.string.cancel), actions.back)
        }
    }
}

/**
 * A platform text field, because the keyboards of TV boxes work best with one. It has the focus and
 * the keyboard when the page opens. Down goes to the buttons: the field itself would keep that key.
 */
@Composable
private fun NameField(name: String, onNameChange: (String) -> Unit, onDone: () -> Unit, onLeave: () -> Unit) {
    val context = LocalContext.current
    val hint = stringResource(R.string.profile_name_hint)
    val done by rememberUpdatedState(onDone)
    var field by remember { mutableStateOf<EditText?>(null) }
    var focused by remember { mutableStateOf(false) }

    fun keyboard(): InputMethodManager? = context.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as? InputMethodManager
    fun hideKeyboard() {
        field?.let {
            keyboard()?.hideSoftInputFromWindow(it.windowToken, 0)
            it.clearFocus()
        }
    }

    // The next page has nothing to type: its pictures need the room.
    val view = LocalView.current
    DisposableEffect(view) {
        onDispose { keyboard()?.hideSoftInputFromWindow(view.windowToken, 0) }
    }

    LaunchedEffect(field) {
        val text = field ?: return@LaunchedEffect
        delay(120)
        text.requestFocus()
        text.setSelection(text.text?.length ?: 0)
        if (keyboard()?.showSoftInput(text, InputMethodManager.SHOW_IMPLICIT) != true) {
            delay(250)
            keyboard()?.showSoftInput(text, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    AndroidView(
        factory = { viewContext ->
            EditText(viewContext).apply {
                setText(name)
                setTextColor(android.graphics.Color.WHITE)
                setHintTextColor(0x80FFFFFF.toInt())
                this.hint = hint
                contentDescription = null
                textSize = 18f
                background = null
                val side = (18 * resources.displayMetrics.density).toInt()
                setPadding(side, side * 3 / 4, side, side * 3 / 4)
                isSingleLine = true
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PERSON_NAME or
                    InputType.TYPE_TEXT_FLAG_CAP_WORDS
                filters = arrayOf(android.text.InputFilter.LengthFilter(MAX_NAME_LENGTH.coerceAtLeast(name.length)))
                imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI
                isFocusable = true
                isFocusableInTouchMode = true
                setOnFocusChangeListener { _, hasFocus -> focused = hasFocus }
                doAfterTextChanged { onNameChange(it?.toString().orEmpty()) }
                setOnEditorActionListener { _, action, event ->
                    val enter = event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN
                    if (action != EditorInfo.IME_ACTION_DONE && !enter) return@setOnEditorActionListener false
                    hideKeyboard()
                    done()
                    true
                }
                field = this
            }
        },
        update = {
            if (it.text.toString() != name) {
                it.setText(name)
                it.setSelection(it.text.length)
            }
        },
        modifier = Modifier
            .fillMaxWidth()
            .onPreviewKeyEvent { event ->
                if (event.nativeKeyEvent.keyCode != KeyEvent.KEYCODE_DPAD_DOWN) return@onPreviewKeyEvent false
                if (event.type == KeyEventType.KeyDown) {
                    hideKeyboard()
                    onLeave()
                }
                true
            }
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = if (focused) 0.16f else 0.10f))
            .border(if (focused) 2.5.dp else 1.5.dp, Color.White.copy(alpha = if (focused) 1f else 0.35f), RoundedCornerShape(14.dp))
    )
}

private const val MAX_NAME_LENGTH = 30

// ---- Picture ----

private enum class PictureTab(val group: ProfilePictureGroup?) {
    HEROES(ProfilePictureGroup.HEROES),
    ANIMALS(ProfilePictureGroup.ANIMALS),
    KIDS(ProfilePictureGroup.KIDS),
    PHOTO(null),
    LETTER(null)
}

@Composable
private fun tabLabel(tab: PictureTab): String = stringResource(
    when (tab) {
        PictureTab.HEROES -> R.string.profile_pictures_heroes
        PictureTab.ANIMALS -> R.string.avatar_cat_animals
        PictureTab.KIDS -> R.string.profile_kids_badge
        PictureTab.PHOTO -> R.string.profile_pictures_photo
        PictureTab.LETTER -> R.string.profile_pictures_letter
    }
)

private fun ProfileUiState.currentTab(): PictureTab = when {
    useCustomAvatarImage -> PictureTab.PHOTO
    selectedAvatarId > 0 -> PictureTab.entries.firstOrNull { it.group != null && it.group == ProfilePictures.groupOf(selectedAvatarId) }
        ?: PictureTab.HEROES
    // A new profile starts with a letter only because nothing was chosen yet.
    isAddingProfile -> PictureTab.HEROES
    else -> PictureTab.LETTER
}

@Composable
private fun PicturePage(uiState: ProfileUiState, actions: ProfileEditorActions) {
    val touch = LocalDeviceType.current.isTouchDevice()
    val context = LocalContext.current
    var tab by remember { mutableStateOf(uiState.currentTab()) }
    val title = stringResource(R.string.profile_choose_picture)

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) actions.setPhoto(uri.toString())
    }
    fun pickPhoto() {
        try {
            picker.launch("image/*")
        } catch (e: RuntimeException) {
            // No app for it (most TVs), or one that may not be opened.
            if (e !is android.content.ActivityNotFoundException && e !is SecurityException) throw e
            android.widget.Toast.makeText(context, R.string.profile_image_picker_unavailable, android.widget.Toast.LENGTH_LONG).show()
        }
    }

    if (touch) {
        val done: @Composable () -> Unit = {
            ProfileButton(doneLabel(uiState), actions.done, Modifier.fillMaxWidth(), primary = true, enabled = !uiState.isSavingProfile)
        }
        val choices: @Composable (Int) -> Unit = { columns ->
            PictureTabs(tab, null, onTab = { tab = it })
            Spacer(Modifier.height(16.dp))
            PictureChoices(
                uiState, tab, columns = columns,
                onPicture = actions.setPicture,
                onColor = actions.setLetterColor,
                onPickPhoto = ::pickPhoto,
                onRemovePhoto = { actions.setLetterColor(uiState.selectedColorIndex) }
            )
        }
        val sideways = LocalConfiguration.current.let { it.screenHeightDp < 480 && it.screenWidthDp > it.screenHeightDp }
        if (sideways) PhonePage(title, actions.back, maxWidth = 900.dp, scrolls = false) {
            // Under each other the pictures would start below the screen.
            Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                Column(Modifier.width(170.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    DraftPicture(uiState.draft(), uiState.selectedAvatarImageUri, 132.dp)
                    Spacer(Modifier.height(18.dp))
                    done()
                }
                Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(6.dp)) { choices(5) }
            }
        } else PhonePage(title, actions.back, bottom = done) {
            DraftPicture(uiState.draft(), uiState.selectedAvatarImageUri, 124.dp)
            Spacer(Modifier.height(20.dp))
            choices(4)
        }
        return
    }

    // On a TV the picture on the left follows the focus; OK takes it.
    var seenPicture by remember { mutableStateOf<Int?>(null) }
    var seenColor by remember { mutableStateOf<Int?>(null) }
    val shown = when {
        seenPicture != null -> uiState.draft(avatarId = seenPicture ?: 0, photo = false)
        seenColor != null -> uiState.draft(avatarId = 0, colorIndex = seenColor ?: 0, photo = false)
        else -> uiState.draft()
    }
    val first = remember { FocusRequester() }
    val tabFocus = remember { FocusRequester() }
    InitialFocus(first)
    ProfileGlow(ProfilePictures.glowOf(shown), x = 0.2f, y = 0.5f, strength = 0.5f)
    Row(
        modifier = Modifier.fillMaxSize().padding(start = 48.dp, end = 32.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.width(250.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            ProfileHeading(title, align = TextAlign.Center)
            Spacer(Modifier.height(22.dp))
            DraftPicture(shown, uiState.selectedAvatarImageUri.takeIf { seenPicture == null && seenColor == null }, 210.dp)
            Spacer(Modifier.height(16.dp))
            ProfileHeading(uiState.newProfileName, align = TextAlign.Center)
        }
        Spacer(Modifier.width(24.dp))
        Column(Modifier.weight(1f).fillMaxHeight().padding(top = 28.dp)) {
            PictureTabs(tab, tabFocus, onTab = {
                if (tab != it) {
                    tab = it
                    seenPicture = null
                    seenColor = null
                }
            })
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, top = 18.dp, bottom = 24.dp)) {
                PictureChoices(
                    uiState, tab, columns = 5,
                    onPicture = {
                        actions.setPicture(it)
                        actions.done()
                    },
                    onColor = {
                        actions.setLetterColor(it)
                        actions.done()
                    },
                    onPickPhoto = ::pickPhoto,
                    onRemovePhoto = {
                        actions.setLetterColor(uiState.selectedColorIndex)
                        actions.done()
                    },
                    onSeePicture = {
                        seenPicture = it
                        seenColor = null
                    },
                    onSeeColor = {
                        seenColor = it
                        seenPicture = null
                    },
                    onUsePhoto = actions.done,
                    firstFocus = first,
                    aboveFocus = tabFocus
                )
            }
        }
    }
}

/** On a TV a tab opens when the remote reaches it. */
@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun PictureTabs(selected: PictureTab, selectedFocus: FocusRequester?, onTab: (PictureTab) -> Unit) {
    val touch = LocalDeviceType.current.isTouchDevice()
    val tabs: @Composable () -> Unit = {
        PictureTab.entries.forEach { tab ->
            val isSelected = tab == selected
            ProfilePressable(
                onClick = { onTab(tab) },
                shape = RoundedCornerShape(50),
                modifier = Modifier.heightIn(min = if (touch) 40.dp else 34.dp)
                    .then(if (isSelected && selectedFocus != null) Modifier.focusRequester(selectedFocus) else Modifier)
                    .semantics { this.selected = isSelected },
                color = when {
                    isSelected && touch -> Color.White
                    isSelected -> Color.White.copy(alpha = 0.24f)
                    else -> Color.White.copy(alpha = 0.07f)
                },
                onFocus = { if (!touch) onTab(tab) }
            ) { focused ->
                Text(
                    text = tabLabel(tab),
                    color = if (focused || (isSelected && touch)) Color.Black else Color.White,
                    fontSize = if (touch) 14.sp else 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = InterHeadingFontFamily,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = if (touch) 13.dp else 16.dp, vertical = 8.dp)
                )
            }
        }
    }
    // A phone shows them all, on two lines when a language needs that.
    if (touch) FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) { tabs() } else Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) { tabs() }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PictureChoices(
    uiState: ProfileUiState,
    tab: PictureTab,
    columns: Int,
    onPicture: (Int) -> Unit,
    onColor: (Int) -> Unit,
    onPickPhoto: () -> Unit,
    onRemovePhoto: () -> Unit,
    onSeePicture: (Int) -> Unit = { _ -> },
    onSeeColor: (Int) -> Unit = { _ -> },
    onUsePhoto: (() -> Unit)? = null,
    firstFocus: FocusRequester? = null,
    aboveFocus: FocusRequester? = null
) {
    val touch = LocalDeviceType.current.isTouchDevice()
    val group = tab.group
    when {
        group != null -> ChoiceGrid(
            count = group.ids.size,
            columns = columns,
            selected = if (uiState.useCustomAvatarImage) -1 else group.ids.indexOf(uiState.selectedAvatarId),
            firstFocus = firstFocus,
            aboveFocus = aboveFocus,
            label = { "${it + 1}" },
            onFocus = { onSeePicture(group.ids[it]) },
            onClick = { onPicture(group.ids[it]) }
        ) { index -> ProfilePictures[group.ids[index]]?.let { ProfilePictureImage(it, small = true) } }

        tab == PictureTab.LETTER -> ChoiceGrid(
            count = ProfileColors.colors.size,
            columns = columns,
            selected = if (uiState.useCustomAvatarImage || uiState.selectedAvatarId > 0) -1 else uiState.selectedColorIndex,
            firstFocus = firstFocus,
            aboveFocus = aboveFocus,
            label = { "${it + 1}" },
            onFocus = onSeeColor,
            onClick = onColor
        ) { index -> ProfileAvatarVisual(uiState.draft(avatarId = 0, colorIndex = index, photo = false), letterFontSize = 32.sp) }

        else -> Column(
            horizontalAlignment = if (touch) Alignment.CenterHorizontally else Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(if (touch) R.string.profile_photo_hint else R.string.profile_photo_hint_tv),
                color = Color.White.copy(alpha = 0.7f),
                fontSize = if (touch) 15.sp else 14.sp,
                lineHeight = if (touch) 21.sp else 20.sp,
                textAlign = if (touch) TextAlign.Center else TextAlign.Start,
                modifier = Modifier.padding(bottom = 6.dp)
            )
            val above = aboveFocus?.let { Modifier.focusProperties { up = it } } ?: Modifier
            if (uiState.selectedAvatarImageUri != null && onUsePhoto != null) {
                ProfileButton(doneLabel(uiState), onUsePhoto, primary = true)
            }
            ProfileButton(
                text = stringResource(if (uiState.useCustomAvatarImage) R.string.profile_change_photo else R.string.profile_upload_photo),
                onClick = onPickPhoto,
                icon = Icons.Default.FileUpload,
                modifier = above.then(if (firstFocus != null) Modifier.focusRequester(firstFocus) else Modifier)
            )
            if (uiState.useCustomAvatarImage) ProfileButton(stringResource(R.string.profile_remove_photo), onRemovePhoto)
        }
    }
}

/** Square choices with a ring around the focused or chosen one. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ChoiceGrid(
    count: Int,
    columns: Int,
    selected: Int,
    firstFocus: FocusRequester?,
    aboveFocus: FocusRequester?,
    label: (Int) -> String,
    onFocus: (Int) -> Unit,
    onClick: (Int) -> Unit,
    content: @Composable (Int) -> Unit
) {
    val touch = LocalDeviceType.current.isTouchDevice()
    val gap = if (touch) 12.dp else 14.dp
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val size = ((maxWidth - gap * (columns - 1)) / columns).coerceAtMost(if (touch) 110.dp else 88.dp)
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            (0 until count).chunked(columns).forEachIndexed { rowIndex, row ->
                Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    row.forEach { index ->
                        var ring by remember { mutableStateOf(false) }
                        val isSelected = index == selected
                        ProfilePressable(
                            onClick = { onClick(index) },
                            shape = RoundedCornerShape(16.dp),
                            color = Color.Transparent,
                            focusedColor = Color.Transparent,
                            onFocus = { onFocus(index) },
                            modifier = Modifier
                                .size(size)
                                .then(if (firstFocus != null && index == selected.coerceAtLeast(0)) Modifier.focusRequester(firstFocus) else Modifier)
                                .then(if (rowIndex == 0 && aboveFocus != null) Modifier.focusProperties { up = aboveFocus } else Modifier)
                                .semantics {
                                    contentDescription = label(index)
                                    this.selected = isSelected
                                }
                                .drawBehind {
                                    if (!ring && !(isSelected && touch)) return@drawBehind
                                    val out = 4.dp.toPx()
                                    drawRoundRect(
                                        color = Color.White,
                                        topLeft = Offset(-out, -out),
                                        size = Size(this.size.width + out * 2, this.size.height + out * 2),
                                        cornerRadius = CornerRadius(16.dp.toPx() + out),
                                        style = Stroke(2.5.dp.toPx())
                                    )
                                }
                        ) { focused ->
                            androidx.compose.runtime.SideEffect { ring = focused }
                            content(index)
                            if (isSelected) Box(
                                Modifier.align(Alignment.BottomEnd).padding(5.dp).size(22.dp).clip(CircleShape).background(Color.White),
                                contentAlignment = Alignment.Center
                            ) { Icon(Icons.Default.Check, contentDescription = null, tint = Color.Black, modifier = Modifier.size(15.dp)) }
                        }
                    }
                }
            }
        }
    }
}

// ---- Who the profile is for ----

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun KidsPage(uiState: ProfileUiState, actions: ProfileEditorActions) {
    val touch = LocalDeviceType.current.isTouchDevice()
    val title = stringResource(R.string.profile_for_whom)
    val selected = uiState.kidsAgeLevel.takeIf { uiState.isKidsProfile }
    val first = remember { FocusRequester() }
    InitialFocus(first)

    fun choose(level: KidsAgeLevel?) {
        if (uiState.isSavingProfile) return
        actions.setKidsLevel(level)
        actions.done()
    }

    @Composable
    fun choice(level: KidsAgeLevel?, modifier: Modifier) {
        val isSelected = level == selected
        ProfilePressable(
            onClick = { choose(level) },
            shape = RoundedCornerShape(20.dp),
            modifier = modifier.then(if (isSelected) Modifier.focusRequester(first) else Modifier)
                .semantics { this.selected = isSelected },
            zoom = 1.04f,
            contentAlignment = Alignment.TopStart
        ) { focused ->
            val color = if (focused) Color.Black else Color.White
            Column(Modifier.padding(if (touch) 18.dp else 20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(level?.let(::kidsAgeLevelLabel) ?: R.string.profile_for_everyone),
                        color = color,
                        fontSize = if (touch) 17.sp else 18.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = InterHeadingFontFamily,
                        modifier = Modifier.weight(1f)
                    )
                    if (isSelected && !uiState.isAddingProfile) {
                        Icon(Icons.Default.Check, contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(
                        when (level) {
                            null -> R.string.profile_for_everyone_desc
                            KidsAgeLevel.LITTLE_KIDS -> R.string.profile_kids_little_desc
                            KidsAgeLevel.OLDER_KIDS -> R.string.profile_kids_older_desc
                            KidsAgeLevel.TEENS -> R.string.profile_kids_teens_desc
                        }
                    ),
                    color = color.copy(alpha = 0.7f),
                    fontSize = if (touch) 14.sp else 13.sp,
                    lineHeight = if (touch) 19.sp else 18.sp
                )
            }
        }
    }

    val levels: List<KidsAgeLevel?> = listOf<KidsAgeLevel?>(null) + KidsAgeLevel.entries
    val hint: @Composable () -> Unit = {
        Text(
            text = stringResource(R.string.profile_kids_explain),
            color = Color.White.copy(alpha = 0.65f),
            fontSize = 14.sp,
            lineHeight = 20.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 620.dp)
        )
    }
    if (touch) {
        PhonePage(title, actions.back) {
            levels.forEach {
                choice(it, Modifier.fillMaxWidth())
                Spacer(Modifier.height(12.dp))
            }
            Spacer(Modifier.height(10.dp))
            hint()
        }
        return
    }
    val draft = uiState.draft()
    ProfileGlow(ProfilePictures.glowOf(draft), x = 0.5f, y = 0.2f, strength = 0.45f)
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 56.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        DraftPicture(draft, uiState.selectedAvatarImageUri, 96.dp)
        Spacer(Modifier.height(18.dp))
        ProfileHeading(title, align = TextAlign.Center)
        Spacer(Modifier.height(26.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            levels.forEach { choice(it, Modifier.weight(1f).height(136.dp)) }
        }
        Spacer(Modifier.height(24.dp))
        hint()
    }
}
