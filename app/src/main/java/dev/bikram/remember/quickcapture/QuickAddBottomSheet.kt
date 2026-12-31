package dev.bikram.remember.quickcapture

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animate
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.bikram.remember.R
import dev.bikram.remember.data.DefaultNotePreferencesState
import dev.bikram.remember.data.Importance
import dev.bikram.remember.data.NoteKind
import dev.bikram.remember.data.NoteReminder
import dev.bikram.remember.data.ReminderPreferencesState
import dev.bikram.remember.data.SnoozeType
import dev.bikram.remember.ui.common.AppBottomSheetDragHandle
import dev.bikram.remember.ui.common.RememberMaterialRoundedSymbol
import dev.bikram.remember.ui.common.TitleNoNewlinesTransformation
import dev.bikram.remember.ui.common.enterMovesFocusNext
import dev.bikram.remember.ui.common.isLandscape
import dev.bikram.remember.ui.common.rememberHoistedStringTextFieldState
import dev.bikram.remember.ui.components.RememberButton
import dev.bikram.remember.ui.components.RememberIconButton
import dev.bikram.remember.ui.components.RememberTextButton
import dev.bikram.remember.ui.edit.ReminderPickerSheet
import dev.bikram.remember.ui.edit.TagEditorSheet
import dev.bikram.remember.ui.theme.reducedMotionAwareSpec
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private const val SHEET_DISMISS_DRAG_THRESHOLD_DP = 100
private const val SHEET_DISMISS_FLING_VELOCITY_PX = 900f
private const val SHEET_INITIAL_DIM_AMOUNT = 0.58f

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
)
@Composable
internal fun QuickAddBottomSheet(
    noteKind: NoteKind,
    title: String,
    body: String,
    checklistItems: List<QuickAddChecklistItem>,
    reminders: List<NoteReminder>,
    tags: List<String>,
    availableTags: List<String>,
    tagNoteCounts: Map<String, Int>,
    importance: Importance,
    defaultNoteState: DefaultNotePreferencesState,
    reminderState: ReminderPreferencesState,
    isSaving: Boolean,
    onToggleNoteKind: () -> Unit,
    onTitleChange: (String) -> Unit,
    onBodyChange: (String) -> Unit,
    onChecklistItemChange: (Long, String) -> Unit,
    onAddChecklistItem: () -> Long,
    onRemoveChecklistItem: (Long) -> Unit,
    onRemindersChange: (List<NoteReminder>) -> Unit,
    onClearReminders: () -> Unit,
    onTagsWithColorsChange: (List<String>, Map<String, String>) -> Unit,
    onEditExistingTag: (String, String, String?, Boolean) -> Unit,
    onDeleteExistingTag: (String) -> Unit,
    onImportanceChange: (Importance) -> Unit,
    onSave: () -> Unit,
    onOpenInEditor: () -> Unit,
    onDismiss: () -> Unit,
    onDimAmountChange: (Float) -> Unit = {},
) {
    val density = LocalDensity.current
    val landscape = isLandscape()
    var reminderPickerOpen by rememberSaveable { mutableStateOf(false) }
    var tagPickerOpen by rememberSaveable { mutableStateOf(false) }
    var importanceMenuExpanded by rememberSaveable { mutableStateOf(false) }
    var pendingFocusItemId by remember { mutableStateOf<Long?>(null) }
    var dismissRequested by remember { mutableStateOf(false) }

    val titleFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val windowInfo = LocalWindowInfo.current
    val dragOffsetPx = remember { Animatable(0f) }
    val dismissThresholdPx = with(density) { SHEET_DISMISS_DRAG_THRESHOLD_DP.dp.toPx() }
    val spatialOffsetSpec = reducedMotionAwareSpec(MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>())
    val exitOffsetSpec = reducedMotionAwareSpec(MaterialTheme.motionScheme.fastSpatialSpec<IntOffset>())
    val exitDimSpec = reducedMotionAwareSpec(MaterialTheme.motionScheme.fastEffectsSpec<Float>())
    val spatialFloatSpec = reducedMotionAwareSpec(MaterialTheme.motionScheme.defaultSpatialSpec<Float>())

    val visibilityState = remember { MutableTransitionState(false).apply { targetState = true } }
    val dismissSmoothly: () -> Unit = {
        if (!dismissRequested) {
            dismissRequested = true
            keyboardController?.hide()
            visibilityState.targetState = false
        }
    }

    LaunchedEffect(dismissRequested) {
        if (dismissRequested) {
            animate(
                initialValue = SHEET_INITIAL_DIM_AMOUNT,
                targetValue = 0f,
                animationSpec = exitDimSpec,
            ) { value, _ ->
                onDimAmountChange(value)
            }
            onDismiss()
        }
    }

    BackHandler(enabled = !reminderPickerOpen && !tagPickerOpen) {
        dismissSmoothly()
    }

    val canSave =
        !isSaving &&
            when (noteKind) {
                NoteKind.NOTE -> title.isNotBlank() || body.isNotBlank()
                NoteKind.LIST -> title.isNotBlank() || checklistItems.any { item -> item.text.isNotBlank() }
            }

    val imeVisible = WindowInsets.ime.getBottom(density) > 0

    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = dismissSmoothly,
                    ),
        )
        AnimatedVisibility(
            visibleState = visibilityState,
            enter = slideInVertically(animationSpec = spatialOffsetSpec) { fullHeight -> fullHeight },
            exit = slideOutVertically(animationSpec = exitOffsetSpec) { fullHeight -> fullHeight },
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            QuickAddSheetSurface(
                noteKind = noteKind,
                title = title,
                body = body,
                checklistItems = checklistItems,
                reminders = reminders,
                tags = tags,
                importance = importance,
                landscape = landscape,
                imeVisible = imeVisible,
                isSaving = isSaving,
                canSave = canSave,
                dismissRequested = dismissRequested,
                importanceMenuExpanded = importanceMenuExpanded,
                titleFocusRequester = titleFocusRequester,
                windowInfo = windowInfo,
                keyboardController = keyboardController,
                pendingFocusItemId = pendingFocusItemId,
                dragOffsetPx = dragOffsetPx,
                dismissThresholdPx = dismissThresholdPx,
                spatialFloatSpec = spatialFloatSpec,
                onPendingFocusConsumed = { pendingFocusItemId = null },
                onToggleNoteKind = onToggleNoteKind,
                onTitleChange = onTitleChange,
                onBodyChange = onBodyChange,
                onChecklistItemChange = onChecklistItemChange,
                onAddItemAndFocus = { pendingFocusItemId = onAddChecklistItem() },
                onRemoveChecklistItem = onRemoveChecklistItem,
                onOpenReminderPicker = { reminderPickerOpen = true },
                onClearReminders = onClearReminders,
                onOpenTagPicker = { tagPickerOpen = true },
                onImportanceMenuExpandedChange = { expanded -> importanceMenuExpanded = expanded },
                onImportanceChange = onImportanceChange,
                onOpenInEditor = onOpenInEditor,
                onDismissSmoothly = dismissSmoothly,
                onSave = {
                    keyboardController?.hide()
                    onSave()
                },
            )
        }
    }

    QuickAddPickerSheets(
        reminderPickerOpen = reminderPickerOpen,
        tagPickerOpen = tagPickerOpen,
        reminders = reminders,
        tags = tags,
        availableTags = availableTags,
        tagNoteCounts = tagNoteCounts,
        defaultNoteState = defaultNoteState,
        reminderState = reminderState,
        onRemindersChange = onRemindersChange,
        onTagsWithColorsChange = onTagsWithColorsChange,
        onEditExistingTag = onEditExistingTag,
        onDeleteExistingTag = onDeleteExistingTag,
        onDismissReminderPicker = { reminderPickerOpen = false },
        onDismissTagPicker = { tagPickerOpen = false },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QuickAddSheetSurface(
    noteKind: NoteKind,
    title: String,
    body: String,
    checklistItems: List<QuickAddChecklistItem>,
    reminders: List<NoteReminder>,
    tags: List<String>,
    importance: Importance,
    landscape: Boolean,
    imeVisible: Boolean,
    isSaving: Boolean,
    canSave: Boolean,
    dismissRequested: Boolean,
    importanceMenuExpanded: Boolean,
    titleFocusRequester: FocusRequester,
    windowInfo: androidx.compose.ui.platform.WindowInfo,
    keyboardController: androidx.compose.ui.platform.SoftwareKeyboardController?,
    pendingFocusItemId: Long?,
    dragOffsetPx: Animatable<Float, *>,
    dismissThresholdPx: Float,
    spatialFloatSpec: androidx.compose.animation.core.AnimationSpec<Float>,
    onPendingFocusConsumed: () -> Unit,
    onToggleNoteKind: () -> Unit,
    onTitleChange: (String) -> Unit,
    onBodyChange: (String) -> Unit,
    onChecklistItemChange: (Long, String) -> Unit,
    onAddItemAndFocus: () -> Unit,
    onRemoveChecklistItem: (Long) -> Unit,
    onOpenReminderPicker: () -> Unit,
    onClearReminders: () -> Unit,
    onOpenTagPicker: () -> Unit,
    onImportanceMenuExpandedChange: (Boolean) -> Unit,
    onImportanceChange: (Importance) -> Unit,
    onOpenInEditor: () -> Unit,
    onDismissSmoothly: () -> Unit,
    onSave: () -> Unit,
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val containerColor = BottomSheetDefaults.ContainerColor

    LaunchedEffect(Unit) {
        snapshotFlow { windowInfo.isWindowFocused }.first { focused -> focused }
        if (!dismissRequested) {
            val _ = runCatching { titleFocusRequester.requestFocus() }
            keyboardController?.show()
        }
    }

    Surface(
        shape = BottomSheetDefaults.ExpandedShape,
        color = containerColor,
        contentColor = contentColorFor(containerColor),
        tonalElevation = BottomSheetDefaults.Elevation,
        modifier =
            Modifier
                .fillMaxWidth()
                .widthIn(max = 640.dp)
                .offset { IntOffset(0, dragOffsetPx.value.roundToInt()) }
                .draggable(
                    orientation = Orientation.Vertical,
                    state =
                        rememberDraggableState { delta ->
                            coroutineScope.launch {
                                dragOffsetPx.snapTo((dragOffsetPx.value + delta).coerceAtLeast(0f))
                            }
                        },
                    onDragStopped = { velocity ->
                        if (dragOffsetPx.value > dismissThresholdPx || velocity > SHEET_DISMISS_FLING_VELOCITY_PX) {
                            onDismissSmoothly()
                        } else {
                            coroutineScope.launch {
                                dragOffsetPx.animateTo(0f, animationSpec = spatialFloatSpec)
                            }
                        }
                    },
                ).clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding(),
        ) {
            AppBottomSheetDragHandle(compact = landscape)
            if (!(landscape && imeVisible)) {
                QuickAddHeaderRow(
                    noteKind = noteKind,
                    landscape = landscape,
                    isSaving = isSaving,
                    onToggleNoteKind = onToggleNoteKind,
                    onOpenInEditor = onOpenInEditor,
                )
                Spacer(Modifier.height(if (landscape) 2.dp else 8.dp))
            }
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 6.dp),
            ) {
                QuickAddEditorFields(
                    noteKind = noteKind,
                    title = title,
                    body = body,
                    checklistItems = checklistItems,
                    titleFocusRequester = titleFocusRequester,
                    pendingFocusItemId = pendingFocusItemId,
                    onPendingFocusConsumed = onPendingFocusConsumed,
                    onTitleChange = onTitleChange,
                    onBodyChange = onBodyChange,
                    onChecklistItemChange = onChecklistItemChange,
                    onAddItemAndFocus = onAddItemAndFocus,
                    onRemoveChecklistItem = onRemoveChecklistItem,
                )
                Spacer(Modifier.height(12.dp))
                QuickCaptureMetadataRow(
                    context = context,
                    reminders = reminders,
                    tags = tags,
                    importance = importance,
                    importanceMenuExpanded = importanceMenuExpanded,
                    onOpenReminderPicker = onOpenReminderPicker,
                    onClearReminders = onClearReminders,
                    onOpenTagPicker = onOpenTagPicker,
                    onImportanceMenuExpandedChange = onImportanceMenuExpandedChange,
                    onImportanceChange = onImportanceChange,
                )
            }
            if (!(landscape && imeVisible)) {
                QuickAddActionBar(
                    landscape = landscape,
                    isSaving = isSaving,
                    canSave = canSave,
                    onCancel = onDismissSmoothly,
                    onSave = onSave,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun QuickAddHeaderRow(
    noteKind: NoteKind,
    landscape: Boolean,
    isSaving: Boolean,
    onToggleNoteKind: () -> Unit,
    onOpenInEditor: () -> Unit,
) {
    val switchKindCd =
        stringResource(
            if (noteKind == NoteKind.LIST) {
                R.string.quick_add_switch_to_note_cd
            } else {
                R.string.quick_add_switch_to_list_cd
            },
        )
    val openInEditorCd = stringResource(R.string.share_capture_open_in_editor)

    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = if (landscape) 0.dp else 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RememberMaterialRoundedSymbol(
            name = if (noteKind == NoteKind.LIST) "checklist" else "description",
            size = if (landscape) 22.dp else 26.dp,
            tint = MaterialTheme.colorScheme.primary,
            weight = FontWeight.Medium,
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text =
                stringResource(
                    if (noteKind == NoteKind.LIST) R.string.widget_new_list else R.string.widget_new_note,
                ),
            style =
                if (landscape) {
                    MaterialTheme.typography.titleMedium
                } else {
                    MaterialTheme.typography.titleLargeEmphasized
                },
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        RememberIconButton(
            onClick = onToggleNoteKind,
            enabled = !isSaving,
            modifier = Modifier.semantics { contentDescription = switchKindCd },
        ) {
            RememberMaterialRoundedSymbol(
                name = if (noteKind == NoteKind.LIST) "description" else "checklist",
                size = 22.dp,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                weight = FontWeight.Medium,
            )
        }
        RememberIconButton(
            onClick = onOpenInEditor,
            enabled = !isSaving,
            modifier = Modifier.semantics { contentDescription = openInEditorCd },
        ) {
            RememberMaterialRoundedSymbol(
                name = "arrow_outward",
                size = 22.dp,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                weight = FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun QuickAddActionBar(
    landscape: Boolean,
    isSaving: Boolean,
    canSave: Boolean,
    onCancel: () -> Unit,
    onSave: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = if (landscape) 4.dp else 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RememberTextButton(
            onClick = onCancel,
            enabled = !isSaving,
        ) {
            Text(stringResource(R.string.common_cancel))
        }
        RememberButton(
            onClick = onSave,
            enabled = canSave,
        ) {
            Text(stringResource(R.string.common_save))
        }
    }
}

@Composable
private fun QuickAddEditorFields(
    noteKind: NoteKind,
    title: String,
    body: String,
    checklistItems: List<QuickAddChecklistItem>,
    titleFocusRequester: FocusRequester,
    pendingFocusItemId: Long?,
    onPendingFocusConsumed: () -> Unit,
    onTitleChange: (String) -> Unit,
    onBodyChange: (String) -> Unit,
    onChecklistItemChange: (Long, String) -> Unit,
    onAddItemAndFocus: () -> Unit,
    onRemoveChecklistItem: (Long) -> Unit,
) {
    val titleFieldState = rememberHoistedStringTextFieldState(title, onTitleChange)
    OutlinedTextField(
        state = titleFieldState,
        label = { Text(stringResource(R.string.common_title)) },
        inputTransformation = TitleNoNewlinesTransformation,
        modifier =
            Modifier
                .fillMaxWidth()
                .focusRequester(titleFocusRequester)
                .enterMovesFocusNext(),
        textStyle = MaterialTheme.typography.titleMedium,
        lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 1, maxHeightInLines = 2),
        shape = MaterialTheme.shapes.medium,
        keyboardOptions =
            KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
                imeAction = ImeAction.Next,
            ),
    )

    Spacer(Modifier.height(10.dp))

    when (noteKind) {
        NoteKind.NOTE -> {
            val bodyFieldState = rememberHoistedStringTextFieldState(body, onBodyChange)
            OutlinedTextField(
                state = bodyFieldState,
                placeholder = { Text(stringResource(R.string.edit_note_body_placeholder)) },
                modifier = Modifier.fillMaxWidth(),
                textStyle = MaterialTheme.typography.bodyMedium,
                lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 2, maxHeightInLines = 6),
                shape = MaterialTheme.shapes.medium,
                keyboardOptions =
                    KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                    ),
            )
        }
        NoteKind.LIST -> {
            QuickAddChecklistSection(
                items = checklistItems,
                pendingFocusItemId = pendingFocusItemId,
                onPendingFocusConsumed = onPendingFocusConsumed,
                onItemChange = onChecklistItemChange,
                onAddItemAndFocus = onAddItemAndFocus,
                onRemoveItem = onRemoveChecklistItem,
            )
        }
    }
}

@Composable
private fun QuickAddPickerSheets(
    reminderPickerOpen: Boolean,
    tagPickerOpen: Boolean,
    reminders: List<NoteReminder>,
    tags: List<String>,
    availableTags: List<String>,
    tagNoteCounts: Map<String, Int>,
    defaultNoteState: DefaultNotePreferencesState,
    reminderState: ReminderPreferencesState,
    onRemindersChange: (List<NoteReminder>) -> Unit,
    onTagsWithColorsChange: (List<String>, Map<String, String>) -> Unit,
    onEditExistingTag: (String, String, String?, Boolean) -> Unit,
    onDeleteExistingTag: (String) -> Unit,
    onDismissReminderPicker: () -> Unit,
    onDismissTagPicker: () -> Unit,
) {
    if (reminderPickerOpen) {
        ReminderPickerSheet(
            initialReminders = reminders,
            defaultReminderMinutesOfDay = defaultNoteState.defaultReminderMinutesOfDay,
            defaultRecurrence = defaultNoteState.defaultRecurrence,
            useDurationPresets = reminderState.snoozeType == SnoozeType.ABSOLUTE,
            onConfirm = { updated ->
                onRemindersChange(updated)
                onDismissReminderPicker()
            },
            onDismiss = onDismissReminderPicker,
        )
    }

    if (tagPickerOpen) {
        TagEditorSheet(
            initial = tags,
            availableTags = availableTags,
            tagNoteCounts = tagNoteCounts,
            onConfirm = { updatedTags, newColors ->
                onTagsWithColorsChange(updatedTags, newColors)
                onDismissTagPicker()
            },
            onEditExistingTag = onEditExistingTag,
            onDeleteExistingTag = onDeleteExistingTag,
            onDismiss = onDismissTagPicker,
        )
    }
}

@Composable
private fun QuickAddChecklistSection(
    items: List<QuickAddChecklistItem>,
    pendingFocusItemId: Long?,
    onPendingFocusConsumed: () -> Unit,
    onItemChange: (Long, String) -> Unit,
    onAddItemAndFocus: () -> Unit,
    onRemoveItem: (Long) -> Unit,
) {
    val removeItemCd = stringResource(R.string.quick_add_remove_item_cd)
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items.forEachIndexed { index, item ->
            key(item.id) {
                val itemFocusRequester = remember { FocusRequester() }
                val isLast = index == items.lastIndex
                LaunchedEffect(pendingFocusItemId) {
                    if (pendingFocusItemId == item.id) {
                        val _ = runCatching { itemFocusRequester.requestFocus() }
                        onPendingFocusConsumed()
                    }
                }
                val itemFieldState =
                    rememberHoistedStringTextFieldState(item.text) { updatedText ->
                        onItemChange(item.id, updatedText)
                    }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RememberMaterialRoundedSymbol(
                        name = "check_box_outline_blank",
                        size = 20.dp,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        weight = FontWeight.Medium,
                    )
                    Spacer(Modifier.width(8.dp))
                    OutlinedTextField(
                        state = itemFieldState,
                        placeholder = { Text(stringResource(R.string.quick_add_item_placeholder)) },
                        inputTransformation = TitleNoNewlinesTransformation,
                        modifier =
                            Modifier
                                .weight(1f)
                                .focusRequester(itemFocusRequester),
                        textStyle = MaterialTheme.typography.bodyMedium,
                        lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 1, maxHeightInLines = 3),
                        shape = MaterialTheme.shapes.medium,
                        keyboardOptions =
                            KeyboardOptions(
                                capitalization = KeyboardCapitalization.Sentences,
                                imeAction = ImeAction.Next,
                            ),
                        onKeyboardAction = { defaultAction ->
                            if (isLast) {
                                onAddItemAndFocus()
                            } else {
                                defaultAction()
                            }
                        },
                    )
                    if (items.size > 1 || item.text.isNotBlank()) {
                        RememberIconButton(
                            onClick = { onRemoveItem(item.id) },
                            modifier = Modifier.semantics { contentDescription = removeItemCd },
                        ) {
                            RememberMaterialRoundedSymbol(
                                name = "close",
                                size = 18.dp,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                weight = FontWeight.Medium,
                            )
                        }
                    }
                }
            }
        }
        RememberTextButton(onClick = onAddItemAndFocus) {
            RememberMaterialRoundedSymbol(
                name = "add",
                size = 18.dp,
                weight = FontWeight.Medium,
            )
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.edit_list_add_item))
        }
    }
}
