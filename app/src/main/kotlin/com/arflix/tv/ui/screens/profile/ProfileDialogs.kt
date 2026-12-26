package com.arflix.tv.ui.screens.profile

import android.net.Uri
import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale

import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.arflix.tv.ui.focus.isRtlLayout
import com.arflix.tv.ui.theme.MotionDialog as Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.widget.doAfterTextChanged
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.arflix.tv.R
import com.arflix.tv.data.model.KidsAgeLevel
import com.arflix.tv.data.model.Profile
import com.arflix.tv.data.model.ProfileColors
import com.arflix.tv.ui.components.AvatarIcon
import com.arflix.tv.ui.components.AvatarRegistry
import com.arflix.tv.ui.components.avatarCategoryLabel
import com.arflix.tv.util.LocalDeviceType
import com.arflix.tv.util.ProfileAvatarFiles
import com.arflix.tv.ui.theme.BackgroundCard
import com.arflix.tv.ui.theme.BackgroundElevated
import com.arflix.tv.ui.theme.ErrorRed
import com.arflix.tv.ui.theme.SuccessGreen
import com.arflix.tv.ui.theme.TextPrimary
import com.arflix.tv.ui.theme.TextSecondary
import coil.compose.AsyncImage
import coil.request.ImageRequest

// ============================================================
// Add Profile Dialog
// ============================================================

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun AddProfileDialog(
    name: String,
    onNameChange: (String) -> Unit,
    selectedColorIndex: Int,
    onColorSelected: (Int) -> Unit,
    selectedAvatarId: Int = 0,
    onAvatarSelected: (Int) -> Unit = {},
    selectedAvatarImageUri: String? = null,
    useCustomAvatarImage: Boolean = false,
    onAvatarImageSelected: (String) -> Unit = {},
    onRemoveAvatarImage: () -> Unit = {},
    isKidsProfile: Boolean = false,
    onKidsProfileChange: (Boolean) -> Unit = {},
    kidsAgeLevel: KidsAgeLevel = KidsAgeLevel.DEFAULT,
    onKidsAgeLevelChange: (KidsAgeLevel) -> Unit = {},
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    ProfileDialogContent(
        title = stringResource(R.string.add_profile),
        autoFocusNameInput = true,
        name = name,
        onNameChange = onNameChange,
        selectedColorIndex = selectedColorIndex,
        onColorSelected = onColorSelected,
        selectedAvatarId = selectedAvatarId,
        onAvatarSelected = onAvatarSelected,
        selectedAvatarImageUri = selectedAvatarImageUri,
        useCustomAvatarImage = useCustomAvatarImage,
        onAvatarImageSelected = onAvatarImageSelected,
        onRemoveAvatarImage = onRemoveAvatarImage,
        isKidsProfile = isKidsProfile,
        onKidsProfileChange = onKidsProfileChange,
        kidsAgeLevel = kidsAgeLevel,
        onKidsAgeLevelChange = onKidsAgeLevelChange,
        confirmLabel = stringResource(R.string.confirm),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        onDelete = null
    )
}

// ============================================================
// Edit Profile Dialog
// ============================================================

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun EditProfileDialog(
    profile: Profile,
    name: String,
    onNameChange: (String) -> Unit,
    selectedColorIndex: Int,
    onColorSelected: (Int) -> Unit,
    selectedAvatarId: Int = 0,
    onAvatarSelected: (Int) -> Unit = {},
    selectedAvatarImageUri: String? = null,
    useCustomAvatarImage: Boolean = false,
    onAvatarImageSelected: (String) -> Unit = {},
    onRemoveAvatarImage: () -> Unit = {},
    isKidsProfile: Boolean = false,
    onKidsProfileChange: (Boolean) -> Unit = {},
    kidsAgeLevel: KidsAgeLevel = KidsAgeLevel.DEFAULT,
    onKidsAgeLevelChange: (KidsAgeLevel) -> Unit = {},
    onConfirm: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
    onShowPinSetup: () -> Unit = {},
    onRemovePin: () -> Unit = {}
) {
    ProfileDialogContent(
        title = stringResource(R.string.profile_edit_title),
        autoFocusNameInput = false,
        name = name,
        onNameChange = onNameChange,
        selectedColorIndex = selectedColorIndex,
        onColorSelected = onColorSelected,
        selectedAvatarId = selectedAvatarId,
        onAvatarSelected = onAvatarSelected,
        selectedAvatarImageUri = selectedAvatarImageUri,
        useCustomAvatarImage = useCustomAvatarImage,
        onAvatarImageSelected = onAvatarImageSelected,
        onRemoveAvatarImage = onRemoveAvatarImage,
        isKidsProfile = isKidsProfile,
        onKidsProfileChange = onKidsProfileChange,
        kidsAgeLevel = kidsAgeLevel,
        onKidsAgeLevelChange = onKidsAgeLevelChange,
        confirmLabel = stringResource(R.string.save),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        onDelete = onDelete,
        profile = profile,
        onShowPinSetup = onShowPinSetup,
        onRemovePin = onRemovePin
    )
}

// ============================================================
// Shared dialog content — compact layout
// ============================================================

@OptIn(ExperimentalTvMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun ProfileDialogContent(
    title: String,
    autoFocusNameInput: Boolean,
    name: String,
    onNameChange: (String) -> Unit,
    selectedColorIndex: Int,
    onColorSelected: (Int) -> Unit,
    selectedAvatarId: Int,
    onAvatarSelected: (Int) -> Unit,
    selectedAvatarImageUri: String?,
    useCustomAvatarImage: Boolean,
    onAvatarImageSelected: (String) -> Unit,
    onRemoveAvatarImage: () -> Unit,
    isKidsProfile: Boolean,
    onKidsProfileChange: (Boolean) -> Unit,
    kidsAgeLevel: KidsAgeLevel,
    onKidsAgeLevelChange: (KidsAgeLevel) -> Unit,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)?,
    profile: Profile? = null,
    onShowPinSetup: (() -> Unit)? = null,
    onRemovePin: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val profileNameHint = stringResource(R.string.profile_name_hint)
    val configuration = LocalConfiguration.current
    val isTouchDevice = LocalDeviceType.current.isTouchDevice()
    val useMobileLayout = isTouchDevice
    val nameBringIntoView = remember { BringIntoViewRequester() }
    var editTextRef by remember { mutableStateOf<EditText?>(null) }
    val confirmButtonFocusRequester = remember { FocusRequester() }
    val lockButtonFocusRequester = remember { FocusRequester() }
    val firstAvatarFocusRequester = remember { FocusRequester() }
    val aboveNameFocusRequester = remember { FocusRequester() }
    val belowNameFocusRequester = remember { FocusRequester() }
    val isRtl = isRtlLayout()
    // Setting or removing a PIN swaps the lock buttons; keep focus on that row instead of
    // letting it fall back to the first avatar (where the next OK would change the avatar).
    var lastPin by remember { mutableStateOf(profile?.pin) }
    LaunchedEffect(profile?.pin) {
        if (profile?.pin != lastPin) {
            lastPin = profile?.pin
            if (!isTouchDevice) {
                kotlinx.coroutines.delay(120)
                runCatching { lockButtonFocusRequester.requestFocus() }
            }
        }
    }


    fun showKeyboard(editText: EditText) {
        editText.post {
            val imm = context.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            val shown = imm?.showSoftInput(editText, InputMethodManager.SHOW_IMPLICIT) ?: false
            if (!shown) {
                @Suppress("DEPRECATION")
                imm?.showSoftInput(editText, InputMethodManager.SHOW_FORCED)
            }
        }
    }

    fun hideKeyboard(editText: EditText? = editTextRef) {
        editText?.post {
            val imm = context.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.hideSoftInputFromWindow(editText.windowToken, 0)
            editText.clearFocus()
        }
    }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            onAvatarImageSelected(uri.toString())
        }
    }
    val hasCustomAvatar = selectedAvatarImageUri != null ||
        (useCustomAvatarImage && (profile?.avatarImageVersion ?: 0L) > 0L)

    fun launchAvatarPicker() {
        hideKeyboard()
        try {
            imagePicker.launch("image/*")
        } catch (_: android.content.ActivityNotFoundException) {
            android.widget.Toast.makeText(context, R.string.profile_image_picker_unavailable, android.widget.Toast.LENGTH_LONG).show()
        } catch (_: SecurityException) {
            android.widget.Toast.makeText(context, R.string.profile_image_picker_unavailable, android.widget.Toast.LENGTH_LONG).show()
        }
    }

    LaunchedEffect(isTouchDevice, autoFocusNameInput) {
        if (!isTouchDevice && !autoFocusNameInput) {
            // Always give the dialog a visible focused control on TV.
            runCatching { confirmButtonFocusRequester.requestFocus() }
        }
    }

    LaunchedEffect(autoFocusNameInput, editTextRef) {
        val editText = editTextRef ?: return@LaunchedEffect
        if (autoFocusNameInput) {
            editText.requestFocus()
            editText.setSelection(editText.text?.length ?: 0)
            showKeyboard(editText)
        }
    }

    Dialog(
        onDismissRequest = {
            hideKeyboard()
            onDismiss()
        },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = !isTouchDevice,
        )
    ) {
        val imeBottom = WindowInsets.ime.getBottom(LocalDensity.current)
        LaunchedEffect(useMobileLayout, imeBottom) {
            if (useMobileLayout && imeBottom > 0) {
                androidx.compose.runtime.withFrameNanos { }
                androidx.compose.runtime.withFrameNanos { }
                runCatching { nameBringIntoView.bringIntoView() }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.90f)),
            contentAlignment = Alignment.Center
        ) {
            if (useMobileLayout) {
                Column(
                    modifier = Modifier
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .imePadding()
                        .widthIn(max = 560.dp)
                        .fillMaxWidth()
                        .heightIn(max = (configuration.screenHeightDp - 24).dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(BackgroundCard)
                        .border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(16.dp))
                        .padding(20.dp),
                    horizontalAlignment = Alignment.Start
                ) {
                    // Header Row with Title and Close (X) button
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = title,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.08f))
                                .clickable {
                                    hideKeyboard()
                                    onDismiss()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = stringResource(R.string.close),
                                tint = Color.White.copy(alpha = 0.8f),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Scrollable middle content: Avatar & Photo, Name, Choose Avatar, Kids, PIN
                    Column(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        horizontalAlignment = Alignment.Start
                    ) {
                        // 1. Avatar Preview & Upload Photo
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            ProfileAvatarPreview(
                                name = name,
                                selectedColorIndex = selectedColorIndex,
                                selectedAvatarId = selectedAvatarId,
                                selectedAvatarImageUri = selectedAvatarImageUri,
                                useCustomAvatarImage = useCustomAvatarImage,
                                profile = profile,
                                size = 80.dp,
                                iconPadding = 8.dp,
                                letterSize = 34.sp
                            )
                            Column(Modifier.weight(1f)) {
                                AvatarImageButtons(
                                    hasCustomAvatar = hasCustomAvatar,
                                    onUpload = { launchAvatarPicker() },
                                    onRemove = onRemoveAvatarImage
                                )
                            }
                        }

                        // 2. Profile Name Input
                        Column(modifier = Modifier.fillMaxWidth().bringIntoViewRequester(nameBringIntoView)) {
                            Text(
                                text = profileNameHint,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = TextSecondary
                            )
                            Spacer(Modifier.height(6.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(BackgroundElevated)
                                    .border(1.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(10.dp))
                                    .clickable {
                                        editTextRef?.let { et ->
                                            et.requestFocus()
                                            et.postDelayed({ showKeyboard(et) }, 100)
                                        }
                                    }
                            ) {
                                AndroidView(
                                    factory = { ctx ->
                                        EditText(ctx).apply {
                                            editTextRef = this
                                            setText(name)
                                            setTextColor(android.graphics.Color.WHITE)
                                            setHintTextColor(android.graphics.Color.GRAY)
                                            hint = profileNameHint
                                            textSize = 16f
                                            background = null
                                            setPadding(36, 32, 36, 32)
                                            isSingleLine = true
                                            inputType = InputType.TYPE_CLASS_TEXT
                                            imeOptions = EditorInfo.IME_ACTION_DONE
                                            isFocusable = true
                                            isFocusableInTouchMode = true
                                            doAfterTextChanged { editable ->
                                                onNameChange(editable?.toString() ?: "")
                                            }
                                            setOnEditorActionListener { _, actionId, event ->
                                                val isDoneAction = actionId == EditorInfo.IME_ACTION_DONE
                                                val isEnterKey =
                                                    event?.keyCode == KeyEvent.KEYCODE_ENTER &&
                                                        event.action == KeyEvent.ACTION_UP
                                                if (isDoneAction || isEnterKey) {
                                                    hideKeyboard(this)
                                                    if (this.text?.toString()?.isNotBlank() == true) {
                                                        onConfirm()
                                                    } else {
                                                        runCatching { confirmButtonFocusRequester.requestFocus() }
                                                    }
                                                    true
                                                } else false
                                            }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    update = { et ->
                                        if (et.text.toString() != name) {
                                            et.setText(name)
                                            et.setSelection(name.length)
                                        }
                                    }
                                )
                            }
                        }

                        // 3. Kids Profile Controls (Optimized Mobile Card)
                        MobileKidsProfileControls(
                            isKidsProfile = isKidsProfile,
                            onKidsProfileChange = {
                                hideKeyboard()
                                onKidsProfileChange(it)
                            },
                            kidsAgeLevel = kidsAgeLevel,
                            onKidsAgeLevelChange = onKidsAgeLevelChange
                        )

                        // 4. Profile Lock (Optimized Mobile Card)
                        if (profile != null && onShowPinSetup != null && onRemovePin != null) {
                            MobileProfileLockControls(
                                hasPin = !profile.pin.isNullOrEmpty(),
                                onSetPin = {
                                    hideKeyboard()
                                    onShowPinSetup()
                                },
                                onRemovePin = {
                                    hideKeyboard()
                                    onRemovePin()
                                }
                            )
                        }

                        // 5. Choose Avatar Section (Categories)
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.profile_choose_avatar),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary
                            )

                            AvatarRegistry.categories.forEachIndexed { rowIdx, (label, ids) ->
                                Text(
                                    text = avatarCategoryLabel(label),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = TextSecondary,
                                    modifier = Modifier.padding(start = 2.dp, top = if (rowIdx > 0) 4.dp else 0.dp)
                                )

                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    contentPadding = PaddingValues(horizontal = 2.dp, vertical = 2.dp)
                                ) {
                                    // "None" option only in first row
                                    if (rowIdx == 0) {
                                        item {
                                            AvatarGridItem(
                                                avatarId = 0,
                                                isSelected = selectedAvatarId == 0,
                                                onClick = { onAvatarSelected(0) },
                                                isNone = true
                                            )
                                        }
                                    }
                                    items(ids.size) { col ->
                                        val id = ids[col]
                                        AvatarGridItem(
                                            avatarId = id,
                                            isSelected = selectedAvatarId == id,
                                            onClick = { onAvatarSelected(id) }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Fixed Action Buttons at the bottom of the card
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        DialogButton(
                            text = confirmLabel,
                            isPrimary = true,
                            enabled = name.isNotBlank(),
                            onClick = {
                                hideKeyboard()
                                onConfirm()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(confirmButtonFocusRequester)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            DialogButton(
                                text = stringResource(R.string.cancel),
                                isPrimary = false,
                                onClick = {
                                    hideKeyboard()
                                    onDismiss()
                                },
                                modifier = Modifier.weight(1f)
                            )
                            if (onDelete != null) {
                                DialogButton(
                                    text = stringResource(R.string.delete),
                                    isPrimary = false,
                                    isDestructive = true,
                                    icon = Icons.Default.DeleteOutline,
                                    onClick = {
                                        hideKeyboard()
                                        onDelete()
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .padding(horizontal = 48.dp, vertical = 32.dp)
                        // Keep a margin above and below: on 720p/1080p TVs the kids controls made
                        // the card touch the screen edges and clipped the Cancel button.
                        .heightIn(max = (configuration.screenHeightDp - 64).dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(BackgroundCard)
                        .padding(start = 28.dp, top = 28.dp, bottom = 28.dp, end = 12.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(28.dp)
                ) {
                    // ---- Left column: preview + name + buttons ----
                    // Scrolls: with the kids controls the column outgrows a 1080p screen, and
                    // D-pad focus brings the buttons at its bottom into view.
                    Column(
                        modifier = Modifier
                            .width(200.dp)
                            // The key toward the avatar picker (RIGHT, or LEFT in right-to-left)
                            // goes to its top from anything in this column; the default geometric
                            // search picked the Kids toggle or the bottom avatar row. In the name
                            // field it only jumps at the edge of the text. UP and DOWN leave the
                            // name field: a text field keeps them to itself, so with the keyboard
                            // closed the cursor could not get out.
                            .onPreviewKeyEvent { event ->
                                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                val keyCode = event.nativeKeyEvent.keyCode
                                val nameField = editTextRef?.takeIf { it.hasFocus() }
                                val target = when (keyCode) {
                                    if (isRtl) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT ->
                                        firstAvatarFocusRequester.takeIf {
                                            nameField == null || nameField.isCursorAtEdge(keyCode)
                                        }
                                    KeyEvent.KEYCODE_DPAD_UP -> aboveNameFocusRequester.takeIf { nameField != null }
                                    KeyEvent.KEYCODE_DPAD_DOWN -> belowNameFocusRequester.takeIf { nameField != null }
                                    else -> null
                                } ?: return@onPreviewKeyEvent false
                                val moved = runCatching { target.requestFocus() }.isSuccess
                                if (moved && nameField != null) hideKeyboard(nameField)
                                moved
                            }
                            .verticalScroll(rememberScrollState())
                            // Room for the focused button's border at the bottom of the scroll.
                            .padding(bottom = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = title,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        )

                        Spacer(modifier = Modifier.height(20.dp))

                        // Preview avatar
                        ProfileAvatarPreview(
                            name = name,
                            selectedColorIndex = selectedColorIndex,
                            selectedAvatarId = selectedAvatarId,
                            selectedAvatarImageUri = selectedAvatarImageUri,
                            useCustomAvatarImage = useCustomAvatarImage,
                            profile = profile,
                            size = 110.dp,
                            iconPadding = 10.dp,
                            letterSize = 44.sp
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        AvatarImageButtons(
                            hasCustomAvatar = hasCustomAvatar,
                            onUpload = { launchAvatarPicker() },
                            onRemove = onRemoveAvatarImage,
                            lastButtonModifier = Modifier.focusRequester(aboveNameFocusRequester)
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        // Name input
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(BackgroundElevated)
                                .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(8.dp))
                                .clickable {
                                    editTextRef?.let { et ->
                                        et.requestFocus()
                                        et.postDelayed({ showKeyboard(et) }, 100)
                                    }
                                }
                        ) {
                            AndroidView(
                                factory = { ctx ->
                                    EditText(ctx).apply {
                                        editTextRef = this
                                        setText(name)
                                        setTextColor(android.graphics.Color.WHITE)
                                        setHintTextColor(android.graphics.Color.GRAY)
                                        hint = profileNameHint
                                        textSize = 16f
                                        background = null
                                        setPadding(36, 32, 36, 32)
                                        isSingleLine = true
                                        inputType = InputType.TYPE_CLASS_TEXT
                                        imeOptions = EditorInfo.IME_ACTION_DONE
                                        isFocusable = true
                                        isFocusableInTouchMode = true
                                        doAfterTextChanged { editable ->
                                            onNameChange(editable?.toString() ?: "")
                                        }
                                        setOnEditorActionListener { _, actionId, event ->
                                            val isDoneAction = actionId == EditorInfo.IME_ACTION_DONE
                                            val isEnterKey =
                                                event?.keyCode == KeyEvent.KEYCODE_ENTER &&
                                                    event.action == KeyEvent.ACTION_UP
                                            if (isDoneAction || isEnterKey) {
                                                hideKeyboard(this)
                                                if (this.text?.toString()?.isNotBlank() == true) {
                                                    onConfirm()
                                                } else {
                                                    runCatching { confirmButtonFocusRequester.requestFocus() }
                                                }
                                                true
                                            } else false
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                update = { et ->
                                    if (et.text.toString() != name) {
                                        et.setText(name)
                                        et.setSelection(name.length)
                                    }
                                }
                            )
                        }

                        Spacer(modifier = Modifier.height(20.dp))

                        KidsProfileControls(
                            isKidsProfile = isKidsProfile,
                            onKidsProfileChange = {
                                hideKeyboard()
                                onKidsProfileChange(it)
                            },
                            kidsAgeLevel = kidsAgeLevel,
                            onKidsAgeLevelChange = onKidsAgeLevelChange,
                            toggleModifier = Modifier.focusRequester(belowNameFocusRequester)
                        )
                        Spacer(modifier = Modifier.height(12.dp))

                        // PIN Controls (edit mode only)
                        if (profile != null && onShowPinSetup != null && onRemovePin != null) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.profile_lock),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TextSecondary,
                                    modifier = Modifier.padding(start = 4.dp)
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (profile.pin.isNullOrEmpty()) {
                                        DialogButton(
                                            text = stringResource(R.string.profile_set_pin),
                                            isPrimary = false,
                                            onClick = {
                                                hideKeyboard()
                                                onShowPinSetup()
                                            },
                                            modifier = Modifier.weight(1f).focusRequester(lockButtonFocusRequester)
                                        )
                                    } else {
                                        DialogButton(
                                            text = stringResource(R.string.profile_change_pin),
                                            isPrimary = false,
                                            onClick = {
                                                hideKeyboard()
                                                onShowPinSetup()
                                            },
                                            modifier = Modifier.weight(1f).focusRequester(lockButtonFocusRequester)
                                        )
                                        DialogButton(
                                            text = stringResource(R.string.profile_remove_pin),
                                            isPrimary = false,
                                            onClick = {
                                                hideKeyboard()
                                                onRemovePin()
                                            },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                        }

                        // Buttons
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            DialogButton(
                                text = confirmLabel,
                                isPrimary = true,
                                enabled = name.isNotBlank(),
                                onClick = {
                                    hideKeyboard()
                                    onConfirm()
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(confirmButtonFocusRequester)
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                DialogButton(
                                    text = stringResource(R.string.cancel),
                                    isPrimary = false,
                                    onClick = {
                                        hideKeyboard()
                                        onDismiss()
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                if (onDelete != null) {
                                    DialogButton(
                                        text = stringResource(R.string.delete),
                                        isPrimary = false,
                                        isDestructive = true,
                                        onClick = {
                                            hideKeyboard()
                                            onDelete()
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }

                    // ---- Right column: avatar picker (4 themed rows) ----
                    Column(
                        modifier = Modifier.width(460.dp).verticalScroll(rememberScrollState())
                    ) {
                        // Avatar picker - 4 horizontal scrolling rows by category
                        AvatarRegistry.categories.forEachIndexed { rowIdx, (label, ids) ->
                            Text(
                                text = avatarCategoryLabel(label),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color.White.copy(alpha = 0.5f),
                                modifier = Modifier.padding(start = 8.dp, bottom = 6.dp)
                            )

                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
                            ) {
                                // "None" option only in first row
                                if (rowIdx == 0) {
                                    item {
                                        AvatarGridItem(
                                            avatarId = 0,
                                            isSelected = selectedAvatarId == 0,
                                            onClick = { onAvatarSelected(0) },
                                            isNone = true,
                                            modifier = Modifier.focusRequester(firstAvatarFocusRequester)
                                        )
                                    }
                                }
                                items(ids.size) { col ->
                                    val id = ids[col]
                                    AvatarGridItem(
                                        avatarId = id,
                                        isSelected = selectedAvatarId == id,
                                        onClick = { onAvatarSelected(id) }
                                    )
                                }
                            }

                            if (rowIdx < AvatarRegistry.categories.size - 1) Spacer(modifier = Modifier.height(10.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileAvatarPreview(
    name: String,
    selectedColorIndex: Int,
    selectedAvatarId: Int,
    selectedAvatarImageUri: String?,
    useCustomAvatarImage: Boolean,
    profile: Profile?,
    size: Dp,
    iconPadding: Dp,
    letterSize: TextUnit
) {
    val context = LocalContext.current
    val existingFile = remember(
        context,
        profile?.id,
        profile?.avatarImageVersion,
        useCustomAvatarImage,
        selectedAvatarImageUri
    ) {
        if (selectedAvatarImageUri == null && useCustomAvatarImage && profile != null) {
            ProfileAvatarFiles.localFile(context, profile)?.takeIf { it.exists() && it.length() > 0L }
        } else {
            null
        }
    }
    val customModel = selectedAvatarImageUri?.let { Uri.parse(it) } ?: existingFile

    if (customModel != null) {
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data(customModel)
                .memoryCacheKey("profile-avatar-preview-${profile?.id}-${profile?.avatarImageVersion}-$selectedAvatarImageUri")
                .build(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(12.dp))
                .background(BackgroundElevated)
        )
        return
    }

    val bgColors = if (selectedAvatarId > 0) {
        val (c1, c2) = AvatarRegistry.gradientColors(selectedAvatarId)
        c1 to c2
    } else {
        val c = Color(ProfileColors.getByIndex(selectedColorIndex))
        c to c
    }
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(12.dp))
            .background(Brush.verticalGradient(listOf(bgColors.first, bgColors.second))),
        contentAlignment = Alignment.Center
    ) {
        if (selectedAvatarId > 0) {
            AvatarIcon(
                avatarId = selectedAvatarId,
                modifier = Modifier.fillMaxSize().padding(iconPadding)
            )
        } else {
            Text(
                text = name.firstOrNull()?.uppercase() ?: "?",
                fontSize = letterSize,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
        }
    }
}

/**
 * Modern card controls for Kids profile on mobile.
 */
@Composable
private fun MobileKidsProfileControls(
    isKidsProfile: Boolean,
    onKidsProfileChange: (Boolean) -> Unit,
    kidsAgeLevel: KidsAgeLevel,
    onKidsAgeLevelChange: (KidsAgeLevel) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(BackgroundElevated)
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onKidsProfileChange(!isKidsProfile) },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.profile_kids),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.profile_kids_hint),
                    fontSize = 11.sp,
                    color = TextSecondary,
                    lineHeight = 15.sp
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Box(
                modifier = Modifier
                    .width(44.dp)
                    .height(24.dp)
                    .background(
                        color = if (isKidsProfile) SuccessGreen else Color.White.copy(alpha = 0.2f),
                        shape = RoundedCornerShape(16.dp)
                    )
                    .padding(3.dp),
                contentAlignment = if (isKidsProfile) Alignment.CenterEnd else Alignment.CenterStart
            ) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .background(color = Color.White, shape = RoundedCornerShape(12.dp))
                )
            }
        }

        if (isKidsProfile) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(Color.White.copy(alpha = 0.08f))
            )

            Text(
                text = stringResource(R.string.profile_kids_max_age),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = TextSecondary
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                KidsAgeLevel.entries.forEach { level ->
                    val isSelected = level == kidsAgeLevel
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isSelected) Color.White else Color.White.copy(alpha = 0.08f))
                            .border(
                                width = 1.dp,
                                color = if (isSelected) Color.White else Color.White.copy(alpha = 0.12f),
                                shape = RoundedCornerShape(8.dp)
                            )
                            .clickable { onKidsAgeLevelChange(level) }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(kidsAgeLevelLabel(level)),
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (isSelected) Color.Black else Color.White
                        )
                    }
                }
            }
        }
    }
}

/**
 * Modern card controls for Profile PIN Lock on mobile.
 */
@Composable
private fun MobileProfileLockControls(
    hasPin: Boolean,
    onSetPin: () -> Unit,
    onRemovePin: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(BackgroundElevated)
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(
                    text = stringResource(R.string.profile_lock),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (hasPin) stringResource(R.string.profile_pin_active) else stringResource(R.string.profile_lock_desc),
                    fontSize = 11.sp,
                    color = if (hasPin) SuccessGreen else TextSecondary,
                    lineHeight = 15.sp
                )
            }
            if (!hasPin) {
                DialogButton(
                    text = stringResource(R.string.profile_set_pin),
                    isPrimary = false,
                    onClick = onSetPin
                )
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DialogButton(
                        text = stringResource(R.string.profile_change_pin),
                        isPrimary = false,
                        onClick = onSetPin
                    )
                    DialogButton(
                        text = stringResource(R.string.profile_remove_pin),
                        isPrimary = false,
                        isDestructive = true,
                        onClick = onRemovePin
                    )
                }
            }
        }
    }
}

/** Kids switch plus, while it is on, the age cap. Same look as the PIN row. */
@Composable
private fun KidsProfileControls(
    isKidsProfile: Boolean,
    onKidsProfileChange: (Boolean) -> Unit,
    kidsAgeLevel: KidsAgeLevel,
    onKidsAgeLevelChange: (KidsAgeLevel) -> Unit,
    toggleModifier: Modifier = Modifier
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = stringResource(R.string.profile_kids),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFFB0B0B0),
                modifier = Modifier.weight(1f).padding(start = 4.dp)
            )
            DialogButton(
                text = stringResource(if (isKidsProfile) R.string.profile_kids_on else R.string.profile_kids_off),
                isPrimary = isKidsProfile,
                icon = if (isKidsProfile) Icons.Default.Check else null,
                onClick = { onKidsProfileChange(!isKidsProfile) },
                modifier = toggleModifier.width(88.dp)
            )
        }
        if (isKidsProfile) {
            // One button that cycles through the levels: three side by side do not fit
            // the 200dp column of the TV layout.
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.profile_kids_max_age),
                    fontSize = 12.sp,
                    color = Color(0xFFB0B0B0),
                    modifier = Modifier.weight(1f).padding(start = 4.dp)
                )
                DialogButton(
                    text = stringResource(kidsAgeLevelLabel(kidsAgeLevel)),
                    isPrimary = false,
                    onClick = {
                        val levels = KidsAgeLevel.entries
                        onKidsAgeLevelChange(levels[(kidsAgeLevel.ordinal + 1) % levels.size])
                    },
                    modifier = Modifier.width(88.dp)
                )
            }
            Text(
                text = stringResource(R.string.profile_kids_hint),
                fontSize = 11.sp,
                color = Color.White.copy(alpha = 0.5f),
                modifier = Modifier.padding(start = 4.dp)
            )
        }
    }
}

private fun kidsAgeLevelLabel(level: KidsAgeLevel): Int = when (level) {
    KidsAgeLevel.LITTLE_KIDS -> R.string.profile_kids_little
    KidsAgeLevel.OLDER_KIDS -> R.string.profile_kids_older
    KidsAgeLevel.TEENS -> R.string.profile_kids_teens
}

@Composable
private fun AvatarImageButtons(
    hasCustomAvatar: Boolean,
    onUpload: () -> Unit,
    onRemove: () -> Unit,
    lastButtonModifier: Modifier = Modifier
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        DialogButton(
            text = if (hasCustomAvatar) stringResource(R.string.profile_change_photo) else stringResource(R.string.profile_upload_photo),
            isPrimary = false,
            icon = Icons.Default.FileUpload,
            onClick = onUpload,
            modifier = (if (hasCustomAvatar) Modifier else lastButtonModifier).fillMaxWidth()
        )
        if (hasCustomAvatar) {
            DialogButton(
                text = stringResource(R.string.profile_remove_photo),
                isPrimary = false,
                onClick = onRemove,
                modifier = lastButtonModifier.fillMaxWidth()
            )
        }
    }
}

/** Whether a Left or Right press would leave the text rather than move the cursor inside it. */
private fun EditText.isCursorAtEdge(keyCode: Int): Boolean {
    val isTextRtl = layout?.takeIf { it.lineCount > 0 }?.getParagraphDirection(0) == android.text.Layout.DIR_RIGHT_TO_LEFT
    val movesForward = (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) != isTextRtl
    return if (movesForward) selectionEnd >= (text?.length ?: 0) else selectionStart <= 0
}

// ============================================================
// Avatar grid item — individual avatar cell
// ============================================================

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun AvatarGridItem(
    avatarId: Int,
    isSelected: Boolean,
    onClick: () -> Unit,
    isNone: Boolean = false,
    modifier: Modifier = Modifier
) {
    val isTouchDevice = LocalDeviceType.current.isTouchDevice()
    var isFocused by remember { mutableIntStateOf(0) }
    val scale by animateFloatAsState(
        targetValue = if (isFocused > 0) 1.12f else 1f,
        animationSpec = tween(150),
        label = "avatarScale"
    )

    val (c1, c2) = if (isNone) {
        Color(0xFF2A2A2A) to Color(0xFF333333)
    } else {
        AvatarRegistry.gradientColors(avatarId)
    }

    val content: @Composable () -> Unit = {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(c1, c2))),
            contentAlignment = Alignment.Center
        ) {
            if (isNone) {
                Text(
                    text = "Aa",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White.copy(alpha = 0.7f)
                )
            } else {
                AvatarIcon(
                    avatarId = avatarId,
                    modifier = Modifier.fillMaxSize().padding(5.dp)
                )
            }
            // Selected checkmark
            if (isSelected) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.Black.copy(alpha = 0.35f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = stringResource(R.string.selected),
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }

    if (isTouchDevice) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(10.dp))
                .border(
                    width = if (isSelected || isFocused > 0) 2.dp else 1.dp,
                    color = if (isSelected || isFocused > 0) Color.White else Color.White.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(10.dp)
                )
                .clickable { onClick() }
                .onFocusChanged { isFocused = if (it.isFocused) 1 else 0 }
        ) {
            content()
        }
    } else {
        Surface(
            onClick = onClick,
            modifier = modifier
                .size(54.dp)
                .scale(scale)
                .onFocusChanged { isFocused = if (it.isFocused) 1 else 0 },
            shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(12.dp)),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = Color.Transparent,
                focusedContainerColor = Color.Transparent
            ),
            border = ClickableSurfaceDefaults.border(
                border = if (isSelected) {
                    androidx.tv.material3.Border(
                        border = androidx.compose.foundation.BorderStroke(2.dp, Color.White),
                        shape = RoundedCornerShape(12.dp)
                    )
                } else {
                    androidx.tv.material3.Border(
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
                        shape = RoundedCornerShape(12.dp)
                    )
                },
                focusedBorder = androidx.tv.material3.Border(
                    border = androidx.compose.foundation.BorderStroke(2.dp, Color.White),
                    shape = RoundedCornerShape(12.dp)
                )
            )
        ) {
            content()
        }
    }
}

// ============================================================
// Dialog button
// ============================================================

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun DialogButton(
    text: String,
    isPrimary: Boolean,
    isDestructive: Boolean = false,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isTouchDevice = LocalDeviceType.current.isTouchDevice()
    var isFocused by remember { mutableIntStateOf(0) }

    // On TV only the focused button is filled white; an unfocused primary is a light tint so it
    // doesn't read as focused, and a disabled one stays visible instead of vanishing.
    val containerColor = when {
        isPrimary && isTouchDevice -> Color.White
        isPrimary -> Color.White.copy(alpha = 0.14f)
        else -> Color.Transparent
    }
    val focusedContainerColor = Color.White
    val contentColor = when {
        isDestructive -> ErrorRed
        isFocused > 0 -> Color.Black
        isPrimary && isTouchDevice -> Color.Black
        else -> Color.White
    }.copy(alpha = if (enabled) 1f else 0.4f)

    val buttonContent: @Composable () -> Unit = {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                Icon(icon, null, tint = contentColor, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text = text,
                fontSize = if (isPrimary && isTouchDevice) 15.sp else 13.sp,
                fontWeight = if (isPrimary && isTouchDevice) FontWeight.SemiBold else FontWeight.Medium,
                color = contentColor,
                maxLines = 1
            )
        }
    }

    if (isTouchDevice) {
        Box(
            modifier = modifier
                .clip(RoundedCornerShape(10.dp))
                .background(containerColor)
                .then(
                    if (!isPrimary) {
                        Modifier.border(
                            width = 1.dp,
                            color = if (isDestructive) ErrorRed.copy(alpha = 0.5f) else Color.White.copy(alpha = 0.25f),
                            shape = RoundedCornerShape(10.dp)
                        )
                    } else {
                        Modifier
                    }
                )
                .clickable(enabled = enabled, onClick = onClick)
                .heightIn(min = 44.dp),
            contentAlignment = Alignment.Center
        ) {
            buttonContent()
        }
    } else {
        Surface(
            onClick = { if (enabled) onClick() },
            enabled = enabled,
            modifier = modifier.onFocusChanged { isFocused = if (it.isFocused) 1 else 0 },
            shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(8.dp)),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = containerColor,
                focusedContainerColor = focusedContainerColor,
                disabledContainerColor = containerColor
            ),
            border = if (!isPrimary && !isDestructive) {
                ClickableSurfaceDefaults.border(
                    border = androidx.tv.material3.Border(
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.3f)),
                        shape = RoundedCornerShape(8.dp)
                    ),
                    focusedBorder = androidx.tv.material3.Border(
                        border = androidx.compose.foundation.BorderStroke(2.dp, Color.White),
                        shape = RoundedCornerShape(8.dp)
                    )
                )
            } else {
                ClickableSurfaceDefaults.border(
                    focusedBorder = androidx.tv.material3.Border(
                        border = androidx.compose.foundation.BorderStroke(2.dp, Color.White),
                        shape = RoundedCornerShape(8.dp)
                    )
                )
            }
        ) {
            buttonContent()
        }
    }
}
