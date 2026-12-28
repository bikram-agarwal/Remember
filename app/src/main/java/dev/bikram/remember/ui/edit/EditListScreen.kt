package dev.bikram.remember.ui.edit

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import dev.bikram.remember.R
import dev.bikram.remember.data.ContentLimits
import dev.bikram.remember.data.NoteKind
import dev.bikram.remember.data.NoteReminder
import dev.bikram.remember.domain.checklist.EditableItem
import dev.bikram.remember.ui.common.NoteAdaptiveTheme
import dev.bikram.remember.ui.common.NotePageBackground
import dev.bikram.remember.ui.common.RememberMaterialRoundedSymbol
import dev.bikram.remember.ui.common.SuppressAppDropImportWhileEditing
import dev.bikram.remember.ui.common.rememberImageDerivedColorScheme
import dev.bikram.remember.ui.common.rememberImageDerivedColors
import dev.bikram.remember.ui.common.rememberNotificationsAllowed
import dev.bikram.remember.ui.components.NoteActionBottomBarContent
import dev.bikram.remember.ui.components.NoteShelfState
import dev.bikram.remember.ui.components.RememberIconButton
import dev.bikram.remember.ui.feedback.appClickable
import dev.bikram.remember.ui.modifiers.applyToFullBleedLayer
import dev.bikram.remember.ui.modifiers.rememberProgressiveBlurStyle
import dev.bikram.remember.ui.theme.LocalAdaptiveNoteThemes
import dev.bikram.remember.ui.theme.LocalLiquidGlass
import dev.bikram.remember.ui.theme.LocalLiquidGlassBackdrop
import dev.bikram.remember.ui.theme.LocalSnackbarHostState
import dev.bikram.remember.ui.theme.LocalUseGradient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import java.io.File

private enum class FocusField { TITLE, DETAILS }

private fun listShelfState(
    trashed: Boolean,
    archived: Boolean,
): NoteShelfState =
    when {
        trashed -> NoteShelfState.TRASHED
        archived -> NoteShelfState.ARCHIVED
        else -> NoteShelfState.ACTIVE
    }

private fun listEditorScrollProgress(
    firstVisibleItemIndex: Int,
    firstVisibleItemScrollOffset: Int,
    thresholdPx: Float,
): Float {
    if (firstVisibleItemIndex > 0) {
        return 1f
    }
    return (firstVisibleItemScrollOffset.toFloat() / thresholdPx).coerceIn(0f, 1f)
}

@Composable
private fun ListEditorBottomBarSlot(
    bottomBarVisible: Boolean,
    isEditMode: Boolean,
    imeVisible: Boolean,
    actionContent: @Composable () -> Unit,
) {
    EditorBottomBarSlot(
        isEditMode = false,
        actionBarVisible = bottomBarVisible && !isEditMode && !imeVisible,
        actionContent = actionContent,
    )
}

@Composable
private fun rememberListEditorBarVisibilityConnection(
    onVisibilityChange: (Boolean) -> Unit,
): NestedScrollConnection {
    return remember(onVisibilityChange) {
        object : NestedScrollConnection {
            override fun onPreScroll(
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                when {
                    available.y < -1f -> onVisibilityChange(false)
                    available.y > 1f && source == NestedScrollSource.UserInput -> onVisibilityChange(true)
                }
                return Offset.Zero
            }
        }
    }
}

@Composable
fun EditListRoute(
    appScope: CoroutineScope,
    noteId: Long?,
    forceEdit: Boolean = false,
    showNavigateBack: Boolean = true,
    allowInitialTitleFocus: Boolean = true,
    interceptBack: Boolean = true,
    initialSearchQuery: String? = null,
    onPersistedNoteIdChanged: (Long) -> Unit = {},
    onConvertedToNote: (Long) -> Unit = {},
    onBack: () -> Unit,
    onNavigateUp: () -> Unit = onBack,
) {
    val vm: EditListViewModel =
        hiltViewModel(
            creationCallback = { factory: EditListViewModel.Factory ->
                factory.create(initialNoteId = noteId)
            },
        )
    val loaded by vm.loaded.collectAsStateWithLifecycle()
    val missingNote by vm.missingNote.collectAsStateWithLifecycle()
    val hasPersistedRow by vm.hasPersistedRow.collectAsStateWithLifecycle()
    val currentNoteId by vm.currentNoteId.collectAsStateWithLifecycle()
    val activeTagSuggestions by vm.activeTagSuggestions.collectAsStateWithLifecycle()
    val tagNoteCounts by vm.tagNoteCounts.collectAsStateWithLifecycle()
    LaunchedEffect(currentNoteId) {
        currentNoteId?.let(onPersistedNoteIdChanged)
    }
    LaunchedEffect(missingNote) {
        if (missingNote) onBack()
    }
    // Report the persisted id before leaving: a save-and-back disposes pane hosts before
    // the currentNoteId LaunchedEffect gets a chance to run, so deliver it synchronously.
    val handleBack = {
        vm.currentNoteId.value?.let(onPersistedNoteIdChanged)
        onBack()
    }
    val handleNavigateUp = {
        vm.currentNoteId.value?.let(onPersistedNoteIdChanged)
        onNavigateUp()
    }

    // The list editor has no body-bridge equivalent of the note editor's ON_STOP/dispose
    // autosave, so add one here: pane hosts dispose this editor when another note is
    // selected, and without this hook those edits would be silently dropped.
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = LocalSnackbarHostState.current
    val changesSavedMsg = stringResource(R.string.changes_saved)
    val undoMsg = stringResource(R.string.common_undo)
    val untitledName = stringResource(R.string.edit_list_title_new)
    DisposableEffect(lifecycleOwner, vm, appScope) {
        fun saveNow() {
            appScope.launch {
                val undoAction = vm.saveIfNeeded(untitledName) ?: return@launch
                val result =
                    snackbarHostState.showSnackbar(
                        message = changesSavedMsg,
                        actionLabel = undoMsg,
                        withDismissAction = true,
                        duration = SnackbarDuration.Short,
                    )
                if (result == SnackbarResult.ActionPerformed) {
                    undoAction()
                }
            }
        }
        val observer =
            LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_STOP) {
                    saveNow()
                }
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            saveNow()
        }
    }

    EditorMorphContainer(noteId = noteId) {
        if (loaded && !missingNote) {
            EditListScreen(
                vm = vm,
                appScope = appScope,
                editorNoteKey = noteId ?: 0L,
                existing = noteId != null,
                persistedForToolbar = hasPersistedRow,
                activeTagSuggestions = activeTagSuggestions,
                tagNoteCounts = tagNoteCounts,
                forceEdit = forceEdit,
                showNavigateBack = showNavigateBack,
                allowInitialTitleFocus = allowInitialTitleFocus,
                interceptBack = interceptBack,
                initialSearchQuery = initialSearchQuery,
                onConvertedToNote = onConvertedToNote,
                onBack = handleBack,
                onNavigateUp = handleNavigateUp,
            )
        } else {
            LoadingIndicator(
                modifier =
                    Modifier
                        .align(Alignment.Center)
                        .size(48.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditListScreen(
    vm: EditListViewModel,
    appScope: CoroutineScope,
    editorNoteKey: Long = 0L,
    existing: Boolean,
    persistedForToolbar: Boolean,
    activeTagSuggestions: List<String>,
    tagNoteCounts: Map<String, Int>,
    forceEdit: Boolean = false,
    showNavigateBack: Boolean = true,
    allowInitialTitleFocus: Boolean = true,
    interceptBack: Boolean = true,
    initialSearchQuery: String? = null,
    onConvertedToNote: (Long) -> Unit = {},
    onBack: () -> Unit,
    onNavigateUp: () -> Unit = onBack,
) {
    val title by vm.title.collectAsStateWithLifecycle()
    val starred by vm.starred.collectAsStateWithLifecycle()
    val pinned by vm.pinned.collectAsStateWithLifecycle()
    val completed by vm.completed.collectAsStateWithLifecycle()
    val items by vm.items.collectAsStateWithLifecycle()
    val reminders by vm.reminders.collectAsStateWithLifecycle()
    val uncheckAllOnDone by vm.uncheckAllOnDone.collectAsStateWithLifecycle()
    val importance by vm.importance.collectAsStateWithLifecycle()
    val visibility by vm.visibility.collectAsStateWithLifecycle()
    val pictureUri by vm.pictureUri.collectAsStateWithLifecycle()
    val pictureRevision by vm.pictureRevision.collectAsStateWithLifecycle()
    val pictureHeroFraming by vm.pictureHeroFraming.collectAsStateWithLifecycle()
    val iconKey by vm.iconKey.collectAsStateWithLifecycle()
    val actions by vm.actions.collectAsStateWithLifecycle()
    val tags by vm.tags.collectAsStateWithLifecycle()
    val attachments by vm.attachments.collectAsStateWithLifecycle()
    val archived by vm.archived.collectAsStateWithLifecycle()
    val trashed by vm.trashed.collectAsStateWithLifecycle()
    val hasUnsavedChanges by vm.hasUnsavedChanges.collectAsStateWithLifecycle()
    val createdAt by vm.createdAt.collectAsStateWithLifecycle()
    val updatedAt by vm.updatedAt.collectAsStateWithLifecycle()

    var reminderPickerOpen by rememberSaveable { mutableStateOf(false) }
    var iconPickerOpen by rememberSaveable { mutableStateOf(false) }
    var actionsPickerOpen by rememberSaveable { mutableStateOf(false) }
    var tagsPickerOpen by rememberSaveable { mutableStateOf(false) }
    var attachmentsPickerOpen by rememberSaveable { mutableStateOf(false) }
    var notificationPermissionSheetOpen by rememberSaveable { mutableStateOf(false) }
    var deleteForeverConfirmOpen by rememberSaveable { mutableStateOf(false) }
    val notificationsAllowed = rememberNotificationsAllowed()

    var pendingHeroSession by remember { mutableStateOf<Pair<String, File?>?>(null) }
    val heroImagePicker =
        rememberHeroImagePickThenCopy { uriString, copiedFile ->
            pendingHeroSession = uriString to copiedFile
        }
    val launchAttachmentPicker = rememberAttachmentPicker(onAdd = vm::addAttachment)
    var pictureViewer by remember { mutableStateOf<Pair<String, Long>?>(null) }

    val titlePlaceholder = stringResource(R.string.common_title)
    val blurStyle =
        rememberProgressiveBlurStyle(
            bottomExtra = 0.dp,
            topExtra = 68.dp,
            topBlurProgressPower = 1.1f,
        )

    val shelfState = listShelfState(trashed = trashed, archived = archived)
    val readOnly = shelfState != NoteShelfState.ACTIVE

    var isEditMode by remember(existing, forceEdit) { mutableStateOf(!existing || forceEdit) }
    var pendingFocusItemId by remember { mutableStateOf<Long?>(null) }
    var pendingFocusField by remember { mutableStateOf(FocusField.TITLE) }
    var pendingTitleFocusOffset by remember { mutableStateOf<Int?>(null) }
    var pendingItemTitleFocusOffset by remember { mutableStateOf<Int?>(null) }
    var pendingItemDetailsFocusOffset by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(readOnly) {
        if (readOnly && isEditMode) isEditMode = false
    }
    SuppressAppDropImportWhileEditing(isEditMode = isEditMode, readOnly = readOnly)
    LaunchedEffect(isEditMode) {
        if (!isEditMode) {
            pendingTitleFocusOffset = null
            pendingItemTitleFocusOffset = null
            pendingItemDetailsFocusOffset = null
        }
    }

    val keyboardController = LocalSoftwareKeyboardController.current

    // Backstop for the IME teardown the editor actions already do on every explicit exit:
    // pane hosts dispose this editor without routing through those actions, and a text
    // field that still holds focus at that point strands an input connection in the
    // InputMethodManager. The next home-screen tap then gets consumed reviving it instead
    // of opening the note. Mirrors HomeScreen's observer.
    val focusManager = LocalFocusManager.current
    val editorLifecycleOwner = LocalLifecycleOwner.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val notificationActive by vm.notificationActive.collectAsStateWithLifecycle()
    LaunchedEffect(persistedForToolbar) {
        vm.refreshNotificationActive(context)
    }
    DisposableEffect(editorLifecycleOwner, focusManager, keyboardController, context) {
        val observer =
            LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_PAUSE) {
                    focusManager.clearFocus(force = true)
                    keyboardController?.hide()
                } else if (event == Lifecycle.Event.ON_RESUME) {
                    vm.refreshNotificationActive(context)
                }
            }
        editorLifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            editorLifecycleOwner.lifecycle.removeObserver(observer)
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
        }
    }

    val lazyListState = rememberLazyListState()
    var bottomBarVisible by remember { mutableStateOf(true) }

    // Force-show the bar whenever the list is scrolled to the very top. derivedStateOf is
    // cheaper than an observer because it only recomputes when the boolean transitions.
    val atTopOfContent by remember {
        derivedStateOf {
            lazyListState.firstVisibleItemIndex == 0 &&
                lazyListState.firstVisibleItemScrollOffset == 0
        }
    }
    LaunchedEffect(atTopOfContent) {
        if (atTopOfContent) bottomBarVisible = true
    }

    // The previous snapshotFlow-on-firstVisibleItem observer conflated "user dragged up"
    // with "overscroll spring releasing downward". Both looked like an upward index delta,
    // so the bar flashed back during the bounce. A NestedScrollConnection that filters the
    // SHOW direction on NestedScrollSource.UserInput means the spring-back phase never
    // re-reveals the bar, giving a clean M3E overscroll feel.
    val barVisibilityNestedScroll =
        rememberListEditorBarVisibilityConnection { visible ->
            bottomBarVisible = visible
        }

    val density = LocalDensity.current
    val imeVisible = WindowInsets.ime.getBottom(density) > 0
    val untitledName = stringResource(R.string.edit_list_title_new)
    val editorActions =
        rememberEditorActionHandlers(
            appScope = appScope,
            archived = archived,
            trashed = trashed,
            untitledName = untitledName,
            onBack = onBack,
            onNavigateUp = onNavigateUp,
            onNotificationPermissionRequired = { notificationPermissionSheetOpen = true },
            saveIfNeeded = vm::saveIfNeeded,
            archiveCurrent = vm::archiveCurrent,
            trashCurrent = vm::trashCurrent,
            unarchiveCurrent = vm::unarchiveCurrent,
            restoreFromTrashCurrent = vm::restoreFromTrashCurrent,
            deleteForeverCurrent = vm::deleteForeverCurrent,
            hasActiveNotification = vm::hasActiveNotification,
            dismissActiveNotification = vm::dismissActiveNotification,
            fireNotification = vm::fireNotification,
        )

    val topAlphaMultiplier by remember(lazyListState) {
        derivedStateOf {
            listEditorScrollProgress(
                firstVisibleItemIndex = lazyListState.firstVisibleItemIndex,
                firstVisibleItemScrollOffset = lazyListState.firstVisibleItemScrollOffset,
                thresholdPx = with(density) { 24.dp.toPx() },
            )
        }
    }

    val titleCollapseProgress by remember(lazyListState) {
        derivedStateOf {
            listEditorScrollProgress(
                firstVisibleItemIndex = lazyListState.firstVisibleItemIndex,
                firstVisibleItemScrollOffset = lazyListState.firstVisibleItemScrollOffset,
                thresholdPx = with(density) { 72.dp.toPx() },
            )
        }
    }

    val blurMod =
        blurStyle?.applyToFullBleedLayer(topAlphaMultiplier = topAlphaMultiplier)
            ?: Modifier

    // Save on back press. Pane hosts disable interception (except for pending new lists)
    // so system back is not swallowed; the route-level autosave covers persistence there.
    BackHandler(enabled = interceptBack, onBack = editorActions.saveAndBack)

    val (completedItems, activeItems) = items.partition { it.checked }
    val activeParents = activeItems.associateBy { it.localId }
    val checkedParents = completedItems.associateBy { it.localId }
    val activeEntries = remember(items) { buildActiveEntries(activeItems, activeParents, checkedParents) }
    val completedEntries = remember(items) { buildCompletedEntries(completedItems, activeParents, checkedParents) }

    var collapsedActiveParentIds by rememberSaveable { mutableStateOf(emptyList<Long>()) }
    var collapsedCompletedParentIds by rememberSaveable { mutableStateOf(emptyList<Long>()) }
    val collapsedActiveParentIdSet = collapsedActiveParentIds.toSet()
    val collapsedCompletedParentIdSet = collapsedCompletedParentIds.toSet()
    val parentIdsWithActiveChildren =
        remember(items) {
            items
                .filter { childItem -> !childItem.checked }
                .mapNotNull { childItem -> childItem.parentLocalId }
                .toSet()
        }
    val parentIdsWithCompletedChildren =
        remember(items) {
            items
                .filter { childItem -> childItem.checked }
                .mapNotNull { childItem -> childItem.parentLocalId }
                .toSet()
        }

    fun toggleActiveParentChildrenCollapsed(parentId: Long) {
        collapsedActiveParentIds =
            if (parentId in collapsedActiveParentIdSet) {
                collapsedActiveParentIds.filter { storedId -> storedId != parentId }
            } else {
                collapsedActiveParentIds + parentId
            }
    }

    fun toggleCompletedParentChildrenCollapsed(parentId: Long) {
        collapsedCompletedParentIds =
            if (parentId in collapsedCompletedParentIdSet) {
                collapsedCompletedParentIds.filter { storedId -> storedId != parentId }
            } else {
                collapsedCompletedParentIds + parentId
            }
    }

    fun expandActiveParentChildren(parentId: Long) {
        if (parentId in collapsedActiveParentIdSet) {
            collapsedActiveParentIds = collapsedActiveParentIds.filter { storedId -> storedId != parentId }
        }
    }

    fun expandCompletedParentChildren(parentId: Long) {
        if (parentId in collapsedCompletedParentIdSet) {
            collapsedCompletedParentIds = collapsedCompletedParentIds.filter { storedId -> storedId != parentId }
        }
    }

    val drag = remember { ChecklistDragState() }
    val draggingParentLocalId = drag.parentId
    val visibleActiveEntries =
        remember(activeEntries, collapsedActiveParentIdSet, draggingParentLocalId) {
            filterVisibleActiveEntries(activeEntries, collapsedActiveParentIdSet, draggingParentLocalId)
        }
    val visibleCompletedEntries =
        remember(completedEntries, collapsedCompletedParentIdSet, draggingParentLocalId) {
            filterVisibleCompletedEntries(completedEntries, collapsedCompletedParentIdSet, draggingParentLocalId)
        }

    val titleFocusRequesters = remember { mutableStateMapOf<Long, FocusRequester>() }
    val detailsFocusRequesters = remember { mutableStateMapOf<Long, FocusRequester>() }

    LaunchedEffect(pendingFocusItemId, isEditMode) {
        if (isEditMode && pendingFocusItemId != null) {
            delay(80)
            val requester =
                if (pendingFocusField == FocusField.DETAILS) {
                    detailsFocusRequesters[pendingFocusItemId]
                } else {
                    titleFocusRequesters[pendingFocusItemId]
                }
            requester?.requestFocus()
            pendingFocusItemId = null
        }
    }

    val saveAndExitEditMode: () -> Unit = {
        isEditMode = false
        editorActions.saveAndShowToast()
    }

    val adaptiveNoteThemes = LocalAdaptiveNoteThemes.current
    val imageDerivedColors =
        rememberImageDerivedColors(
            imageUri = if (adaptiveNoteThemes) pictureUri else null,
            cacheRevision = pictureRevision,
        )
    val imageResolution = rememberImageDerivedColorScheme(imageDerivedColors)
    var showChecked by rememberSaveable { mutableStateOf(true) }
    val uiScope = rememberCoroutineScope()
    val hasPersistedEditorRow = existing || persistedForToolbar
    val hasListBodyContent = items.any { it.text.isNotBlank() || it.details.isNotBlank() }
    val canImportMarkdown = !hasPersistedEditorRow && !hasListBodyContent && !readOnly
    val canExportMarkdown = hasListBodyContent
    val (importMarkdownLauncher, exportMarkdownLauncher) =
        rememberListMarkdownLaunchers(
            context = context,
            uiScope = uiScope,
            appScope = appScope,
            itemsProvider = { items },
            onImported = { importedItems, suggestedTitle ->
                vm.replaceItemsFromImport(importedItems)
                suggestedTitle?.let(vm::setTitle)
            },
        )

    val checklistSearchController =
        rememberChecklistSearchController(
            editorNoteKey = editorNoteKey,
            initialSearchQuery = initialSearchQuery,
            title = title,
            activeEntries = activeEntries,
            completedEntries = completedEntries,
            visibleActiveEntries = visibleActiveEntries,
            visibleCompletedEntries = visibleCompletedEntries,
            showChecked = showChecked,
            collapsedActiveParentIdSet = collapsedActiveParentIdSet,
            collapsedCompletedParentIdSet = collapsedCompletedParentIdSet,
            hasPictureHeader = pictureUri != null,
            hasShelfBanner = shelfState != NoteShelfState.ACTIVE,
            isEditMode = isEditMode,
            hasAddItemRow = isEditMode && !readOnly,
            lazyListState = lazyListState,
            onExpandCheckedSection = { showChecked = true },
            onExpandActiveParent = ::expandActiveParentChildren,
            onExpandCompletedParent = ::expandCompletedParentChildren,
        )
    val searchUiState = checklistSearchController.searchUiState
    val activeSearchHighlight = checklistSearchController.activeHighlight
    val checklistItemLimitMessage =
        stringResource(R.string.toast_checklist_item_count_limit_reached, ContentLimits.MAX_CHECKLIST_ITEMS)
    val handleAddItemAfter: (EditableItem, (Long) -> Unit) -> Unit = { item, expandParent ->
        val createdItemId = vm.addItemAfter(item.localId)
        if (createdItemId != null) {
            pendingFocusItemId = createdItemId
            item.parentLocalId?.let(expandParent)
            pendingFocusField = FocusField.TITLE
            isEditMode = true
        } else {
            Toast.makeText(context, checklistItemLimitMessage, Toast.LENGTH_SHORT).show()
        }
    }

    NoteAdaptiveTheme(imageResolution) {
        val liquidGlass = LocalLiquidGlass.current
        val backdropSurfaceColor =
            if (LocalUseGradient.current) {
                MaterialTheme.colorScheme.surface
            } else {
                MaterialTheme.colorScheme.background
            }
        val editorBarBackdrop =
            rememberLayerBackdrop {
                drawRect(backdropSurfaceColor)
                drawContent()
            }
        Box(Modifier.fillMaxSize()) {
            if (imageResolution != null) NotePageBackground(colorScheme = imageResolution.backgroundScheme)
            Scaffold(
                modifier =
                    Modifier
                        .nestedScroll(barVisibilityNestedScroll),
                containerColor = Color.Transparent,
                topBar = {
                    EditorTitleTopBar(
                        contentKind = NoteKind.LIST,
                        title = title,
                        titlePlaceholder = titlePlaceholder,
                        iconKey = iconKey,
                        existing = existing || persistedForToolbar,
                        isEditMode = isEditMode,
                        readOnly = readOnly,
                        hasUnsavedChanges = hasUnsavedChanges,
                        titleFocusOffset = pendingTitleFocusOffset,
                        onTitleChange = vm::setTitle,
                        onBack = editorActions.saveAndNavigateUp,
                        onTitleTappedInViewMode = { titleOffset ->
                            pendingTitleFocusOffset = titleOffset
                            isEditMode = true
                        },
                        onTitleFocusOffsetConsumed = {
                            pendingTitleFocusOffset = null
                        },
                        onTitleFocusChanged = { /* unused */ },
                        showNavigateBack = showNavigateBack,
                        allowInitialTitleFocus = allowInitialTitleFocus,
                        titleCollapseProgress = titleCollapseProgress,
                        onSave = saveAndExitEditMode,
                        onOpenIcon = { iconPickerOpen = true },
                        searchUiState = searchUiState,
                        overflowActions = {
                            EditListTopBarOverflowActions(
                                readOnly = readOnly,
                                canImportMarkdown = canImportMarkdown,
                                canExportMarkdown = canExportMarkdown,
                                title = title,
                                untitledName = untitledName,
                                onSearch = checklistSearchController.onOpenInNoteSearch,
                                onLaunchImportMarkdown = {
                                    importMarkdownLauncher.launch(
                                        arrayOf("text/markdown", "text/x-markdown", "text/plain", "*/*"),
                                    )
                                },
                                onLaunchExportMarkdown = { fileName -> exportMarkdownLauncher.launch(fileName) },
                                onConvertToNote = { untitledFallback ->
                                    uiScope.launch {
                                        val convertedId = vm.convertToNote(untitledFallback)
                                        if (convertedId != null) {
                                            onConvertedToNote(convertedId)
                                        }
                                    }
                                },
                            )
                        },
                    )
                },
                floatingActionButton = {
                    val displayedChecklistRowCount =
                        visibleActiveEntries.size + if (showChecked) visibleCompletedEntries.size else 0
                    CompositionLocalProvider(LocalLiquidGlassBackdrop provides editorBarBackdrop) {
                        EditListScrollJumpFab(
                            lazyListState = lazyListState,
                            displayedChecklistRowCount = displayedChecklistRowCount,
                            imeVisible = imeVisible,
                            uiScope = uiScope,
                        )
                    }
                },
                bottomBar = {
                    CompositionLocalProvider(LocalLiquidGlassBackdrop provides editorBarBackdrop) {
                        ListEditorBottomBarSlot(
                            bottomBarVisible = bottomBarVisible,
                            isEditMode = isEditMode,
                            imeVisible = imeVisible,
                            actionContent = {
                                NoteActionBottomBarContent(
                                    shelfState = shelfState,
                                    existing = persistedForToolbar,
                                    isEditMode = isEditMode,
                                    starred = starred,
                                    pinned = pinned,
                                    completed = completed,
                                    onToggleEdit = {
                                        if (!isEditMode) isEditMode = true else saveAndExitEditMode()
                                    },
                                    onToggleStar = { vm.toggleStar() },
                                    onTogglePin = {
                                        appScope.launch { vm.togglePinned() }
                                    },
                                    onToggleCompleted = {
                                        appScope.launch { vm.toggleCompleted() }
                                    },
                                    onArchive = editorActions.archiveAndBack,
                                    onNotification = editorActions.notifyOrRequestPermission,
                                    onPinNotification = editorActions.pinNotificationOrRequestPermission,
                                    onUnarchive = editorActions.unarchive,
                                    onTrash = editorActions.trashAndBack,
                                    onRestore = editorActions.restore,
                                    onDeleteForever = { deleteForeverConfirmOpen = true },
                                    showEditAction = false,
                                    notificationActive = notificationActive,
                                )
                            },
                        )
                    }
                },
            ) { padding ->
                val reorderState =
                    rememberEditListReorderState(
                        lazyListState = lazyListState,
                        visibleActiveEntries = visibleActiveEntries,
                        onReorder = vm::reorderWithin,
                    )

                androidx.compose.foundation.lazy.LazyColumn(
                    state = lazyListState,
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .then(if (liquidGlass) Modifier.layerBackdrop(editorBarBackdrop) else Modifier)
                            .then(blurMod)
                            .padding(horizontal = EditorContentBodyDefaults.HorizontalPadding)
                            .checklistDropSlot(lazyListState, drag.rowId),
                ) {
                    // Order: hero image -> shelf banner -> list items. The banner sits right above the
                    // list body so the "why is this read-only" hint is adjacent to the items it gates.
                    editorContentHeaderItems(
                        padding = padding,
                        shelfState = shelfState,
                        heroContent =
                            buildEditListHeroContent(
                                pictureUri = pictureUri,
                                pictureRevision = pictureRevision,
                                pictureHeroFraming = pictureHeroFraming,
                                viewerOpen = pictureViewer != null,
                                onOpenFull = { uri -> pictureViewer = uri to pictureRevision },
                            ),
                        bodyTopSpacing = 12.dp,
                    )

                    if (existing && !isEditMode && activeEntries.isEmpty() && completedEntries.isEmpty()) {
                        item(key = "empty_list_view_placeholder") {
                            Column(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .height(140.dp)
                                        .appClickable(
                                            enabled = !readOnly,
                                            onClick = {
                                                isEditMode = true
                                            },
                                        ),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.edit_list_empty_view_title),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = stringResource(R.string.edit_list_empty_view_hint),
                                    style =
                                        MaterialTheme.typography.bodyMedium.copy(
                                            fontStyle = FontStyle.Italic,
                                        ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                                )
                            }
                        }
                    }

                    items(
                        items = visibleActiveEntries,
                        key = { entry ->
                            when (entry) {
                                is ActiveEntry.Ghost -> "ghost-active-${entry.header.realParentLocalId}"
                                is ActiveEntry.Row -> entry.item.localId
                            }
                        },
                    ) { entry ->
                        when (entry) {
                            is ActiveEntry.Ghost ->
                                GhostParentHeaderRow(
                                    header = entry.header,
                                    isParentChecked = entry.header.parentChecked,
                                    // Active rows draw a drag-handle gutter while in edit mode; the ghost
                                    // has to mirror that so its checkbox lines up with the rows below.
                                    showDragHandleGutter = isEditMode,
                                    showCheckbox = !isEditMode,
                                    childrenExpanded = entry.header.realParentLocalId !in collapsedActiveParentIdSet,
                                    onToggleChildren = {
                                        toggleActiveParentChildrenCollapsed(entry.header.realParentLocalId)
                                    },
                                    modifier =
                                        Modifier.animateItem(
                                            placementSpec = checklistSlideSpec(),
                                        ),
                                )
                            is ActiveEntry.Row -> {
                                val item = entry.item
                                // The sliding goes in `animateItemModifier`, which the library applies to the rows that are
                                // NOT being dragged: putting it on `modifier` animated the dragged row's own slot too (it
                                // lagged behind the finger), while the library's default spring still moved the others.
                                ReorderableItem(
                                    state = reorderState,
                                    key = item.localId,
                                    animateItemModifier = Modifier.animateItem(placementSpec = checklistSlideSpec()),
                                ) { isDragging ->
                                    TrackChecklistDrag(drag, isDragging, item, onStart = vm::startDragging, onStop = vm::stopDragging)
                                    val titleFocusRequester = remember(item.localId) { FocusRequester() }
                                    val detailsFocusRequester = remember(item.localId) { FocusRequester() }
                                    DisposableEffect(item.localId, titleFocusRequester, detailsFocusRequester) {
                                        titleFocusRequesters[item.localId] = titleFocusRequester
                                        detailsFocusRequesters[item.localId] = detailsFocusRequester
                                        onDispose {
                                            if (titleFocusRequesters[item.localId] === titleFocusRequester) {
                                                titleFocusRequesters.remove(item.localId)
                                            }
                                            if (detailsFocusRequesters[item.localId] === detailsFocusRequester) {
                                                detailsFocusRequesters.remove(item.localId)
                                            }
                                        }
                                    }
                                    ChecklistRow(
                                        item = item,
                                        isEditMode = isEditMode && !readOnly,
                                        searchHighlight = activeSearchHighlight,
                                        focusRequester = titleFocusRequester,
                                        detailsFocusRequester = detailsFocusRequester,
                                        initialTitleSelection = if (pendingFocusItemId == item.localId) pendingItemTitleFocusOffset else null,
                                        initialDetailsSelection = if (pendingFocusItemId == item.localId) pendingItemDetailsFocusOffset else null,
                                        onTitleFocusOffsetConsumed = { pendingItemTitleFocusOffset = null },
                                        onDetailsFocusOffsetConsumed = { pendingItemDetailsFocusOffset = null },
                                        isDragging = isDragging,
                                        dragHandleModifier = if (readOnly) Modifier else Modifier.draggableHandle(),
                                        onTextChange = if (readOnly) ({ _ -> }) else ({ vm.updateItemText(item.localId, it) }),
                                        onDetailsChange = if (readOnly) ({ _ -> }) else ({ vm.updateItemDetails(item.localId, it) }),
                                        onToggle = if (readOnly) ({}) else ({ vm.toggleChecked(item.localId) }),
                                        onCheckAll = if (readOnly) null else ({ vm.checkAll() }),
                                        onUncheckAll = if (readOnly) null else ({ vm.uncheckAll() }),
                                        onRemove = if (readOnly) ({}) else ({ vm.removeItem(item.localId) }),
                                        onNext =
                                            if (readOnly) {
                                                ({})
                                            } else {
                                                ({ handleAddItemAfter(item, ::expandActiveParentChildren) })
                                            },
                                        onTextTap =
                                            if (readOnly) {
                                                null
                                            } else {
                                                { offset ->
                                                    pendingFocusItemId = item.localId
                                                    pendingFocusField = FocusField.TITLE
                                                    pendingItemTitleFocusOffset = offset
                                                    isEditMode = true
                                                }
                                            },
                                        onDetailsTap =
                                            if (readOnly) {
                                                null
                                            } else {
                                                { offset ->
                                                    pendingFocusItemId = item.localId
                                                    pendingFocusField = FocusField.DETAILS
                                                    pendingItemDetailsFocusOffset = offset
                                                    isEditMode = true
                                                }
                                            },
                                        onIndentChange =
                                            if (readOnly) {
                                                null
                                            } else {
                                                (
                                                    { deltaDepth ->
                                                        if (deltaDepth > 0) {
                                                            val activeUnchecked = items.filter { uncheckedItem -> !uncheckedItem.checked }
                                                            val itemIndex =
                                                                activeUnchecked.indexOfFirst { uncheckedItem ->
                                                                    uncheckedItem.localId == item.localId
                                                                }
                                                            val indentParent =
                                                                activeUnchecked
                                                                    .take(itemIndex)
                                                                    .lastOrNull { uncheckedItem -> uncheckedItem.depth == 0 }
                                                            vm.indent(item.localId)
                                                            indentParent?.localId?.let { parentId ->
                                                                expandActiveParentChildren(parentId)
                                                            }
                                                        } else if (deltaDepth < 0) {
                                                            vm.outdent(item.localId)
                                                        }
                                                    }
                                                )
                                            },
                                        hasChildren = item.localId in parentIdsWithActiveChildren,
                                        childrenExpanded = item.localId !in collapsedActiveParentIdSet,
                                        onToggleChildren =
                                            if (item.localId in parentIdsWithActiveChildren) {
                                                { toggleActiveParentChildrenCollapsed(item.localId) }
                                            } else {
                                                null
                                            },
                                    )
                                }
                            }
                        }
                    }

                    if (isEditMode && !readOnly) {
                        item(key = "add_item_btn") {
                            ChecklistAddItemRow(
                                itemCount = items.size,
                                onAddItem = {
                                    val createdItemId = vm.addItem()
                                    if (createdItemId != null) {
                                        pendingFocusItemId = createdItemId
                                        pendingFocusField = FocusField.TITLE
                                        isEditMode = true
                                    } else {
                                        Toast.makeText(context, checklistItemLimitMessage, Toast.LENGTH_SHORT).show()
                                    }
                                },
                                modifier =
                                    Modifier.animateItem(
                                        placementSpec = checklistSlideSpec(),
                                    ),
                            )
                        }
                    }

                    if (completedItems.isNotEmpty()) {
                        item(key = "checked_header") {
                            Spacer(Modifier.height(16.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .animateItem(
                                            placementSpec = checklistSlideSpec(),
                                        ).appClickable { showChecked = !showChecked }
                                        .padding(vertical = 8.dp),
                            ) {
                                Text(
                                    pluralStringResource(R.plurals.checked_items_count, completedItems.size, completedItems.size),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                )
                                RememberMaterialRoundedSymbol(
                                    name = if (showChecked) "expand_more" else "chevron_right",
                                    size = 24.dp,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    weight = FontWeight.Medium,
                                )
                            }
                        }

                        if (showChecked) {
                            items(
                                items = visibleCompletedEntries,
                                key = { entry ->
                                    when (entry) {
                                        is CompletedEntry.Ghost -> "ghost-${entry.header.realParentLocalId}"
                                        is CompletedEntry.Row -> entry.item.localId
                                    }
                                },
                            ) { entry ->
                                when (entry) {
                                    is CompletedEntry.Ghost ->
                                        GhostParentHeaderRow(
                                            header = entry.header,
                                            isParentChecked = entry.header.parentChecked,
                                            // Completed rows never render a drag handle, so the ghost in
                                            // the checked section never reserves a gutter either.
                                            showDragHandleGutter = false,
                                            showCheckbox = !isEditMode,
                                            childrenExpanded = entry.header.realParentLocalId !in collapsedCompletedParentIdSet,
                                            onToggleChildren = {
                                                toggleCompletedParentChildrenCollapsed(entry.header.realParentLocalId)
                                            },
                                            modifier =
                                                Modifier.animateItem(
                                                    placementSpec = checklistSlideSpec(),
                                                ),
                                        )
                                    is CompletedEntry.Row -> {
                                        val item = entry.item
                                        val titleFocusRequester = remember(item.localId) { FocusRequester() }
                                        val detailsFocusRequester = remember(item.localId) { FocusRequester() }
                                        DisposableEffect(item.localId, titleFocusRequester, detailsFocusRequester) {
                                            titleFocusRequesters[item.localId] = titleFocusRequester
                                            detailsFocusRequesters[item.localId] = detailsFocusRequester
                                            onDispose {
                                                if (titleFocusRequesters[item.localId] === titleFocusRequester) {
                                                    titleFocusRequesters.remove(item.localId)
                                                }
                                                if (detailsFocusRequesters[item.localId] === detailsFocusRequester) {
                                                    detailsFocusRequesters.remove(item.localId)
                                                }
                                            }
                                        }
                                        ChecklistRow(
                                            item = item,
                                            isEditMode = isEditMode && !readOnly,
                                            searchHighlight = activeSearchHighlight,
                                            focusRequester = titleFocusRequester,
                                            detailsFocusRequester = detailsFocusRequester,
                                            initialTitleSelection = if (pendingFocusItemId == item.localId) pendingItemTitleFocusOffset else null,
                                            initialDetailsSelection = if (pendingFocusItemId == item.localId) pendingItemDetailsFocusOffset else null,
                                            onTitleFocusOffsetConsumed = { pendingItemTitleFocusOffset = null },
                                            onDetailsFocusOffsetConsumed = { pendingItemDetailsFocusOffset = null },
                                            isDragging = false,
                                            dragHandleModifier = Modifier,
                                            showDragHandle = false,
                                            onTextChange = if (readOnly) ({ _ -> }) else ({ vm.updateItemText(item.localId, it) }),
                                            onDetailsChange = if (readOnly) ({ _ -> }) else ({ vm.updateItemDetails(item.localId, it) }),
                                            onToggle = if (readOnly) ({}) else ({ vm.toggleChecked(item.localId) }),
                                            onCheckAll = if (readOnly) null else ({ vm.checkAll() }),
                                            onUncheckAll = if (readOnly) null else ({ vm.uncheckAll() }),
                                            onRemove = if (readOnly) ({}) else ({ vm.removeItem(item.localId) }),
                                            onNext =
                                                if (readOnly) {
                                                    ({})
                                                } else {
                                                    ({ handleAddItemAfter(item, ::expandCompletedParentChildren) })
                                                },
                                            onTextTap =
                                                if (readOnly) {
                                                    null
                                                } else {
                                                    { offset ->
                                                        pendingFocusItemId = item.localId
                                                        pendingFocusField = FocusField.TITLE
                                                        pendingItemTitleFocusOffset = offset
                                                        isEditMode = true
                                                    }
                                                },
                                            onDetailsTap =
                                                if (readOnly) {
                                                    null
                                                } else {
                                                    { offset ->
                                                        pendingFocusItemId = item.localId
                                                        pendingFocusField = FocusField.DETAILS
                                                        pendingItemDetailsFocusOffset = offset
                                                        isEditMode = true
                                                    }
                                                },
                                            onIndentChange = null,
                                            hasChildren = item.localId in parentIdsWithCompletedChildren,
                                            childrenExpanded = item.localId !in collapsedCompletedParentIdSet,
                                            onToggleChildren =
                                                if (item.localId in parentIdsWithCompletedChildren) {
                                                    { toggleCompletedParentChildrenCollapsed(item.localId) }
                                                } else {
                                                    null
                                                },
                                            modifier =
                                                Modifier.animateItem(
                                                    placementSpec = checklistSlideSpec(),
                                                ),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    editorContentOptionsItem(padding = padding) {
                        Spacer(Modifier.height(20.dp))
                        EditorOptionsPanel(
                            reminders = reminders,
                            importance = importance,
                            visibility = visibility,
                            pictureUri = pictureUri,
                            actions = actions,
                            tags = tags,
                            attachments = attachments,
                            notificationsAllowed = notificationsAllowed,
                            completed = completed,
                            readOnly = readOnly,
                            starred = starred,
                            createdAt = createdAt,
                            updatedAt = updatedAt,
                            onOpenReminder = { reminderPickerOpen = true },
                            onImportanceChange = vm::setImportance,
                            onVisibilityChange = vm::setVisibility,
                            onOpenPicture = heroImagePicker.pickWithPhotoPicker,
                            onBrowsePictureWithApp = heroImagePicker.browseWithApp,
                            onOpenActions = { actionsPickerOpen = true },
                            onOpenTags = { tagsPickerOpen = true },
                            onOpenAttachmentsSheet = { attachmentsPickerOpen = true },
                            onPickAttachment = launchAttachmentPicker,
                        )
                    }
                }
            }

            EditorOptionSheets(
                contentKind = NoteKind.LIST,
                reminderPickerOpen = reminderPickerOpen,
                iconPickerOpen = iconPickerOpen,
                actionsPickerOpen = actionsPickerOpen,
                tagsPickerOpen = tagsPickerOpen,
                attachmentsPickerOpen = attachmentsPickerOpen,
                notificationPermissionSheetOpen = notificationPermissionSheetOpen,
                deleteForeverConfirmOpen = deleteForeverConfirmOpen,
                heroImagePicker = heroImagePicker,
                pendingHeroSession = pendingHeroSession,
                pictureViewer = pictureViewer,
                currentPictureHeroFraming = pictureHeroFraming,
                readOnly = readOnly,
                activeTagSuggestions = activeTagSuggestions,
                tagNoteCounts = tagNoteCounts,
                attachments = attachments,
                currentReminders = reminders,
                currentUncheckAllOnDone = uncheckAllOnDone,
                currentIconKey = iconKey,
                currentActions = actions,
                currentTags = tags,
                heroImageContentDescription = stringResource(R.string.viewer_cover_image_cd),
                onReminderChange = vm::setReminders,
                onUncheckAllOnDoneChange = vm::setUncheckAllOnDone,
                onIconKeyChange = vm::setIconKey,
                onActionsChange = vm::setActions,
                onTagsWithColorsChange = vm::saveTagsWithColors,
                onEditExistingTag = vm::editExistingTag,
                onDeleteExistingTag = vm::deleteExistingTag,
                onShowNotesForTag = { tagName ->
                    vm.requestShowNotesForTag(tagName)
                    tagsPickerOpen = false
                    editorActions.saveAndBack()
                },
                onAddAttachment = vm::addAttachment,
                onRemoveAttachment = vm::removeAttachment,
                onHeroCommitted = vm::setHeroWithFraming,
                onPictureChange = vm::setPictureUri,
                onDeleteForever = editorActions.deleteForeverAndBack,
                onDismissReminder = { reminderPickerOpen = false },
                onDismissIcon = { iconPickerOpen = false },
                onDismissActions = { actionsPickerOpen = false },
                onDismissTags = { tagsPickerOpen = false },
                onDismissAttachments = { attachmentsPickerOpen = false },
                onDismissNotificationPermission = { notificationPermissionSheetOpen = false },
                onDismissPendingHero = { pendingHeroSession = null },
                onDismissDeleteForever = { deleteForeverConfirmOpen = false },
                onDismissPictureViewer = { pictureViewer = null },
            )
        }
    }
}

private data class ChecklistSearchController(
    val searchUiState: EditorSearchBarUiState?,
    val activeHighlight: TextSearchHighlight?,
    val onOpenInNoteSearch: () -> Unit,
)

@Composable
private fun rememberChecklistSearchController(
    editorNoteKey: Long,
    initialSearchQuery: String?,
    title: String,
    activeEntries: List<ActiveEntry>,
    completedEntries: List<CompletedEntry>,
    visibleActiveEntries: List<ActiveEntry>,
    visibleCompletedEntries: List<CompletedEntry>,
    showChecked: Boolean,
    collapsedActiveParentIdSet: Set<Long>,
    collapsedCompletedParentIdSet: Set<Long>,
    hasPictureHeader: Boolean,
    hasShelfBanner: Boolean,
    isEditMode: Boolean,
    hasAddItemRow: Boolean,
    lazyListState: androidx.compose.foundation.lazy.LazyListState,
    onExpandCheckedSection: () -> Unit,
    onExpandActiveParent: (Long) -> Unit,
    onExpandCompletedParent: (Long) -> Unit,
): ChecklistSearchController {
    val highlightColors = rememberSearchHighlightColors()
    val trimmedInitialQuery = remember(initialSearchQuery) { initialSearchQuery?.trim().orEmpty() }
    var searchBarMode by remember(editorNoteKey, trimmedInitialQuery) { mutableStateOf(SearchBarMode.NONE) }
    var searchQuery by remember(editorNoteKey, trimmedInitialQuery) { mutableStateOf("") }
    var searchActiveMatchIndex by remember(editorNoteKey, trimmedInitialQuery) { mutableIntStateOf(0) }
    var initialGlobalSearchDismissed by remember(editorNoteKey, trimmedInitialQuery) { mutableStateOf(false) }
    val searchFallbackToWordTokens = searchBarMode == SearchBarMode.GLOBAL_SEARCH
    val orderedSearchItems =
        remember(activeEntries, completedEntries) {
            buildList {
                activeEntries.forEach { entry ->
                    if (entry is ActiveEntry.Row) add(entry.item)
                }
                completedEntries.forEach { entry ->
                    if (entry is CompletedEntry.Row) add(entry.item)
                }
            }
        }
    LaunchedEffect(isEditMode) {
        if (isEditMode && searchBarMode == SearchBarMode.GLOBAL_SEARCH) {
            initialGlobalSearchDismissed = true
            searchBarMode = SearchBarMode.NONE
            searchQuery = ""
            searchActiveMatchIndex = 0
        }
    }
    LaunchedEffect(editorNoteKey, trimmedInitialQuery, title, orderedSearchItems, isEditMode) {
        if (trimmedInitialQuery.isNotEmpty() && searchBarMode == SearchBarMode.NONE && !initialGlobalSearchDismissed && !isEditMode) {
            val initialResult =
                searchMatchesInChecklist(
                    title = title,
                    orderedItems = orderedSearchItems,
                    query = trimmedInitialQuery,
                    fallbackToWordTokens = true,
                )
            if (initialResult.matches.isNotEmpty()) {
                searchQuery = trimmedInitialQuery
                searchBarMode = SearchBarMode.GLOBAL_SEARCH
                searchActiveMatchIndex = 0
            }
        }
    }
    val searchResult =
        remember(searchBarMode, searchQuery, searchFallbackToWordTokens, title, orderedSearchItems) {
            if (searchBarMode == SearchBarMode.NONE || searchQuery.isBlank()) {
                SearchMatchResult(emptyList(), usedWordTokenFallback = false)
            } else {
                searchMatchesInChecklist(
                    title = title,
                    orderedItems = orderedSearchItems,
                    query = searchQuery,
                    fallbackToWordTokens = searchFallbackToWordTokens,
                )
            }
        }
    val searchMatches = searchResult.matches
    val clampedSearchActiveIndex =
        if (searchMatches.isEmpty()) 0 else searchActiveMatchIndex.coerceIn(0, searchMatches.lastIndex)
    val activeSearchMatch = searchMatches.getOrNull(clampedSearchActiveIndex)
    val activeSearchHighlight =
        if (searchBarMode != SearchBarMode.NONE && searchQuery.isNotBlank()) {
            TextSearchHighlight(
                query = searchQuery,
                fallbackToWordTokens = searchResult.usedWordTokenFallback,
                activeMatch = activeSearchMatch,
                colors = highlightColors,
            )
        } else {
            null
        }
    val density = LocalDensity.current
    val checklistTopClearancePx = with(density) { 132.dp.roundToPx() }
    val checklistImeBottomPx = if (activeSearchMatch != null) WindowInsets.ime.getBottom(density) else 0
    val checklistBottomClearancePx =
        maxOf(
            with(density) { 148.dp.roundToPx() },
            checklistImeBottomPx + with(density) { 48.dp.roundToPx() },
        )
    LaunchedEffect(activeSearchMatch, visibleActiveEntries, visibleCompletedEntries, showChecked) {
        val match = activeSearchMatch ?: return@LaunchedEffect
        scrollToChecklistSearchMatch(
            match = match,
            orderedSearchItems = orderedSearchItems,
            visibleActiveEntries = visibleActiveEntries,
            visibleCompletedEntries = visibleCompletedEntries,
            showChecked = showChecked,
            collapsedActiveParentIdSet = collapsedActiveParentIdSet,
            collapsedCompletedParentIdSet = collapsedCompletedParentIdSet,
            hasPictureHeader = hasPictureHeader,
            hasShelfBanner = hasShelfBanner,
            hasAddItemRow = hasAddItemRow,
            topClearancePx = checklistTopClearancePx,
            bottomClearancePx = checklistBottomClearancePx,
            lazyListState = lazyListState,
            onExpandCheckedSection = onExpandCheckedSection,
            onExpandActiveParent = onExpandActiveParent,
            onExpandCompletedParent = onExpandCompletedParent,
        )
    }
    val searchUiState =
        if (searchBarMode != SearchBarMode.NONE) {
            EditorSearchBarUiState(
                mode = searchBarMode,
                query = searchQuery,
                activeMatchIndex = clampedSearchActiveIndex,
                totalMatches = searchMatches.size,
                highlight = activeSearchHighlight,
                onQueryChange = { updated ->
                    searchQuery = updated
                    searchActiveMatchIndex = 0
                },
                onPrevious = {
                    searchActiveMatchIndex = previousMatchIndex(clampedSearchActiveIndex, searchMatches.size)
                },
                onNext = {
                    searchActiveMatchIndex = nextMatchIndex(clampedSearchActiveIndex, searchMatches.size)
                },
                onClose = {
                    initialGlobalSearchDismissed = true
                    searchBarMode = SearchBarMode.NONE
                    searchQuery = ""
                    searchActiveMatchIndex = 0
                },
            )
        } else {
            null
        }
    return ChecklistSearchController(
        searchUiState = searchUiState,
        activeHighlight = activeSearchHighlight,
        onOpenInNoteSearch = {
            searchBarMode = SearchBarMode.IN_NOTE
            searchActiveMatchIndex = 0
        },
    )
}

private suspend fun scrollToChecklistSearchMatch(
    match: SearchMatch,
    orderedSearchItems: List<EditableItem>,
    visibleActiveEntries: List<ActiveEntry>,
    visibleCompletedEntries: List<CompletedEntry>,
    showChecked: Boolean,
    collapsedActiveParentIdSet: Set<Long>,
    collapsedCompletedParentIdSet: Set<Long>,
    hasPictureHeader: Boolean,
    hasShelfBanner: Boolean,
    hasAddItemRow: Boolean,
    topClearancePx: Int,
    bottomClearancePx: Int,
    lazyListState: androidx.compose.foundation.lazy.LazyListState,
    onExpandCheckedSection: () -> Unit,
    onExpandActiveParent: (Long) -> Unit,
    onExpandCompletedParent: (Long) -> Unit,
) {
    val targetItemId =
        when (val target = match.target) {
            SearchMatchTarget.Title -> {
                lazyListState.animateScrollToItem(0)
                return
            }
            is SearchMatchTarget.ChecklistItemTitle -> target.itemLocalId
            is SearchMatchTarget.ChecklistItemDetails -> target.itemLocalId
            is SearchMatchTarget.NoteBody -> return
        }
    val matchedItem = orderedSearchItems.firstOrNull { it.localId == targetItemId } ?: return
    if (matchedItem.checked && !showChecked) {
        onExpandCheckedSection()
        return
    }
    val parentId = matchedItem.parentLocalId
    if (parentId != null) {
        if (matchedItem.checked && parentId in collapsedCompletedParentIdSet) {
            onExpandCompletedParent(parentId)
            return
        } else if (!matchedItem.checked && parentId in collapsedActiveParentIdSet) {
            onExpandActiveParent(parentId)
            return
        }
    }
    val layoutInfo = lazyListState.layoutInfo
    val viewportHeight = (layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset).coerceAtLeast(0)
    val maxQuarterClearance = if (viewportHeight > 0) viewportHeight / 4 else topClearancePx
    val effectiveTopClearance = minOf(topClearancePx, maxQuarterClearance)
    val effectiveBottomClearance = minOf(bottomClearancePx, maxQuarterClearance)
    val visibleItemInfo =
        layoutInfo.visibleItemsInfo
            .firstOrNull { info -> info.key == targetItemId }
    if (visibleItemInfo != null) {
        val safeBottom = (layoutInfo.viewportEndOffset - effectiveBottomClearance).coerceAtLeast(effectiveTopClearance)
        val itemBottom = visibleItemInfo.offset + visibleItemInfo.size
        val scrollDelta =
            when {
                visibleItemInfo.offset < effectiveTopClearance -> (visibleItemInfo.offset - effectiveTopClearance).toFloat()
                itemBottom > safeBottom -> (itemBottom - safeBottom).toFloat()
                else -> 0f
            }
        if (scrollDelta != 0f) {
            lazyListState.animateScrollBy(scrollDelta)
        }
        return
    }
    val targetIndex =
        computeChecklistItemLazyIndex(
            targetItemId = targetItemId,
            visibleActiveEntries = visibleActiveEntries,
            visibleCompletedEntries = visibleCompletedEntries,
            hasPictureHeader = hasPictureHeader,
            hasShelfBanner = hasShelfBanner,
            hasAddItemRow = hasAddItemRow,
        )
    lazyListState.animateScrollToItem(targetIndex, scrollOffset = -effectiveTopClearance)
}

private fun computeChecklistItemLazyIndex(
    targetItemId: Long,
    visibleActiveEntries: List<ActiveEntry>,
    visibleCompletedEntries: List<CompletedEntry>,
    hasPictureHeader: Boolean,
    hasShelfBanner: Boolean,
    hasAddItemRow: Boolean,
): Int {
    val activePos =
        visibleActiveEntries.indexOfFirst { entry ->
            entry is ActiveEntry.Row && entry.item.localId == targetItemId
        }
    val headerOffset = (if (hasPictureHeader) 1 else 0) + (if (hasShelfBanner) 1 else 0) + 1
    if (activePos >= 0) return (headerOffset + activePos).coerceAtLeast(0)
    val completedPos =
        visibleCompletedEntries.indexOfFirst { entry ->
            entry is CompletedEntry.Row && entry.item.localId == targetItemId
        }
    if (completedPos >= 0) {
        val addItemOffset = if (hasAddItemRow) 1 else 0
        return (headerOffset + visibleActiveEntries.size + addItemOffset + 1 + completedPos).coerceAtLeast(0)
    }
    return 0
}

@Composable
private fun EditListTopBarOverflowActions(
    readOnly: Boolean,
    canImportMarkdown: Boolean,
    canExportMarkdown: Boolean,
    title: String,
    untitledName: String,
    onSearch: () -> Unit,
    onLaunchImportMarkdown: () -> Unit,
    onLaunchExportMarkdown: (String) -> Unit,
    onConvertToNote: (String) -> Unit,
) {
    val canConvertToNote = !readOnly
    val untitledFallback = stringResource(R.string.edit_list_title_new)
    EditorMarkdownOverflowMenu(
        canImportMarkdown = canImportMarkdown,
        canExportMarkdown = canExportMarkdown,
        onImportMarkdown = onLaunchImportMarkdown,
        onExportMarkdown = {
            onLaunchExportMarkdown(buildMarkdownExportFileName(title, untitledName))
        },
        onSearch = onSearch,
        convertActionLabel =
            if (canConvertToNote) {
                stringResource(R.string.note_menu_convert_to_note)
            } else {
                null
            },
        convertActionIconName = "description",
        onConvert =
            if (canConvertToNote) {
                { onConvertToNote(untitledFallback) }
            } else {
                null
            },
    )
}

@Composable
private fun rememberListMarkdownLaunchers(
    context: android.content.Context,
    uiScope: kotlinx.coroutines.CoroutineScope,
    appScope: kotlinx.coroutines.CoroutineScope,
    itemsProvider: () -> List<EditableItem>,
    onImported: (List<EditableItem>, String?) -> Unit,
): Pair<
    androidx.activity.result.ActivityResultLauncher<Array<String>>,
    androidx.activity.result.ActivityResultLauncher<String>,
> {
    val importMarkdownLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenDocument(),
        ) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            uiScope.launch {
                when (val result = importMarkdownFromUri(context, uri)) {
                    is NoteMarkdownImportResult.Success -> {
                        val importedItems = markdownToChecklistItems(result.markdown)
                        if (importedItems.isEmpty()) {
                            Toast
                                .makeText(
                                    context,
                                    context.getString(R.string.toast_import_md_empty),
                                    Toast.LENGTH_SHORT,
                                ).show()
                        } else {
                            onImported(importedItems, result.suggestedTitle)
                            Toast
                                .makeText(
                                    context,
                                    context.getString(R.string.toast_import_md_success),
                                    Toast.LENGTH_SHORT,
                                ).show()
                        }
                    }
                    NoteMarkdownImportResult.TooLarge -> {
                        Toast
                            .makeText(
                                context,
                                context.getString(R.string.toast_import_md_too_large, MAX_NOTE_MARKDOWN_KB),
                                Toast.LENGTH_SHORT,
                            ).show()
                    }
                    NoteMarkdownImportResult.TooLong -> {
                        Toast
                            .makeText(
                                context,
                                context.getString(R.string.toast_import_md_too_long, ContentLimits.MAX_NOTE_BODY_CHARS),
                                Toast.LENGTH_SHORT,
                            ).show()
                    }
                    NoteMarkdownImportResult.Empty -> {
                        Toast
                            .makeText(
                                context,
                                context.getString(R.string.toast_import_md_empty),
                                Toast.LENGTH_SHORT,
                            ).show()
                    }
                    NoteMarkdownImportResult.Failed -> {
                        Toast
                            .makeText(
                                context,
                                context.getString(R.string.toast_import_md_failed),
                                Toast.LENGTH_SHORT,
                            ).show()
                    }
                }
            }
        }
    val exportMarkdownLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.CreateDocument("text/markdown"),
        ) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            val contentToExport = checklistToMarkdown(itemsProvider())
            appScope.launch {
                val exported = exportMarkdownToUri(context, uri, contentToExport)
                val messageRes =
                    if (exported) {
                        R.string.toast_export_md_success
                    } else {
                        R.string.toast_export_failed
                    }
                Toast.makeText(context, context.getString(messageRes), Toast.LENGTH_SHORT).show()
            }
        }
    return importMarkdownLauncher to exportMarkdownLauncher
}

@Composable
private fun rememberEditListReorderState(
    lazyListState: androidx.compose.foundation.lazy.LazyListState,
    visibleActiveEntries: List<ActiveEntry>,
    onReorder: (List<Long>, Int, Int) -> Unit,
) = rememberReorderableLazyListState(lazyListState) { from, to ->
    val activeIds = visibleActiveEntries.filterIsInstance<ActiveEntry.Row>().map { it.item.localId }
    val fromId = from.key as? Long ?: return@rememberReorderableLazyListState
    val toId = to.key as? Long ?: return@rememberReorderableLazyListState
    val fromIdx = activeIds.indexOf(fromId)
    val toIdx = activeIds.indexOf(toId)
    if (fromIdx >= 0 && toIdx >= 0) onReorder(activeIds, fromIdx, toIdx)
}

private fun buildEditListHeroContent(
    pictureUri: String?,
    pictureRevision: Long,
    pictureHeroFraming: String?,
    viewerOpen: Boolean,
    onOpenFull: (String) -> Unit,
): (@Composable () -> Unit)? =
    pictureUri?.let { uri ->
        {
            EditorContentPictureHero(
                uri = uri,
                pictureRevision = pictureRevision,
                pictureHeroFraming = pictureHeroFraming,
                viewerOpen = viewerOpen,
                onOpenFull = { onOpenFull(uri) },
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(220.dp),
            )
        }
    }

private class ChecklistScrollJumpMetrics(
    var averageRowHeightPx: Float,
    var topChromeHeightPx: Int = 0,
    var optionsHeightPx: Int = 0,
)

@Composable
private fun EditListScrollJumpFab(
    lazyListState: androidx.compose.foundation.lazy.LazyListState,
    displayedChecklistRowCount: Int,
    imeVisible: Boolean,
    uiScope: CoroutineScope,
) {
    val density = LocalDensity.current
    val scrollJumpThresholdPx = with(density) { 480.dp.toPx() }
    val defaultChecklistRowHeightPx = with(density) { 52.dp.toPx() }
    val defaultNonHeroChromeHeightPx = with(density) { 520.dp.toPx() }
    val metrics =
        remember(defaultChecklistRowHeightPx) {
            ChecklistScrollJumpMetrics(averageRowHeightPx = defaultChecklistRowHeightPx)
        }

    val showScrollJumpControls by remember(
        lazyListState,
        displayedChecklistRowCount,
        scrollJumpThresholdPx,
        metrics,
    ) {
        derivedStateOf {
            if (displayedChecklistRowCount <= 0 ||
                (!lazyListState.canScrollBackward && !lazyListState.canScrollForward)
            ) {
                return@derivedStateOf false
            }
            val layoutInfo = lazyListState.layoutInfo
            val viewportHeightPx = (layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset).coerceAtLeast(0)
            var visibleChecklistRowCount = 0
            var visibleChecklistHeightSum = 0
            layoutInfo.visibleItemsInfo.forEach { visibleItem ->
                when (val itemKey = visibleItem.key) {
                    "top_padding" -> metrics.topChromeHeightPx = visibleItem.size
                    "options_panel" -> metrics.optionsHeightPx = visibleItem.size
                    is Long -> {
                        visibleChecklistRowCount++
                        visibleChecklistHeightSum += visibleItem.size
                    }
                    is String -> {
                        if (itemKey.startsWith("ghost-")) {
                            visibleChecklistRowCount++
                            visibleChecklistHeightSum += visibleItem.size
                        }
                    }
                }
            }
            val averageRowHeightPx =
                if (visibleChecklistRowCount > 0) {
                    (visibleChecklistHeightSum.toFloat() / visibleChecklistRowCount).also { measuredAverage ->
                        metrics.averageRowHeightPx = measuredAverage
                    }
                } else {
                    metrics.averageRowHeightPx
                }
            val estimatedChecklistHeightPx = displayedChecklistRowCount * averageRowHeightPx
            val nonHeroChromeHeightPx =
                if (metrics.topChromeHeightPx > 0 && metrics.optionsHeightPx > 0) {
                    (metrics.topChromeHeightPx + metrics.optionsHeightPx).toFloat()
                } else {
                    defaultNonHeroChromeHeightPx
                }
            // Exclude the cover image height so a small checklist with a tall hero image
            // never triggers jump-to-top/bottom controls.
            val estimatedNonHeroOverflowPx =
                (nonHeroChromeHeightPx + estimatedChecklistHeightPx - viewportHeightPx).coerceAtLeast(0f)
            estimatedChecklistHeightPx >= scrollJumpThresholdPx &&
                estimatedNonHeroOverflowPx >= scrollJumpThresholdPx
        }
    }
    val canScrollToTop by remember(lazyListState) {
        derivedStateOf { lazyListState.canScrollBackward }
    }
    val canScrollToBottom by remember(lazyListState) {
        derivedStateOf { lazyListState.canScrollForward }
    }
    EditorScrollJumpToolbar(
        visible = showScrollJumpControls && !imeVisible,
        canScrollToTop = canScrollToTop,
        canScrollToBottom = canScrollToBottom,
        onScrollToTop = {
            uiScope.launch {
                lazyListState.animateScrollToItem(0)
            }
        },
        onScrollToBottom = {
            uiScope.launch {
                val lastIndex = (lazyListState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)
                lazyListState.animateScrollToItem(lastIndex)
            }
        },
    )
}

@Composable
private fun ChecklistAddItemRow(
    itemCount: Int,
    onAddItem: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val atItemLimit = itemCount >= ContentLimits.MAX_CHECKLIST_ITEMS
    val showItemCounter =
        itemCount >=
            (ContentLimits.MAX_CHECKLIST_ITEMS * ContentLimits.COUNTER_REVEAL_THRESHOLD_FRACTION).toInt()
    val addItemTint =
        if (atItemLimit) {
            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
        } else {
            MaterialTheme.colorScheme.primary
        }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            modifier
                .fillMaxWidth()
                .appClickable(onClick = onAddItem)
                .padding(vertical = 14.dp),
    ) {
        RememberMaterialRoundedSymbol(
            name = "add",
            size = 24.dp,
            tint = addItemTint,
            weight = FontWeight.Medium,
        )
        Spacer(Modifier.width(12.dp))
        Text(
            stringResource(R.string.edit_list_add_item),
            style = MaterialTheme.typography.bodyLarge,
            color = addItemTint,
            modifier = Modifier.weight(1f),
        )
        if (showItemCounter) {
            Text(
                text =
                    stringResource(
                        R.string.edit_list_items_count_counter,
                        itemCount,
                        ContentLimits.MAX_CHECKLIST_ITEMS,
                    ),
                style = MaterialTheme.typography.labelSmall,
                color =
                    if (atItemLimit) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
            )
        }
    }
}
