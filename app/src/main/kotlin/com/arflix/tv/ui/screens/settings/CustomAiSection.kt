package com.arflix.tv.ui.screens.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import com.arflix.tv.R
import com.arflix.tv.ui.screens.player.subtitles.SubtitleAiModel
import com.arflix.tv.ui.screens.player.subtitles.SubtitleTranslationService
import com.arflix.tv.ui.screens.player.subtitles.subtitleAiModelForKey
import com.arflix.tv.ui.screens.player.subtitles.ai.AiPresets
import com.arflix.tv.ui.screens.player.subtitles.ai.AiProtocol
import com.arflix.tv.ui.screens.player.subtitles.ai.CustomAiConfig
import com.arflix.tv.ui.screens.player.subtitles.ai.CustomAiConfigStore
import com.arflix.tv.ui.screens.player.subtitles.ai.CustomAiProfiles
import com.arflix.tv.ui.screens.player.subtitles.ai.ThinkingEffort
import com.arflix.tv.ui.theme.AccentWhite
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.BackgroundElevated
import com.arflix.tv.ui.theme.ErrorRed
import com.arflix.tv.ui.theme.Pink
import com.arflix.tv.ui.theme.SuccessGreen
import com.arflix.tv.ui.theme.TextPrimary
import com.arflix.tv.ui.theme.TextSecondary
import com.arflix.tv.util.LocalDeviceType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

internal fun builtInAiModelLabel(model: SubtitleAiModel, useEnDash: Boolean = true): String {
    val dash = if (useEnDash) "–" else "-"
    return when (model) {
        SubtitleAiModel.GROQ_LLAMA_70B -> "Groq $dash GPT-OSS 120B"
        SubtitleAiModel.GEMINI_FLASH_25 -> "Google $dash Gemini 3.5 Flash Lite"
        SubtitleAiModel.CLAUDE_HAIKU -> "Anthropic $dash Claude Haiku 5.5"
    }
}

internal fun builtInAiShortLabel(model: SubtitleAiModel): String = when (model) {
    SubtitleAiModel.GROQ_LLAMA_70B -> "Groq"
    SubtitleAiModel.GEMINI_FLASH_25 -> "Google Gemini"
    SubtitleAiModel.CLAUDE_HAIKU -> "Anthropic Claude"
}

private fun maskShortKey(key: String): String {
    val trimmed = key.trim()
    if (trimmed.isBlank()) return ""
    return if (trimmed.length <= 4) "••••" else "••••${trimmed.takeLast(4)}"
}

private fun resolvedBuiltInKeyOwner(
    builtInApiKey: String,
    currentBuiltInModel: SubtitleAiModel,
): SubtitleAiModel? {
    val trimmed = builtInApiKey.trim()
    if (trimmed.isBlank()) return null
    return subtitleAiModelForKey(trimmed) ?: currentBuiltInModel
}

/**
 * Unified AI translation service picker shown by Settings → Audio & Subtitles → AI Subtitles.
 * Official built-in providers and user-configured custom services share a single unified card list.
 * Swipe left on any card to edit (or delete custom services); long-press and drag custom cards
 * to reorder them smoothly (with D-pad button parity on TV), followed by "+ Add a service".
 */
@Composable
internal fun UnifiedAiModelDialog(
    currentBuiltInModel: SubtitleAiModel,
    onBuiltInSelected: (SubtitleAiModel) -> Unit,
    builtInApiKey: String,
    onSaveBuiltInApiKey: (SubtitleAiModel, String) -> Unit,
    onOpenBuiltInQr: () -> Unit,
    customAiStore: CustomAiConfigStore?,
    customProfiles: CustomAiProfiles,
    targetLanguageName: String,
    onDismiss: () -> Unit,
) {
    val isMobile = LocalDeviceType.current.isTouchDevice()
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val configuration = LocalConfiguration.current
    val maxDialogHeight = (configuration.screenHeightDp * 0.85f).dp
    val customActive = customProfiles.active.isActive

    val builtInOptions = listOf(
        Triple(SubtitleAiModel.GROQ_LLAMA_70B, builtInAiModelLabel(SubtitleAiModel.GROQ_LLAMA_70B), stringResource(R.string.ai_groq_model_note)),
        Triple(SubtitleAiModel.GEMINI_FLASH_25, builtInAiModelLabel(SubtitleAiModel.GEMINI_FLASH_25), stringResource(R.string.ai_gemini_model_note)),
        Triple(SubtitleAiModel.CLAUDE_HAIKU, builtInAiModelLabel(SubtitleAiModel.CLAUDE_HAIKU), stringResource(R.string.ai_claude_model_note)),
    )
    val builtInKeyOwner = resolvedBuiltInKeyOwner(builtInApiKey, currentBuiltInModel)

    var orderedProfiles by remember { mutableStateOf(customProfiles.profiles) }
    var draggingId by remember { mutableStateOf<String?>(null) }
    var dragStartIndex by remember { mutableIntStateOf(-1) }
    var dragTargetIndex by remember { mutableIntStateOf(-1) }
    var dragTranslationY by remember { mutableFloatStateOf(0f) }
    var settlingId by remember { mutableStateOf<String?>(null) }
    var snapSiblingReset by remember { mutableStateOf(false) }
    val settleOffsetY = remember { Animatable(0f) }
    val settleScope = rememberCoroutineScope()
    var settleJob by remember { mutableStateOf<Job?>(null) }
    var revealedSwipeId by remember { mutableStateOf<String?>(null) }
    val itemHeights = remember { mutableStateMapOf<String, Float>() }
    var editingBuiltIn by remember { mutableStateOf<SubtitleAiModel?>(null) }
    var editingService by remember { mutableStateOf<CustomAiConfig?>(null) }
    var pendingDelete by remember { mutableStateOf<CustomAiConfig?>(null) }

    LaunchedEffect(customProfiles.profiles, draggingId, settlingId) {
        if (draggingId == null && settlingId == null) {
            orderedProfiles = customProfiles.profiles
        }
    }

    val scrollState = rememberScrollState()
    val cardSpacingDp = 8.dp
    val cardSpacingPx = with(density) { cardSpacingDp.toPx() }
    val defaultCardHeightPx = with(density) { 64.dp.toPx() }
    val revealWidthDp = 136.dp
    val revealWidthPx = with(density) { revealWidthDp.toPx() }

    BackHandler { onDismiss() }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .then(
                    if (isMobile) Modifier.fillMaxWidth(0.94f).widthIn(max = 520.dp)
                    else Modifier.width(520.dp)
                )
                .heightIn(max = maxDialogHeight)
                .clip(RoundedCornerShape(16.dp))
                .background(BackgroundElevated)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 20.dp)
            ) {
                Text(
                    text = stringResource(R.string.ai_model_title),
                    style = ArflixTypography.sectionTitle,
                    color = TextPrimary,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.ai_model_dialog_subtitle),
                    style = ArflixTypography.caption,
                    color = TextSecondary,
                )
                if (isMobile) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = stringResource(R.string.custom_ai_gestures_hint),
                        color = TextSecondary.copy(alpha = 0.72f),
                        fontSize = 11.sp,
                    )
                }
                Spacer(modifier = Modifier.height(14.dp))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(scrollState, enabled = draggingId == null),
                    verticalArrangement = Arrangement.spacedBy(cardSpacingDp),
                ) {
                    builtInOptions.forEach { (model, label, baseNote) ->
                        val swipeId = "builtin:${model.name}"
                        val maskedKey = if (builtInKeyOwner == model) maskShortKey(builtInApiKey) else ""
                        val subtitle = if (maskedKey.isNotEmpty()) "$baseNote · $maskedKey" else baseNote
                        val isSelected = !customActive && model == currentBuiltInModel

                        if (isMobile) {
                            key(swipeId) {
                                TouchAiServiceCard(
                                    cardKey = swipeId,
                                    title = label,
                                    subtitle = subtitle,
                                    isSelected = isSelected,
                                    isDragging = false,
                                    isDraggedOrSettling = false,
                                    dragTranslationY = 0f,
                                    siblingShiftY = 0f,
                                    snapSiblingReset = false,
                                    isRevealed = revealedSwipeId == swipeId,
                                    revealWidthPx = revealWidthPx,
                                    canDrag = false,
                                    onHeightChanged = {},
                                    onRevealChange = { reveal ->
                                        revealedSwipeId = if (reveal) swipeId else null
                                    },
                                    onTap = {
                                        if (revealedSwipeId != null) {
                                            revealedSwipeId = null
                                        } else {
                                            customAiStore?.activate(null)
                                            onBuiltInSelected(model)
                                        }
                                    },
                                    onEdit = {
                                        revealedSwipeId = null
                                        editingBuiltIn = model
                                    },
                                    onDelete = null,
                                )
                            }
                        } else {
                            TvBuiltInServiceRow(
                                title = label,
                                subtitle = subtitle,
                                isSelected = isSelected,
                                onSelect = {
                                    customAiStore?.activate(null)
                                    onBuiltInSelected(model)
                                },
                                onEdit = { editingBuiltIn = model },
                            )
                        }
                    }

                    orderedProfiles.forEachIndexed { index, profile ->
                        key(profile.id) {
                            val swipeId = "custom:${profile.id}"
                            val isSelected = customProfiles.activeId == profile.id && profile.isComplete
                            val subtitle = "${profile.model} · ${protocolName(profile.protocol)}" +
                                if (profile.isComplete) "" else " · ${stringResource(R.string.custom_ai_incomplete)}"

                            if (isMobile) {
                                val isDragging = draggingId == profile.id
                                val isSettling = settlingId == profile.id
                                val siblingShiftY = if (
                                    draggingId != null &&
                                    dragStartIndex >= 0 &&
                                    dragTargetIndex >= 0 &&
                                    index != dragStartIndex
                                ) {
                                    val draggedIdAtStart = orderedProfiles.getOrNull(dragStartIndex)?.id
                                    val draggedStep = (draggedIdAtStart?.let { itemHeights[it] } ?: defaultCardHeightPx) + cardSpacingPx
                                    when {
                                        dragStartIndex < dragTargetIndex && index in (dragStartIndex + 1)..dragTargetIndex -> -draggedStep
                                        dragStartIndex > dragTargetIndex && index in dragTargetIndex until dragStartIndex -> draggedStep
                                        else -> 0f
                                    }
                                } else {
                                    0f
                                }

                                TouchAiServiceCard(
                                    cardKey = swipeId,
                                    title = profile.displayName,
                                    subtitle = subtitle,
                                    isSelected = isSelected,
                                    isDragging = isDragging,
                                    isDraggedOrSettling = isDragging || isSettling,
                                    dragTranslationY = when {
                                        isDragging -> dragTranslationY
                                        isSettling -> settleOffsetY.value
                                        else -> 0f
                                    },
                                    siblingShiftY = siblingShiftY,
                                    snapSiblingReset = snapSiblingReset,
                                    isRevealed = revealedSwipeId == swipeId,
                                    revealWidthPx = revealWidthPx,
                                    canDrag = customAiStore != null,
                                    onHeightChanged = { h -> itemHeights[profile.id] = h.toFloat() },
                                    onRevealChange = { reveal ->
                                        revealedSwipeId = if (reveal) swipeId else null
                                    },
                                    onTap = {
                                        if (revealedSwipeId != null) {
                                            revealedSwipeId = null
                                        } else if (profile.isComplete) {
                                            customAiStore?.activate(profile.id)
                                            onDismiss()
                                        } else {
                                            editingService = profile
                                        }
                                    },
                                    onEdit = {
                                        revealedSwipeId = null
                                        editingService = profile
                                    },
                                    onDelete = {
                                        revealedSwipeId = null
                                        pendingDelete = profile
                                    },
                                    onDragStart = {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        settleJob?.cancel()
                                        settleJob = null
                                        revealedSwipeId = null
                                        settlingId = null
                                        snapSiblingReset = false
                                        val idx = orderedProfiles.indexOfFirst { it.id == profile.id }
                                        dragStartIndex = idx
                                        dragTargetIndex = idx
                                        dragTranslationY = 0f
                                        draggingId = profile.id
                                    },
                                    onDragDeltaY = { deltaY ->
                                        val from = dragStartIndex
                                        if (from < 0 || orderedProfiles.size <= 1) return@TouchAiServiceCard
                                        fun stepPx(i: Int): Float {
                                            val id = orderedProfiles.getOrNull(i)?.id
                                            return (id?.let { itemHeights[it] } ?: defaultCardHeightPx) + cardSpacingPx
                                        }
                                        fun slotDelta(f: Int, t: Int): Float = when {
                                            t > f -> ((f + 1)..t).sumOf { stepPx(it).toDouble() }.toFloat()
                                            t < f -> -(t until f).sumOf { stepPx(it).toDouble() }.toFloat()
                                            else -> 0f
                                        }
                                        val minDragY = if (from > 0) slotDelta(from, 0) else 0f
                                        val maxDragY = if (from < orderedProfiles.lastIndex) slotDelta(from, orderedProfiles.lastIndex) else 0f
                                        val nextY = (dragTranslationY + deltaY).coerceIn(minDragY, maxDragY)
                                        dragTranslationY = nextY
                                        var t = dragTargetIndex.coerceIn(0, orderedProfiles.lastIndex)
                                        while (t < orderedProfiles.lastIndex) {
                                            val belowStep = stepPx(if (t < from) t else t + 1)
                                            if (nextY > slotDelta(from, t) + belowStep * 0.5f) t++ else break
                                        }
                                        while (t > 0) {
                                            val aboveStep = stepPx(if (t <= from) t - 1 else t)
                                            if (nextY < slotDelta(from, t) - aboveStep * 0.5f) t-- else break
                                        }
                                        if (t != dragTargetIndex) {
                                            dragTargetIndex = t
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                    },
                                    onDragEnd = { commitOrder ->
                                        val from = dragStartIndex
                                        val to = dragTargetIndex
                                        val curY = dragTranslationY
                                        val droppedId = draggingId ?: return@TouchAiServiceCard
                                        fun stepPx(i: Int): Float {
                                            val id = orderedProfiles.getOrNull(i)?.id
                                            return (id?.let { itemHeights[it] } ?: defaultCardHeightPx) + cardSpacingPx
                                        }
                                        fun slotDelta(f: Int, t: Int): Float = when {
                                            t > f -> ((f + 1)..t).sumOf { stepPx(it).toDouble() }.toFloat()
                                            t < f -> -(t until f).sumOf { stepPx(it).toDouble() }.toFloat()
                                            else -> 0f
                                        }
                                        val committed = commitOrder &&
                                            from >= 0 && to >= 0 && from != to &&
                                            from < orderedProfiles.size && to < orderedProfiles.size
                                        val nextList = if (committed) {
                                            orderedProfiles.toMutableList().apply { add(to, removeAt(from)) }
                                        } else null
                                        val residualY = if (committed) curY - slotDelta(from, to) else curY
                                        settleJob?.cancel()
                                        settleJob = settleScope.launch {
                                            settleOffsetY.snapTo(residualY)
                                            if (nextList != null) {
                                                snapSiblingReset = true
                                                orderedProfiles = nextList
                                                customAiStore?.reorder(nextList.map { it.id })
                                            } else {
                                                snapSiblingReset = false
                                            }
                                            settlingId = droppedId
                                            draggingId = null
                                            dragStartIndex = -1
                                            dragTargetIndex = -1
                                            dragTranslationY = 0f
                                            settleOffsetY.animateTo(
                                                targetValue = 0f,
                                                animationSpec = spring(
                                                    dampingRatio = Spring.DampingRatioNoBouncy,
                                                    stiffness = Spring.StiffnessMedium,
                                                ),
                                            )
                                            if (settlingId == droppedId) {
                                                settlingId = null
                                                snapSiblingReset = false
                                            }
                                        }
                                    },
                                )
                            } else {
                                TvCustomServiceRow(
                                    profile = profile,
                                    subtitle = subtitle,
                                    isSelected = isSelected,
                                    canMoveUp = index > 0,
                                    canMoveDown = index < orderedProfiles.lastIndex,
                                    onSelect = {
                                        if (profile.isComplete) {
                                            customAiStore?.activate(profile.id)
                                            onDismiss()
                                        } else {
                                            editingService = profile
                                        }
                                    },
                                    onMoveUp = {
                                        if (index > 0) {
                                            val ids = orderedProfiles.map { it.id }.toMutableList()
                                            ids.add(index - 1, ids.removeAt(index))
                                            customAiStore?.reorder(ids)
                                        }
                                    },
                                    onMoveDown = {
                                        if (index < orderedProfiles.lastIndex) {
                                            val ids = orderedProfiles.map { it.id }.toMutableList()
                                            ids.add(index + 1, ids.removeAt(index))
                                            customAiStore?.reorder(ids)
                                        }
                                    },
                                    onEdit = { editingService = profile },
                                    onDelete = { pendingDelete = profile },
                                )
                            }
                        }
                    }

                    if (customAiStore != null) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Surface(
                            onClick = {
                                revealedSwipeId = null
                                editingService = CustomAiConfig()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .pointerInput(Unit) {
                                    detectTapGestures(onTap = {
                                        revealedSwipeId = null
                                        editingService = CustomAiConfig()
                                    })
                                },
                            colors = ClickableSurfaceDefaults.colors(
                                containerColor = Color.White.copy(alpha = 0.08f),
                                focusedContainerColor = Pink.copy(alpha = 0.25f),
                            ),
                            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = null,
                                    tint = AccentWhite,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.custom_ai_add),
                                    style = ArflixTypography.cardTitle.copy(fontSize = 14.sp),
                                    color = AccentWhite,
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.custom_ai_device_storage),
                    color = TextSecondary.copy(alpha = 0.75f),
                    fontSize = 11.sp,
                )
            }
        }
    }

    editingBuiltIn?.let { model ->
        BuiltInAiEditorDialog(
            model = model,
            builtInApiKey = builtInApiKey,
            currentBuiltInModel = currentBuiltInModel,
            onSave = { key ->
                onSaveBuiltInApiKey(model, key)
                editingBuiltIn = null
            },
            onOpenQr = {
                editingBuiltIn = null
                onOpenBuiltInQr()
            },
            onCancel = { editingBuiltIn = null },
        )
    }

    editingService?.let { start ->
        val isNew = customProfiles.profiles.none { it.id == start.id && start.id.isNotBlank() }
        val wasActive = customProfiles.activeId == start.id
        CustomAiEditorDialog(
            initial = start,
            isNew = isNew,
            targetLanguageName = targetLanguageName,
            onSave = { draft ->
                customAiStore?.save(draft, activate = isNew || wasActive)
                editingService = null
            },
            onDelete = {
                customAiStore?.delete(start.id)
                editingService = null
            },
            onCancel = { editingService = null },
        )
    }

    pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = BackgroundElevated,
            title = {
                Text(
                    text = stringResource(R.string.custom_ai_delete_confirm_title),
                    color = TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.custom_ai_delete_confirm_body, target.displayName),
                    color = TextSecondary,
                    fontSize = 13.5.sp,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    customAiStore?.delete(target.id)
                    pendingDelete = null
                }) {
                    Text(stringResource(R.string.delete), color = ErrorRed, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(stringResource(R.string.cancel), color = TextSecondary)
                }
            },
        )
    }
}

@Composable
private fun TouchAiServiceCard(
    cardKey: String,
    title: String,
    subtitle: String,
    isSelected: Boolean,
    isDragging: Boolean,
    isDraggedOrSettling: Boolean,
    dragTranslationY: Float,
    siblingShiftY: Float,
    snapSiblingReset: Boolean,
    isRevealed: Boolean,
    revealWidthPx: Float,
    canDrag: Boolean,
    onHeightChanged: (Int) -> Unit,
    onRevealChange: (Boolean) -> Unit,
    onTap: () -> Unit,
    onEdit: () -> Unit,
    onDelete: (() -> Unit)?,
    onDragStart: () -> Unit = {},
    onDragDeltaY: (Float) -> Unit = {},
    onDragEnd: (commitOrder: Boolean) -> Unit = {},
) {
    val effectiveRevealWidthPx = if (onDelete != null) revealWidthPx else revealWidthPx * 0.5f
    var swipeDragOffset by remember(cardKey) { mutableStateOf<Float?>(null) }
    val currentIsDragging by rememberUpdatedState(isDragging)
    val currentIsRevealed by rememberUpdatedState(isRevealed)
    val currentRevealWidthPx by rememberUpdatedState(effectiveRevealWidthPx)
    val currentOnRevealChange by rememberUpdatedState(onRevealChange)
    val currentOnTap by rememberUpdatedState(onTap)
    val currentOnDragStart by rememberUpdatedState(onDragStart)
    val currentOnDragDeltaY by rememberUpdatedState(onDragDeltaY)
    val currentOnDragEnd by rememberUpdatedState(onDragEnd)

    val targetSwipeX = if (isDragging) 0f else (swipeDragOffset ?: if (isRevealed) -effectiveRevealWidthPx else 0f)
    val animatedSwipeX by animateFloatAsState(
        targetValue = targetSwipeX,
        animationSpec = if (swipeDragOffset != null) snap() else tween(180),
        label = "aiCardSwipe",
    )
    val liftProgress by animateFloatAsState(
        targetValue = if (isDragging) 1f else 0f,
        animationSpec = tween(150),
        label = "aiCardLift",
    )
    val animatedSiblingShiftY by animateFloatAsState(
        targetValue = siblingShiftY,
        animationSpec = if (snapSiblingReset) snap() else spring(
            dampingRatio = 0.85f,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "aiCardSiblingShift",
    )

    val cardBg = when {
        isDragging -> Pink.copy(alpha = 0.22f).compositeOver(BackgroundElevated)
        isSelected -> Pink.copy(alpha = 0.15f).compositeOver(BackgroundElevated)
        else -> Color.White.copy(alpha = 0.04f).compositeOver(BackgroundElevated)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .onSizeChanged { onHeightChanged(it.height) }
            .zIndex(if (isDraggedOrSettling) 2f else 0f)
            .graphicsLayer {
                translationY = if (isDraggedOrSettling) dragTranslationY else animatedSiblingShiftY
                val scale = 1f + 0.025f * liftProgress
                scaleX = scale
                scaleY = scale
                shadowElevation = 18f * liftProgress
            }
            .clip(RoundedCornerShape(12.dp))
            .then(
                if (liftProgress > 0.01f) {
                    Modifier.border(1.dp, Pink.copy(alpha = 0.55f * liftProgress), RoundedCornerShape(12.dp))
                } else Modifier
            )
    ) {
        if (animatedSwipeX < -2f || isRevealed) {
            Row(
                modifier = Modifier.matchParentSize(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier
                        .width(68.dp)
                        .fillMaxHeight()
                        .background(Color(0xFF2D2D2D))
                        .clickable { onEdit() },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = stringResource(R.string.custom_ai_edit),
                        tint = TextPrimary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = stringResource(R.string.custom_ai_edit),
                        color = TextPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                }
                if (onDelete != null) {
                    Column(
                        modifier = Modifier
                            .width(68.dp)
                            .fillMaxHeight()
                            .background(ErrorRed)
                            .clickable { onDelete() },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = stringResource(R.string.delete),
                            tint = Color.White,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = stringResource(R.string.delete),
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(animatedSwipeX.roundToInt(), 0) }
                .clip(RoundedCornerShape(12.dp))
                .background(cardBg)
                .then(
                    if (canDrag) {
                        Modifier.pointerInput(cardKey) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = {
                                    swipeDragOffset = null
                                    currentOnDragStart()
                                },
                                onDrag = { change, amount ->
                                    change.consume()
                                    currentOnDragDeltaY(amount.y)
                                },
                                onDragEnd = { currentOnDragEnd(true) },
                                onDragCancel = { currentOnDragEnd(false) },
                            )
                        }
                    } else Modifier
                )
                .pointerInput(cardKey, effectiveRevealWidthPx) {
                    detectHorizontalDragGestures(
                        onDragStart = {
                            if (currentIsDragging) return@detectHorizontalDragGestures
                            val maxWidth = currentRevealWidthPx
                            swipeDragOffset = if (currentIsRevealed) -maxWidth else 0f
                            if (!currentIsRevealed) currentOnRevealChange(false)
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            if (currentIsDragging) return@detectHorizontalDragGestures
                            change.consume()
                            val maxWidth = currentRevealWidthPx
                            val current = swipeDragOffset ?: if (currentIsRevealed) -maxWidth else 0f
                            swipeDragOffset = (current + dragAmount).coerceIn(-maxWidth, 0f)
                        },
                        onDragEnd = {
                            val current = swipeDragOffset ?: 0f
                            currentOnRevealChange(current < -currentRevealWidthPx * 0.4f)
                            swipeDragOffset = null
                        },
                        onDragCancel = { swipeDragOffset = null },
                    )
                }
                .clickable(enabled = !isDragging) { currentOnTap() }
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = ArflixTypography.cardTitle,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = ArflixTypography.caption,
                    color = TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (isSelected) {
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = Pink,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun TvBuiltInServiceRow(
    title: String,
    subtitle: String,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onEdit: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            onClick = onSelect,
            modifier = Modifier.weight(1f),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = if (isSelected) Pink.copy(alpha = 0.15f) else Color.White.copy(alpha = 0.04f),
                focusedContainerColor = Pink.copy(alpha = 0.25f),
            ),
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = ArflixTypography.cardTitle,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = subtitle,
                        style = ArflixTypography.caption,
                        color = TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (isSelected) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        tint = Pink,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
        TvRowActionIcon(Icons.Default.Edit, stringResource(R.string.custom_ai_edit), onEdit)
    }
}

@Composable
private fun TvCustomServiceRow(
    profile: CustomAiConfig,
    subtitle: String,
    isSelected: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onSelect: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            onClick = onSelect,
            modifier = Modifier.weight(1f),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = if (isSelected) Pink.copy(alpha = 0.15f) else Color.White.copy(alpha = 0.04f),
                focusedContainerColor = Pink.copy(alpha = 0.25f),
            ),
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = profile.displayName,
                        style = ArflixTypography.cardTitle,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = subtitle,
                        style = ArflixTypography.caption,
                        color = TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (isSelected) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        tint = Pink,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
        if (canMoveUp) {
            TvRowActionIcon(Icons.Default.ArrowUpward, stringResource(R.string.custom_ai_move_up), onMoveUp)
        }
        if (canMoveDown) {
            TvRowActionIcon(Icons.Default.ArrowDownward, stringResource(R.string.custom_ai_move_down), onMoveDown)
        }
        TvRowActionIcon(Icons.Default.Edit, stringResource(R.string.custom_ai_edit), onEdit)
        TvRowActionIcon(Icons.Default.Delete, stringResource(R.string.delete), onDelete, tint = ErrorRed)
    }
}

@Composable
private fun BuiltInAiEditorDialog(
    model: SubtitleAiModel,
    builtInApiKey: String,
    currentBuiltInModel: SubtitleAiModel,
    onSave: (String) -> Unit,
    onOpenQr: () -> Unit,
    onCancel: () -> Unit,
) {
    val owner = resolvedBuiltInKeyOwner(builtInApiKey, currentBuiltInModel)
    val hasKeyForThis = owner == model && builtInApiKey.isNotBlank()
    val otherOwner = owner?.takeIf { it != model && builtInApiKey.isNotBlank() }

    var draftKey by remember(model, builtInApiKey) {
        mutableStateOf(if (hasKeyForThis) builtInApiKey else "")
    }
    var showKey by remember { mutableStateOf(false) }

    val promptRes = when (model) {
        SubtitleAiModel.GROQ_LLAMA_70B -> R.string.ai_api_key_dialog_subtitle_groq
        SubtitleAiModel.GEMINI_FLASH_25 -> R.string.ai_api_key_dialog_subtitle_gemini
        SubtitleAiModel.CLAUDE_HAIKU -> R.string.ai_api_key_dialog_subtitle_claude
    }
    val disclaimerRes = when (model) {
        SubtitleAiModel.GROQ_LLAMA_70B -> R.string.ai_groq_disclaimer
        SubtitleAiModel.GEMINI_FLASH_25 -> R.string.ai_gemini_disclaimer
        SubtitleAiModel.CLAUDE_HAIKU -> R.string.ai_claude_disclaimer
    }
    val placeholder = when (model) {
        SubtitleAiModel.GROQ_LLAMA_70B -> "gsk_..."
        SubtitleAiModel.GEMINI_FLASH_25 -> "AIzaSy..."
        SubtitleAiModel.CLAUDE_HAIKU -> "sk-ant-..."
    }

    BackHandler { onCancel() }

    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .widthIn(max = 520.dp)
                .safeDrawingPadding()
                .imePadding()
                .clip(RoundedCornerShape(16.dp))
                .background(BackgroundElevated)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = builtInAiModelLabel(model),
                        color = TextPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    IconButton(onClick = onCancel, modifier = Modifier.size(32.dp).clip(CircleShape)) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.cancel), tint = TextSecondary)
                    }
                }

                Text(
                    text = stringResource(promptRes),
                    color = TextSecondary,
                    fontSize = 12.5.sp,
                )

                if (otherOwner != null) {
                    Text(
                        text = stringResource(
                            R.string.custom_ai_builtin_key_replaces_other,
                            builtInAiShortLabel(otherOwner),
                            maskShortKey(builtInApiKey),
                        ),
                        color = TextSecondary,
                        fontSize = 11.5.sp,
                    )
                }

                Field(
                    label = stringResource(R.string.custom_ai_key),
                    value = draftKey,
                    placeholder = placeholder,
                    keyboard = KeyboardType.Password,
                    visual = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailing = {
                        Text(
                            if (showKey) stringResource(R.string.custom_ai_hide) else stringResource(R.string.custom_ai_show),
                            color = AccentWhite,
                            fontSize = 12.sp,
                            modifier = Modifier.clickable { showKey = !showKey }.padding(8.dp),
                        )
                    },
                ) { v -> draftKey = v }

                Text(
                    text = stringResource(disclaimerRes),
                    color = TextSecondary.copy(alpha = 0.78f),
                    fontSize = 11.sp,
                )

                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ActionButton(
                        text = stringResource(R.string.save),
                        enabled = draftKey.trim().isNotBlank(),
                        primary = true,
                    ) { onSave(draftKey.trim()) }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(AccentWhite.copy(alpha = 0.16f))
                            .clickable { onOpenQr() }
                            .padding(horizontal = 12.dp, vertical = 9.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.QrCode,
                                contentDescription = null,
                                tint = AccentWhite,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = stringResource(R.string.ai_scan_qr_title),
                                color = AccentWhite,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }

                    if (hasKeyForThis) {
                        ActionButton(
                            text = stringResource(R.string.custom_ai_builtin_clear_key),
                            enabled = true,
                            danger = true,
                        ) { onSave("") }
                    }

                    Text(
                        stringResource(R.string.cancel),
                        color = TextSecondary,
                        fontSize = 12.5.sp,
                        modifier = Modifier.clickable { onCancel() }.padding(6.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun TvRowActionIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    onClick: () -> Unit,
    tint: Color = TextSecondary,
) {
    Surface(
        onClick = onClick,
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.White.copy(alpha = 0.06f),
            focusedContainerColor = Pink.copy(alpha = 0.28f),
        ),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
    ) {
        Box(modifier = Modifier.size(36.dp), contentAlignment = Alignment.Center) {
            Icon(imageVector = icon, contentDescription = description, tint = tint, modifier = Modifier.size(17.dp))
        }
    }
}

@Composable
private fun CustomAiEditorDialog(
    initial: CustomAiConfig,
    isNew: Boolean,
    targetLanguageName: String,
    onSave: (CustomAiConfig) -> Unit,
    onDelete: () -> Unit,
    onCancel: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val service = remember { SubtitleTranslationService(apiKeyProvider = { "" }) }
    var draft by remember(initial) { mutableStateOf(initial) }
    var maxTokensText by remember(initial) { mutableStateOf(initial.maxTokens.toString()) }
    var showKey by remember { mutableStateOf(false) }
    var testState by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var testing by remember { mutableStateOf(false) }

    fun edit(t: (CustomAiConfig) -> CustomAiConfig) {
        draft = t(draft)
        testState = null
    }

    fun finalDraft(): CustomAiConfig = draft.copy(
        name = draft.name.trim().ifBlank { draft.model },
        maxTokens = (maxTokensText.trim().toIntOrNull() ?: CustomAiConfig.DEFAULT_MAX_TOKENS)
            .coerceIn(CustomAiConfig.MIN_MAX_TOKENS, CustomAiConfig.MAX_OUTPUT_TOKENS),
    )

    val endpoint = draft.endpointUrl()
    val bodyOk = draft.extraBody.isBlank() || runCatching { org.json.JSONObject(draft.extraBody) }.isSuccess

    BackHandler { onCancel() }

    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .widthIn(max = 560.dp)
                .safeDrawingPadding()
                .imePadding()
                .clip(RoundedCornerShape(16.dp))
                .background(BackgroundElevated)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = if (isNew) stringResource(R.string.custom_ai_new) else stringResource(R.string.custom_ai_edit_service),
                        color = TextPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    IconButton(onClick = onCancel, modifier = Modifier.size(32.dp).clip(CircleShape)) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.cancel), tint = TextSecondary)
                    }
                }

                Text(stringResource(R.string.custom_ai_preset), color = TextPrimary, fontSize = 13.sp)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AiPresets.all.forEach { preset ->
                        Chip(text = preset.name, selected = false) {
                            edit {
                                it.copy(
                                    protocol = preset.protocol,
                                    baseUrl = preset.baseUrl,
                                    model = preset.model,
                                    name = if (it.name.isBlank()) preset.name else it.name,
                                )
                            }
                        }
                    }
                }

                Field(stringResource(R.string.custom_ai_name), draft.name, placeholder = "OpenAI") { v ->
                    edit { it.copy(name = v) }
                }

                Text(stringResource(R.string.custom_ai_protocol), color = TextPrimary, fontSize = 13.sp)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AiProtocol.entries.forEach { p ->
                        Chip(text = protocolName(p), selected = draft.protocol == p) {
                            edit { it.copy(protocol = p) }
                        }
                    }
                }

                Field(stringResource(R.string.custom_ai_endpoint), draft.baseUrl, placeholder = "https://api.openai.com/v1", keyboard = KeyboardType.Uri) { v ->
                    edit { it.copy(baseUrl = v.trim()) }
                }
                if (endpoint.isNotBlank()) {
                    Text(stringResource(R.string.custom_ai_request_url, endpoint), color = TextSecondary, fontSize = 10.5.sp)
                }

                Field(
                    stringResource(R.string.custom_ai_key),
                    draft.apiKey,
                    placeholder = "sk-…",
                    keyboard = KeyboardType.Password,
                    visual = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailing = {
                        Text(
                            if (showKey) stringResource(R.string.custom_ai_hide) else stringResource(R.string.custom_ai_show),
                            color = AccentWhite,
                            fontSize = 12.sp,
                            modifier = Modifier.clickable { showKey = !showKey }.padding(8.dp),
                        )
                    },
                ) { v -> edit { it.copy(apiKey = v.trim()) } }

                Field(stringResource(R.string.custom_ai_model), draft.model, placeholder = "gpt-4.1-mini / claude-…") { v ->
                    edit { it.copy(model = v.trim()) }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(modifier = Modifier.weight(1f)) {
                        Field(stringResource(R.string.custom_ai_temperature), draft.temperature, placeholder = "0.2", keyboard = KeyboardType.Decimal) { v ->
                            edit { it.copy(temperature = v.trim()) }
                        }
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Field(stringResource(R.string.custom_ai_max_tokens), maxTokensText, placeholder = "4096", keyboard = KeyboardType.Number) { v ->
                                maxTokensText = v.filter { it.isDigit() }
                                testState = null
                            }
                            Text(
                                text = stringResource(R.string.custom_ai_max_tokens_hint),
                                color = TextSecondary,
                                fontSize = 10.5.sp,
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.custom_ai_thinking_effort), color = TextPrimary, fontSize = 13.sp)
                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ThinkingEffort.entries.forEach { effort ->
                            Chip(text = thinkingEffortLabel(effort), selected = draft.thinkingEffort == effort) {
                                edit { it.copy(thinkingEffort = effort) }
                            }
                        }
                    }
                    Text(stringResource(R.string.custom_ai_thinking_effort_desc), color = TextSecondary, fontSize = 11.sp)
                }

                Field(stringResource(R.string.custom_ai_headers), draft.extraHeaders, placeholder = "HTTP-Referer: https://example.com", singleLine = false) { v ->
                    edit { it.copy(extraHeaders = v) }
                }
                Field(stringResource(R.string.custom_ai_body), draft.extraBody, placeholder = "{\"top_p\": 0.9}", singleLine = false) { v ->
                    edit { it.copy(extraBody = v) }
                }
                if (!bodyOk) Text(stringResource(R.string.custom_ai_invalid_json), color = ErrorRed, fontSize = 11.sp)

                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val canSave = draft.isComplete
                    ActionButton(stringResource(R.string.save), enabled = canSave, primary = true) { onSave(finalDraft()) }
                    ActionButton(
                        if (testing) stringResource(R.string.custom_ai_testing) else stringResource(R.string.custom_ai_test),
                        enabled = canSave && !testing,
                    ) {
                        testing = true
                        testState = null
                        scope.launch {
                            try {
                                val result = service.testCustom(finalDraft(), targetLanguageName.ifBlank { "English" })
                                testState = if (result.success) true to result.lines.firstOrNull().orEmpty()
                                else false to result.errorMessage.orEmpty()
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                testState = false to ""
                            } finally {
                                testing = false
                            }
                        }
                    }
                    if (!isNew) ActionButton(stringResource(R.string.delete), enabled = true, danger = true) { onDelete() }
                    Text(
                        stringResource(R.string.cancel),
                        color = TextSecondary,
                        fontSize = 12.5.sp,
                        modifier = Modifier.clickable { onCancel() }.padding(6.dp),
                    )
                }

                if (!draft.isComplete) {
                    Text(stringResource(R.string.custom_ai_incomplete_input), color = TextSecondary, fontSize = 11.sp)
                }
                testState?.let { (ok, msg) ->
                    Text(
                        if (ok) stringResource(R.string.custom_ai_test_ok, msg)
                        else stringResource(R.string.custom_ai_test_failed, friendlyError(msg)),
                        color = if (ok) SuccessGreen else ErrorRed,
                        fontSize = 12.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun thinkingEffortLabel(effort: ThinkingEffort): String = when (effort) {
    ThinkingEffort.DEFAULT -> stringResource(R.string.custom_ai_thinking_default)
    ThinkingEffort.OFF -> stringResource(R.string.custom_ai_thinking_off)
    ThinkingEffort.LOW -> stringResource(R.string.custom_ai_thinking_low)
    ThinkingEffort.MEDIUM -> stringResource(R.string.custom_ai_thinking_medium)
    ThinkingEffort.HIGH -> stringResource(R.string.custom_ai_thinking_high)
    ThinkingEffort.XHIGH -> stringResource(R.string.custom_ai_thinking_xhigh)
    ThinkingEffort.MAX -> stringResource(R.string.custom_ai_thinking_max)
}

@Composable
private fun ActionButton(text: String, enabled: Boolean, primary: Boolean = false, danger: Boolean = false, onClick: () -> Unit) {
    val tint = if (danger) ErrorRed else AccentWhite
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(
                when {
                    !enabled -> tint.copy(alpha = 0.08f)
                    primary -> tint
                    else -> tint.copy(alpha = 0.22f)
                }
            )
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 14.dp, vertical = 9.dp)
    ) {
        Text(
            text = text,
            color = if (primary && enabled) Color.Black else tint.copy(alpha = if (enabled) 1f else 0.5f),
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

internal fun protocolName(p: AiProtocol): String = when (p) {
    AiProtocol.OPENAI_CHAT -> "OpenAI Chat Completions"
    AiProtocol.OPENAI_RESPONSES -> "OpenAI Responses"
    AiProtocol.ANTHROPIC -> "Anthropic Messages"
}

@Composable
private fun friendlyError(raw: String): String = when {
    raw.isBlank() -> stringResource(R.string.custom_ai_unknown_error)
    raw == "RATE_LIMITED" -> stringResource(R.string.custom_ai_rate_limited)
    raw.startsWith("HTTP 401") || raw.startsWith("HTTP 403") -> stringResource(R.string.custom_ai_rejected_key, raw.take(120))
    raw.startsWith("HTTP 404") -> stringResource(R.string.custom_ai_not_found, raw.take(120))
    else -> raw.take(200)
}

@Composable
private fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) AccentWhite else TextPrimary.copy(alpha = 0.12f))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 7.dp)
    ) {
        Text(
            text = text,
            color = if (selected) Color.Black else TextPrimary,
            fontSize = 12.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

@Composable
private fun Field(
    label: String,
    value: String,
    placeholder: String = "",
    keyboard: KeyboardType = KeyboardType.Text,
    visual: VisualTransformation = VisualTransformation.None,
    singleLine: Boolean = true,
    trailing: (@Composable () -> Unit)? = null,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label, fontSize = 12.sp) },
        placeholder = { Text(placeholder, fontSize = 12.sp, color = TextSecondary) },
        singleLine = singleLine,
        minLines = if (singleLine) 1 else 2,
        visualTransformation = visual,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard, autoCorrect = false),
        trailingIcon = trailing,
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = TextPrimary,
            unfocusedTextColor = TextPrimary,
            focusedBorderColor = AccentWhite,
            unfocusedBorderColor = Color.White.copy(alpha = 0.25f),
            focusedLabelColor = AccentWhite,
            unfocusedLabelColor = TextSecondary,
            cursorColor = AccentWhite,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}
