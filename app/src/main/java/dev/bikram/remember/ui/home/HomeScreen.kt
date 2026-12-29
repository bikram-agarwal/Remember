package dev.bikram.remember.ui.home

import android.annotation.SuppressLint
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridScope
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyant.backdrop.backdrops.layerBackdrop
import dev.bikram.remember.R
import dev.bikram.remember.data.InteractionPrefs
import dev.bikram.remember.data.InteractionState
import dev.bikram.remember.data.NoteKind
import dev.bikram.remember.data.NoteLayoutMode
import dev.bikram.remember.data.NoteSwipeAction
import dev.bikram.remember.data.NoteWithItems
import dev.bikram.remember.data.NotesFilter
import dev.bikram.remember.data.ViewOptions
import dev.bikram.remember.data.normalizeTagName
import dev.bikram.remember.ui.common.bulkActionSnackbarMessage
import dev.bikram.remember.ui.common.noteMosaicColumnCount
import dev.bikram.remember.ui.common.rememberNotificationsAllowed
import dev.bikram.remember.ui.components.DeleteTagConfirmDialog
import dev.bikram.remember.ui.components.NoteCard
import dev.bikram.remember.ui.components.NoteCardUiModel
import dev.bikram.remember.ui.components.RememberTextButton
import dev.bikram.remember.ui.components.SelectionActionItem
import dev.bikram.remember.ui.components.SelectionChromeState
import dev.bikram.remember.ui.components.SelectionTopBarControls
import dev.bikram.remember.ui.components.SwipeableRememberNoteCard
import dev.bikram.remember.ui.components.toNoteCardUiModel
import dev.bikram.remember.ui.edit.BULK_EXPORT_ZIP_FILE_NAME
import dev.bikram.remember.ui.edit.NoteExportFormat
import dev.bikram.remember.ui.edit.NoteExportFormatSheet
import dev.bikram.remember.ui.edit.NoteExportProgressDialog
import dev.bikram.remember.ui.edit.NoteExportProgressState
import dev.bikram.remember.ui.edit.NoteIcon
import dev.bikram.remember.ui.edit.exportNotesAsZip
import dev.bikram.remember.ui.modifiers.PillBottomBarHeight
import dev.bikram.remember.ui.modifiers.PillBottomScrimExtra
import dev.bikram.remember.ui.modifiers.applyToScrollableList
import dev.bikram.remember.ui.modifiers.rememberContentOverflowScrollEnabled
import dev.bikram.remember.ui.modifiers.rememberProgressiveBlurStyle
import dev.bikram.remember.ui.nav.LocalNavAnimatedVisibilityScope
import dev.bikram.remember.ui.nav.LocalSharedTransitionScope
import dev.bikram.remember.ui.theme.LocalLiquidGlass
import dev.bikram.remember.ui.theme.LocalLiquidGlassBackdrop
import dev.bikram.remember.ui.theme.LocalSnackbarHostState
import dev.bikram.remember.ui.theme.reducedMotionAwareSpec
import dev.bikram.remember.ui.theme.rememberScreenLiquidGlassBackdrop
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.launch

private object HomeScreenSessionState {
    var archiveSectionExpanded: Boolean = false
    var trashSectionExpanded: Boolean = false
    var listFirstVisibleItemIndex: Int = 0
    var listFirstVisibleItemScrollOffset: Int = 0
    var initialListLiftApplied: Boolean = false
}

@Composable
private fun PendingNewNoteCard(
    kind: NoteKind,
    modifier: Modifier = Modifier,
) {
    val model =
        remember(kind) {
            NoteCardUiModel(
                id = -1L,
                kind = kind,
                title = "",
                body = "",
                starred = false,
                pinned = false,
                completed = false,
                icon =
                    when (kind) {
                        NoteKind.NOTE -> NoteIcon.NotePlaceholder
                        NoteKind.LIST -> NoteIcon.ListPlaceholder
                    },
                pictureUri = null,
                pictureHeroFraming = null,
                pictureCacheRevision = 0L,
                reminderAt = null,
                remindersCount = 0,
                recurring = false,
                hasAttachment = false,
                visibleTags = persistentListOf(),
                checklistPreviewItems = persistentListOf(),
                checklistHiddenItemCount = 0,
            )
        }
    NoteCard(
        model = model,
        onClick = {},
        modifier = modifier,
        activeInDetailPane = true,
    )
}

@Composable
fun HomeRoute(
    interactionPrefs: InteractionPrefs,
    closeRevealRequest: Int,
    onOpenNote: (NoteWithItems, Boolean, String?) -> Unit,
    onCreateNote: () -> Unit,
    onCreateList: () -> Unit,
    activeNoteId: Long? = null,
    pendingNewNoteKind: NoteKind? = null,
    showSelectionActionBar: Boolean = true,
    onSelectableVisibleIdsChanged: (Set<Long>) -> Unit = {},
    onSelectionChromeStateChange: (SelectionChromeState?) -> Unit = {},
) {
    val vm: HomeViewModel = hiltViewModel()
    val state by vm.state.collectAsStateWithLifecycle()
    val collapsedSectionKeys by vm.collapsedSectionKeys.collectAsStateWithLifecycle()
    val scrollToNoteIds by vm.scrollToNoteIds.collectAsStateWithLifecycle()
    val tagNoteCounts by vm.tagNoteCounts.collectAsStateWithLifecycle()
    val stickyDeleteTag by vm.stickyDeleteTag.collectAsStateWithLifecycle()
    val tagsChipScrollRequest by vm.tagsChipScrollRequest.collectAsStateWithLifecycle()
    var pendingDeleteTag by rememberSaveable { mutableStateOf<String?>(null) }
    val interaction by interactionPrefs.state.collectAsStateWithLifecycle(
        initialValue = InteractionState(),
    )
    val snackbarHostState = LocalSnackbarHostState.current
    val context = LocalContext.current
    val undoLabel = stringResource(R.string.bulk_action_undo)
    LaunchedEffect(vm, onOpenNote, snackbarHostState, context, undoLabel) {
        vm.events.collect { event ->
            when (event) {
                is HomeEvent.OpenNote -> {
                    val activeQuery =
                        vm.state.value.filter.text
                            .trim()
                            .takeIf { it.isNotEmpty() }
                    onOpenNote(event.note, event.forceEdit, activeQuery)
                }
                is HomeEvent.BulkActionPerformed -> {
                    launch {
                        // Do not block collection of OpenNote events while the snackbar is visible.
                        val message = bulkActionSnackbarMessage(context, event.action)
                        snackbarHostState.currentSnackbarData?.dismiss()
                        val result =
                            snackbarHostState.showSnackbar(
                                message = message,
                                actionLabel = undoLabel,
                                withDismissAction = true,
                                duration = SnackbarDuration.Short,
                            )
                        if (result == SnackbarResult.ActionPerformed) {
                            vm.undoLastBulkAction()
                        }
                    }
                }
            }
        }
    }
    HomeScreen(
        state = state,
        interaction = interaction,
        onQueryChange = vm::setQuery,
        onFilterChange = vm::setFilter,
        onViewOptionsChange = vm::setViewOptions,
        collapsedSectionKeys = collapsedSectionKeys,
        onCollapsedSectionKeysChange = vm::setCollapsedSectionKeys,
        onOpenNote = vm::openNote,
        onSwipeAction = vm::handleSwipeAction,
        onToggleSelection = vm::toggleSelection,
        onSelectAllVisible = vm::selectNotes,
        onPruneSelection = vm::pruneSelection,
        onClearSelection = vm::clearSelection,
        onPinSelected = vm::pinSelected,
        onStarSelected = vm::starSelected,
        onMarkSelectedDone = vm::markSelectedDone,
        onArchiveSelected = vm::archiveSelected,
        onTrashSelected = vm::trashSelected,
        onApplyTagsToSelection = vm::applyTagsToSelection,
        onRequestDeleteTag = { tagName -> pendingDeleteTag = tagName },
        stickyDeleteTag = stickyDeleteTag,
        onCancelStickyDeleteTag = { vm.cancelStickyDeleteTag() },
        onConfirmStickyDeleteTag = { tagName -> vm.deleteTagPermanently(tagName) },
        tagsChipScrollRequest = tagsChipScrollRequest,
        closeRevealRequest = closeRevealRequest,
        onCreateNote = onCreateNote,
        onCreateList = onCreateList,
        activeNoteId = activeNoteId,
        pendingNewNoteKind = pendingNewNoteKind,
        showSelectionActionBar = showSelectionActionBar,
        onSelectableVisibleIdsChanged = onSelectableVisibleIdsChanged,
        onSelectionChromeStateChange = onSelectionChromeStateChange,
        scrollToNoteIds = scrollToNoteIds,
        onScrollToNoteHandled = vm::onScrollHandled,
    )
    pendingDeleteTag?.let { tagToDelete ->
        DeleteTagConfirmDialog(
            tagName = tagToDelete,
            noteCount = tagNoteCounts[normalizeTagName(tagToDelete)] ?: 0,
            onConfirmDelete = {
                pendingDeleteTag = null
                vm.deleteTagPermanently(tagToDelete)
            },
            onShowNotes = {
                pendingDeleteTag = null
                vm.showNotesForTagDeletion(tagToDelete)
            },
            onDismiss = { pendingDeleteTag = null },
        )
    }
}

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
    ExperimentalSharedTransitionApi::class,
)
@SuppressLint("UnusedMaterial3ScaffoldPaddingParameter")
@Composable
fun HomeScreen(
    state: HomeState,
    interaction: InteractionState,
    onQueryChange: (String) -> Unit,
    onFilterChange: (NotesFilter) -> Unit,
    onViewOptionsChange: (ViewOptions) -> Unit,
    collapsedSectionKeys: Set<String> = setOf(DONE_SECTION_KEY),
    onCollapsedSectionKeysChange: (Set<String>) -> Unit = {},
    onOpenNote: (NoteWithItems) -> Unit,
    onSwipeAction: (NoteWithItems, NoteSwipeAction) -> Unit,
    onToggleSelection: (Long) -> Unit,
    onSelectAllVisible: (Set<Long>) -> Unit,
    onPruneSelection: (Set<Long>) -> Unit,
    onClearSelection: () -> Unit,
    onPinSelected: () -> Unit,
    onStarSelected: () -> Unit,
    onMarkSelectedDone: () -> Unit,
    onArchiveSelected: () -> Unit,
    onTrashSelected: () -> Unit,
    onApplyTagsToSelection: (Set<String>, Set<String>, Map<String, String>) -> Unit,
    onRequestDeleteTag: (String) -> Unit = {},
    stickyDeleteTag: String? = null,
    onCancelStickyDeleteTag: () -> Unit = {},
    onConfirmStickyDeleteTag: (String) -> Unit = {},
    tagsChipScrollRequest: Int = 0,
    closeRevealRequest: Int,
    onCreateNote: () -> Unit,
    onCreateList: () -> Unit,
    activeNoteId: Long? = null,
    pendingNewNoteKind: NoteKind? = null,
    showSelectionActionBar: Boolean = true,
    onSelectableVisibleIdsChanged: (Set<Long>) -> Unit = {},
    onSelectionChromeStateChange: (SelectionChromeState?) -> Unit = {},
    scrollToNoteIds: Set<Long> = emptySet(),
    onScrollToNoteHandled: () -> Unit = {},
) {
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var searchFocusRequestKey by rememberSaveable { mutableIntStateOf(0) }
    var tagSheetOpen by rememberSaveable { mutableStateOf(false) }
    // Collapsed by default so the search results feel focused on active notes. Each section
    // remembers its own expansion state when the user switches away and comes back.
    var archiveSectionExpanded by rememberSaveable { mutableStateOf(HomeScreenSessionState.archiveSectionExpanded) }
    var trashSectionExpanded by rememberSaveable { mutableStateOf(HomeScreenSessionState.trashSectionExpanded) }
    var expandedFilterDropdown by rememberSaveable { mutableStateOf<ActiveFilterDropdown?>(null) }
    var initialListLiftApplied by rememberSaveable {
        mutableStateOf(
            HomeScreenSessionState.initialListLiftApplied ||
                HomeScreenSessionState.listFirstVisibleItemIndex > 0 ||
                HomeScreenSessionState.listFirstVisibleItemScrollOffset > 0,
        )
    }
    var revealedNoteCardId by rememberSaveable { mutableStateOf<Long?>(null) }
    var revealedNoteCardBounds by remember { mutableStateOf<Rect?>(null) }
    var homeScreenBounds by remember { mutableStateOf<Rect?>(null) }
    val listState =
        rememberLazyListState(
            initialFirstVisibleItemIndex = HomeScreenSessionState.listFirstVisibleItemIndex,
            initialFirstVisibleItemScrollOffset = HomeScreenSessionState.listFirstVisibleItemScrollOffset,
        )
    val mosaicGridState = rememberLazyStaggeredGridState()
    val listScrollEnabled =
        rememberContentOverflowScrollEnabled(
            listState = listState,
            additionalScrollEnabled = true,
        )
    val filterControlScrollState = rememberScrollState()
    val blurStyle = rememberProgressiveBlurStyle(blurTop = false)
    val statusBarInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBarInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val bottomInset = navBarInset + PillBottomBarHeight + PillBottomScrimExtra
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val context = LocalContext.current
    val resources = LocalResources.current
    val uiScope = rememberCoroutineScope()
    val notificationsAllowed = rememberNotificationsAllowed()
    val initialListLiftPx =
        with(LocalDensity.current) {
            16.dp.roundToPx()
        }

    DisposableEffect(listState) {
        onDispose {
            HomeScreenSessionState.archiveSectionExpanded = archiveSectionExpanded
            HomeScreenSessionState.trashSectionExpanded = trashSectionExpanded
            HomeScreenSessionState.listFirstVisibleItemIndex = listState.firstVisibleItemIndex
            HomeScreenSessionState.listFirstVisibleItemScrollOffset = listState.firstVisibleItemScrollOffset
            HomeScreenSessionState.initialListLiftApplied = initialListLiftApplied
        }
    }

    DisposableEffect(lifecycleOwner, focusManager, keyboardController) {
        val observer =
            LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_PAUSE) {
                    focusManager.clearFocus(force = true)
                    keyboardController?.hide()
                }
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Back gesture exits selection mode before the default handler runs.
    androidx.activity.compose.BackHandler(enabled = state.inSelectionMode) {
        onClearSelection()
    }
    HomeSearchBackHandler(
        enabled = !state.inSelectionMode && (searchOpen || state.filter.text.isNotBlank()),
        onClearSearch = {
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
            if (state.filter.text.isNotEmpty()) {
                onQueryChange("")
            }
            searchOpen = false
        },
    )
    LaunchedEffect(state.inSelectionMode) {
        if (state.inSelectionMode) {
            revealedNoteCardId = null
        }
    }
    LaunchedEffect(closeRevealRequest) {
        if (closeRevealRequest > 0) {
            revealedNoteCardId = null
        }
    }
    LaunchedEffect(pendingNewNoteKind, state.viewOptions.noteLayoutMode) {
        if (pendingNewNoteKind != null) {
            revealedNoteCardId = null
            if (state.viewOptions.noteLayoutMode == NoteLayoutMode.MOSAIC) {
                mosaicGridState.animateScrollToItem(0)
            } else {
                listState.animateScrollToItem(0)
            }
        }
    }
    LaunchedEffect(revealedNoteCardId) {
        if (revealedNoteCardId == null) {
            revealedNoteCardBounds = null
        }
    }
    val displayedItems = state.items
    val selectedNotesForExport by
        remember(displayedItems, state.selectedIds) {
            derivedStateOf {
                val seenIds = HashSet<Long>()
                displayedItems.mapNotNull { item ->
                    if (item is HomeListItem.NoteRow && item.card.id in state.selectedIds && seenIds.add(item.card.id)) {
                        item.note
                    } else {
                        null
                    }
                }
            }
        }
    val untitledNoteName = stringResource(R.string.edit_note_title_new)
    val untitledListName = stringResource(R.string.edit_list_title_new)
    var pendingExportNotes by remember { mutableStateOf<List<NoteWithItems>>(emptyList()) }
    var exportSheetOpen by remember { mutableStateOf(false) }
    var pendingExportFormat by remember { mutableStateOf<NoteExportFormat?>(null) }
    var bulkExportProgress by remember { mutableStateOf<NoteExportProgressState?>(null) }
    val exportZipLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.CreateDocument("application/zip"),
        ) { uri ->
            val notesToExport = pendingExportNotes
            val selectedFormat = pendingExportFormat ?: NoteExportFormat.MARKDOWN
            pendingExportNotes = emptyList()
            pendingExportFormat = null
            if (uri == null || notesToExport.isEmpty()) return@rememberLauncherForActivityResult
            val showProgress = selectedFormat == NoteExportFormat.PDF || notesToExport.size >= 5
            if (showProgress) {
                bulkExportProgress =
                    NoteExportProgressState(
                        completed = 0,
                        total = notesToExport.size,
                        isBulk = true,
                    )
            }
            uiScope.launch {
                val exported =
                    try {
                        exportNotesAsZip(
                            context = context,
                            uri = uri,
                            notes = notesToExport,
                            format = selectedFormat,
                            fallbackUntitledNote = untitledNoteName,
                            fallbackUntitledList = untitledListName,
                            onProgress = { completed, total ->
                                if (showProgress) {
                                    bulkExportProgress =
                                        NoteExportProgressState(
                                            completed = completed,
                                            total = total,
                                            isBulk = true,
                                        )
                                }
                            },
                        )
                    } finally {
                        bulkExportProgress = null
                    }
                val messageRes =
                    if (exported) {
                        R.string.toast_export_zip_success
                    } else {
                        R.string.toast_export_failed
                    }
                Toast.makeText(context, resources.getString(messageRes), Toast.LENGTH_SHORT).show()
            }
        }
    val collapsibleSectionKeys by
        remember(displayedItems) {
            derivedStateOf {
                displayedItems
                    .filterIsInstance<HomeListItem.Header>()
                    .filter { it.collapsible }
                    .map { it.stableKey }
                    .toSet()
            }
        }
    val allSectionsCollapsed by
        remember(collapsibleSectionKeys, collapsedSectionKeys) {
            derivedStateOf {
                collapsibleSectionKeys.isNotEmpty() &&
                    collapsibleSectionKeys.all { it in collapsedSectionKeys }
            }
        }
    val selectableVisibleIds by
        remember(displayedItems, collapsedSectionKeys) {
            derivedStateOf {
                selectableVisibleNoteIds(displayedItems, collapsedSectionKeys)
            }
        }
    LaunchedEffect(selectableVisibleIds) {
        onPruneSelection(selectableVisibleIds)
        onSelectableVisibleIdsChanged(selectableVisibleIds)
    }
    val bulkTagCoverage by
        remember(displayedItems, state.availableTags, state.selectedIds) {
            derivedStateOf {
                val selectedTagsByNoteId = LinkedHashMap<Long, List<String>>()
                displayedItems.forEach { item ->
                    if (item is HomeListItem.NoteRow && item.card.id in state.selectedIds) {
                        selectedTagsByNoteId.putIfAbsent(item.card.id, item.note.note.tags)
                    }
                }
                buildBulkTagCoverage(
                    availableTags = state.availableTags,
                    selectedNoteTags = selectedTagsByNoteId.values.toList(),
                )
            }
        }
    // Note ids that appear in more than one row of [displayedItems]. Only multi-tag
    // notes under the by-tag grouping land here; everything else is mutually exclusive
    // (a note is either active or done, either overdue or upcoming). For unique ids we
    // key the LazyColumn row by [note.id] alone so transitions across sections (e.g.
    // active -> Done bucket) stay the same key and animateItem can slide the card
    // instead of fading it out and back in.
    val duplicatedRowNoteIds by
        remember(displayedItems) {
            derivedStateOf {
                val counts = HashMap<Long, Int>()
                displayedItems.forEach { item ->
                    if (item is HomeListItem.NoteRow) {
                        counts[item.card.id] = (counts[item.card.id] ?: 0) + 1
                    }
                }
                counts
                    .asSequence()
                    .filter { it.value > 1 }
                    .map { it.key }
                    .toSet()
            }
        }
    val navAnimatedVisibilityScope = LocalNavAnimatedVisibilityScope.current
    val homeRouteVisible =
        navAnimatedVisibilityScope == null ||
            navAnimatedVisibilityScope.transition.targetState == EnterExitState.Visible
    val sharedTransitionScope = LocalSharedTransitionScope.current
    val topBarOverlayModifier =
        if (homeRouteVisible && sharedTransitionScope != null) {
            with(sharedTransitionScope) {
                Modifier.renderInSharedTransitionScopeOverlay(zIndexInOverlay = 20f)
            }
        } else {
            Modifier
        }

    val latestSelectedNotesForExport by rememberUpdatedState(selectedNotesForExport)
    val latestOnPinSelected by rememberUpdatedState(onPinSelected)
    val latestOnStarSelected by rememberUpdatedState(onStarSelected)
    val latestOnMarkSelectedDone by rememberUpdatedState(onMarkSelectedDone)
    val latestOnArchiveSelected by rememberUpdatedState(onArchiveSelected)
    val latestOnTrashSelected by rememberUpdatedState(onTrashSelected)
    val latestOnSelectionChromeStateChange by rememberUpdatedState(onSelectionChromeStateChange)
    val canExportSelected = selectedNotesForExport.isNotEmpty()
    val selectionChromeState =
        remember(
            showSelectionActionBar,
            state.inSelectionMode,
            state.selectedIds.size,
            state.canPinSelected,
            state.canStarSelected,
            canExportSelected,
        ) {
            if (!showSelectionActionBar || !state.inSelectionMode) {
                null
            } else {
                SelectionChromeState(
                    selectedCount = state.selectedIds.size,
                    barActions =
                        listOf(
                            SelectionActionItem(
                                key = "home_pin",
                                symbolName = "push_pin",
                                labelRes = R.string.edit_bottom_bar_pin,
                                contentDescriptionRes = R.string.home_bulk_pin_cd,
                                enabled = state.canPinSelected,
                                onClick = { latestOnPinSelected() },
                            ),
                            SelectionActionItem(
                                key = "home_done",
                                symbolName = "check_circle",
                                labelRes = R.string.edit_bottom_bar_mark_done,
                                contentDescriptionRes = R.string.home_bulk_mark_done_cd,
                                onClick = { latestOnMarkSelectedDone() },
                            ),
                            SelectionActionItem(
                                key = "home_archive",
                                symbolName = "archive",
                                labelRes = R.string.edit_bottom_bar_archive,
                                contentDescriptionRes = R.string.home_bulk_archive_cd,
                                onClick = { latestOnArchiveSelected() },
                            ),
                            SelectionActionItem(
                                key = "home_trash",
                                symbolName = "delete",
                                labelRes = R.string.edit_bottom_bar_trash,
                                contentDescriptionRes = R.string.home_bulk_trash_cd,
                                destructive = true,
                                onClick = { latestOnTrashSelected() },
                            ),
                        ),
                    fabActions =
                        listOf(
                            SelectionActionItem(
                                key = "home_star",
                                symbolName = "star",
                                labelRes = R.string.edit_bottom_bar_star,
                                contentDescriptionRes = R.string.home_bulk_star_cd,
                                enabled = state.canStarSelected,
                                onClick = { latestOnStarSelected() },
                            ),
                            SelectionActionItem(
                                key = "home_tag",
                                symbolName = "label",
                                labelRes = R.string.home_bulk_tags,
                                contentDescriptionRes = R.string.home_bulk_tag_cd,
                                onClick = { tagSheetOpen = true },
                            ),
                            SelectionActionItem(
                                key = "home_export",
                                symbolName = "download",
                                labelRes = R.string.home_bulk_export,
                                contentDescriptionRes = R.string.home_bulk_export_cd,
                                enabled = canExportSelected,
                                onClick = {
                                    val notesToExport = latestSelectedNotesForExport
                                    if (notesToExport.isNotEmpty()) {
                                        pendingExportNotes = notesToExport
                                        exportSheetOpen = true
                                    }
                                },
                            ),
                        ),
                )
            }
        }
    LaunchedEffect(selectionChromeState) {
        latestOnSelectionChromeStateChange(selectionChromeState)
    }
    DisposableEffect(Unit) {
        onDispose { latestOnSelectionChromeStateChange(null) }
    }

    val currentRevealedNoteCardBounds by rememberUpdatedState(revealedNoteCardBounds)
    val currentHomeScreenBounds by rememberUpdatedState(homeScreenBounds)

    Scaffold(
        modifier =
            Modifier
                .onGloballyPositioned { coordinates ->
                    homeScreenBounds = coordinates.boundsInRoot()
                }.then(
                    if (revealedNoteCardId != null) {
                        Modifier.pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    val downChange =
                                        event.changes.firstOrNull { change ->
                                            change.changedToDownIgnoreConsumed()
                                        } ?: continue
                                    val activeCardBounds = currentRevealedNoteCardBounds
                                    val screenBounds = currentHomeScreenBounds
                                    val tapPositionInRoot =
                                        if (screenBounds != null) {
                                            Offset(
                                                x = screenBounds.left + downChange.position.x,
                                                y = screenBounds.top + downChange.position.y,
                                            )
                                        } else {
                                            downChange.position
                                        }
                                    if (activeCardBounds != null && !activeCardBounds.contains(tapPositionInRoot)) {
                                        revealedNoteCardId = null
                                    }
                                }
                            }
                        }
                    } else {
                        Modifier
                    },
                ),
        containerColor = Color.Transparent,
    ) { _ ->
        // Pane mode (showSelectionActionBar = false) has no floating pill over this list,
        // so the pill-sized bottom blur band is dropped.
        val blurMod =
            remember(blurStyle, showSelectionActionBar) {
                blurStyle
                    ?.applyToScrollableList(bottomAlphaMultiplier = if (showSelectionActionBar) 1f else 0f)
                    ?: Modifier
            }
        val topInset = statusBarInset + 68.dp
        val bottomPadding = bottomInset + 24.dp
        val listContentPadding =
            remember(topInset, bottomPadding) {
                PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = topInset,
                    bottom = bottomPadding,
                )
            }
        // If the active list is empty we may still have archive/trash matches when the user
        // is searching - only fall through to the empty-state screen if NOTHING matched.
        val hasExtendedMatches =
            state.archivedMatches.isNotEmpty() || state.trashedMatches.isNotEmpty()
        val showEmptyState = !state.loading && state.items.isEmpty() && !hasExtendedMatches
        val defaultViewOptions = ViewOptions()
        val showFilterControls =
            state.totalActive > 0 ||
                state.filter.active ||
                state.viewOptions.sortKey != defaultViewOptions.sortKey ||
                state.viewOptions.sortDir != defaultViewOptions.sortDir ||
                state.viewOptions.groupBy != defaultViewOptions.groupBy
        LaunchedEffect(showEmptyState, displayedItems.size) {
            if (!initialListLiftApplied && !showEmptyState && displayedItems.isNotEmpty()) {
                initialListLiftApplied = true
                listState.scrollToItem(0, scrollOffset = -initialListLiftPx)
            }
        }
        val itemFadeInSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
        val itemFadeOutSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
        val itemPlacementSpec = MaterialTheme.motionScheme.slowSpatialSpec<IntOffset>()

        val visibleItems by
            remember(displayedItems, collapsedSectionKeys) {
                derivedStateOf {
                    displayedItems.filter { item ->
                        item !is HomeListItem.NoteRow || item.groupKey !in collapsedSectionKeys
                    }
                }
            }

        // Newly imported notes: bring the first of them into view if the sort/grouping put it
        // off-screen. Rows follow the optional chips and pending-note entries in both layouts.
        LaunchedEffect(scrollToNoteIds, visibleItems, showFilterControls, pendingNewNoteKind) {
            if (scrollToNoteIds.isEmpty()) return@LaunchedEffect
            val rowIndex =
                visibleItems.indexOfFirst { item -> item is HomeListItem.NoteRow && item.note.note.id in scrollToNoteIds }
            if (rowIndex < 0) return@LaunchedEffect
            // Let the one-off initial list lift settle first so it cannot undo this scroll.
            kotlinx.coroutines.yield()
            val target = rowIndex + (if (showFilterControls) 1 else 0) + (if (pendingNewNoteKind != null) 1 else 0)
            if (state.viewOptions.noteLayoutMode == NoteLayoutMode.MOSAIC) {
                if (mosaicGridState.layoutInfo.visibleItemsInfo.none { it.index == target }) {
                    mosaicGridState.scrollToItem(target)
                }
            } else if (listState.layoutInfo.visibleItemsInfo.none { it.index == target }) {
                listState.scrollToItem(target)
            }
            onScrollToNoteHandled()
        }

        // The mosaic (staggered grid) and list (LazyColumn) layouts render the exact same
        // sequence of entries -- filter chips, pending-new-note placeholder, empty state
        // or items/archive/trash -- but each scope (LazyStaggeredGridScope vs LazyListScope)
        // has its own item()/items() DSL shape, so the population logic is written once per
        // scope in the top-level mosaicListContent/linearListContent below (near
        // homeListItemKey at the end of the file). Detekt's CyclomaticComplexMethod folds a
        // *local* fun's branches into its enclosing function, so these -- and
        // HomeHeaderItem/HomeNoteRowItem -- are genuine top-level functions instead; their
        // shared HomeScreen state is threaded through via the small holder classes below.
        val homeListDisplay =
            HomeListDisplayState(
                state = state,
                activeNoteId = activeNoteId,
                notificationsAllowed = notificationsAllowed,
                showSelectionActionBar = showSelectionActionBar,
                pendingNewNoteKind = pendingNewNoteKind,
                displayedItems = visibleItems,
                duplicatedRowNoteIds = duplicatedRowNoteIds,
            )
        val homeListActions =
            HomeListActions(
                onOpenNote = onOpenNote,
                onToggleSelection = onToggleSelection,
                onSwipeAction = onSwipeAction,
                onCreateNote = onCreateNote,
                onCreateList = onCreateList,
                onFilterChange = onFilterChange,
                onViewOptionsChange = onViewOptionsChange,
                onRequestDeleteTag = onRequestDeleteTag,
            )
        val homeListSectionState =
            HomeListSectionState(
                filterControlScrollState = filterControlScrollState,
                expandedFilterDropdown = expandedFilterDropdown,
                onExpandedFilterDropdownChange = { dropdown -> expandedFilterDropdown = dropdown },
                tagsChipScrollRequest = tagsChipScrollRequest,
                collapsedSectionKeys = collapsedSectionKeys,
                onCollapsedSectionKeysChange = onCollapsedSectionKeysChange,
                archiveSectionExpanded = archiveSectionExpanded,
                onToggleArchiveSection = { archiveSectionExpanded = !archiveSectionExpanded },
                trashSectionExpanded = trashSectionExpanded,
                onToggleTrashSection = { trashSectionExpanded = !trashSectionExpanded },
            )
        val homeListReveal =
            HomeListRevealState(
                revealedNoteCardId = revealedNoteCardId,
                onRevealStarted = { id ->
                    if (revealedNoteCardId != id) {
                        revealedNoteCardBounds = null
                    }
                    revealedNoteCardId = id
                },
                onRevealBoundsChanged = { id, bounds ->
                    if (revealedNoteCardId == id) {
                        revealedNoteCardBounds = bounds
                    }
                },
                onRevealClosed = { revealedNoteCardId = null },
            )
        val homeListAnimSpecs =
            HomeListAnimSpecs(
                fadeIn = itemFadeInSpec,
                fadeOut = itemFadeOutSpec,
                placement = itemPlacementSpec,
            )

        val liquidGlass = LocalLiquidGlass.current
        val homeTopBarBackdrop = rememberScreenLiquidGlassBackdrop()

        BoxWithConstraints(
            Modifier.fillMaxSize(),
        ) {
            // Height of the area actually visible between the list's top inset and the
            // bottom chrome padding. The empty state centers within THIS, not the raw
            // viewport — otherwise its bottom (subtitle) starts below the fold on short
            // landscape panes. If the content is taller it simply grows and the list
            // scrolls; nothing is ever clipped.
            val emptyStateMinHeight = (maxHeight - topInset - bottomPadding).coerceAtLeast(0.dp)
            val mosaicColumnCount = noteMosaicColumnCount(maxWidth)
            val effectiveNoteLayoutMode =
                if (state.viewOptions.noteLayoutMode == NoteLayoutMode.MOSAIC && mosaicColumnCount > 1) {
                    NoteLayoutMode.MOSAIC
                } else {
                    NoteLayoutMode.LIST
                }
            val useMosaicLayout = effectiveNoteLayoutMode == NoteLayoutMode.MOSAIC
            val layoutToggleEnabled = mosaicColumnCount > 1
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .then(if (liquidGlass) Modifier.layerBackdrop(homeTopBarBackdrop) else Modifier),
            ) {
                if (useMosaicLayout) {
                    LazyVerticalStaggeredGrid(
                        columns = StaggeredGridCells.Fixed(mosaicColumnCount),
                        state = mosaicGridState,
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .then(
                                    if (showEmptyState) {
                                        Modifier
                                    } else {
                                        blurMod
                                    },
                                ),
                        contentPadding = listContentPadding,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalItemSpacing = 6.dp,
                    ) {
                        mosaicListContent(
                            homeListDisplay,
                            homeListActions,
                            homeListSectionState,
                            homeListReveal,
                            homeListAnimSpecs,
                            interaction,
                            showFilterControls,
                            showEmptyState,
                            emptyStateMinHeight,
                        )
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .then(
                                    if (showEmptyState) {
                                        Modifier
                                    } else {
                                        blurMod
                                    },
                                ),
                        contentPadding = listContentPadding,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        userScrollEnabled = listScrollEnabled,
                    ) {
                        linearListContent(
                            homeListDisplay,
                            homeListActions,
                            homeListSectionState,
                            homeListReveal,
                            homeListAnimSpecs,
                            interaction,
                            showFilterControls,
                            showEmptyState,
                            emptyStateMinHeight,
                        )
                    }
                }
            }
            CompositionLocalProvider(
                LocalLiquidGlassBackdrop provides if (liquidGlass) homeTopBarBackdrop else null,
            ) {
                Box(
                    modifier =
                        Modifier
                            .align(Alignment.TopEnd)
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(start = 16.dp, top = 8.dp, end = 16.dp)
                            .then(topBarOverlayModifier),
                    contentAlignment = Alignment.TopEnd,
                ) {
                    // In pane mode (showSelectionActionBar = false) the detail pane owns
                    // Select all / Cancel selection, so only selection chrome stays out.
                    if (!state.inSelectionMode) {
                        SearchableTopBarTitle(
                            searchOpen = searchOpen,
                            searchFocusRequestKey = searchFocusRequestKey,
                            query = state.filter.text,
                            noteLayoutMode = effectiveNoteLayoutMode,
                            showLayoutToggle = true,
                            layoutToggleEnabled = layoutToggleEnabled,
                            showExpandCollapseAllToggle = collapsibleSectionKeys.isNotEmpty(),
                            allSectionsCollapsed = allSectionsCollapsed,
                            onQueryChange = onQueryChange,
                            onToggleLayout = {
                                onViewOptionsChange(
                                    state.viewOptions.copy(
                                        noteLayoutMode =
                                            if (effectiveNoteLayoutMode == NoteLayoutMode.LIST) {
                                                NoteLayoutMode.MOSAIC
                                            } else {
                                                NoteLayoutMode.LIST
                                            },
                                    ),
                                )
                            },
                            onToggleExpandCollapseAll = {
                                onCollapsedSectionKeysChange(
                                    if (allSectionsCollapsed) {
                                        collapsedSectionKeys - collapsibleSectionKeys
                                    } else {
                                        collapsedSectionKeys + collapsibleSectionKeys
                                    },
                                )
                            },
                            onToggleSearch = {
                                if (searchOpen && state.filter.text.isNotEmpty()) {
                                    onQueryChange("")
                                }
                                val nextSearchOpen = !searchOpen
                                searchOpen = nextSearchOpen
                                if (nextSearchOpen) {
                                    searchFocusRequestKey += 1
                                }
                            },
                        )
                    } else if (showSelectionActionBar) {
                        SelectionTopBarControls(
                            selectedCount = state.selectedIds.size,
                            selectAllEnabled = selectableVisibleIds.isNotEmpty(),
                            onSelectAll = { onSelectAllVisible(selectableVisibleIds) },
                            onClearSelection = onClearSelection,
                        )
                    }
                }
            }

            StickyDeleteTagSnackbar(
                tagName = stickyDeleteTag,
                onCancel = onCancelStickyDeleteTag,
                onDelete = { tagName -> onConfirmStickyDeleteTag(tagName) },
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(start = 16.dp, end = 16.dp, bottom = 80.dp),
            )
        }
    }

    if (tagSheetOpen) {
        BulkTagSheet(
            tagCoverage = bulkTagCoverage,
            selectedNoteCount = state.selectedIds.size,
            onApply = onApplyTagsToSelection,
            onDismiss = { tagSheetOpen = false },
        )
    }

    if (exportSheetOpen && pendingExportNotes.isNotEmpty()) {
        NoteExportFormatSheet(
            bulkNoteCount = pendingExportNotes.size,
            hasHeroPicture = pendingExportNotes.any { noteWithItems -> !noteWithItems.note.pictureUri.isNullOrBlank() },
            onSelectFormat = { selectedFormat ->
                exportSheetOpen = false
                pendingExportFormat = selectedFormat
                exportZipLauncher.launch(BULK_EXPORT_ZIP_FILE_NAME)
            },
            onDismiss = {
                exportSheetOpen = false
                pendingExportNotes = emptyList()
            },
        )
    }

    bulkExportProgress?.let { progressState ->
        NoteExportProgressDialog(progressState = progressState)
    }
}

private fun homeListItemKey(
    item: HomeListItem,
    duplicatedRowNoteIds: Set<Long>,
): Any =
    when (item) {
        is HomeListItem.Header -> item.stableKey.hashCode()
        is HomeListItem.NoteRow ->
            if (item.card.id in duplicatedRowNoteIds) {
                "n:${item.groupKey}:${item.card.id}"
            } else {
                item.card.id
            }
    }

// Grouped HomeScreen state/callbacks threaded into the top-level list-content and
// item composables below. Each holder stays under detekt's constructor parameter cap
// on its own; HomeScreen assembles them once per recomposition and passes them down.
private class HomeListDisplayState(
    val state: HomeState,
    val activeNoteId: Long?,
    val notificationsAllowed: Boolean,
    val showSelectionActionBar: Boolean,
    val pendingNewNoteKind: NoteKind?,
    val displayedItems: List<HomeListItem>,
    val duplicatedRowNoteIds: Set<Long>,
)

private class HomeListActions(
    val onOpenNote: (NoteWithItems) -> Unit,
    val onToggleSelection: (Long) -> Unit,
    val onSwipeAction: (NoteWithItems, NoteSwipeAction) -> Unit,
    val onCreateNote: () -> Unit,
    val onCreateList: () -> Unit,
    val onFilterChange: (NotesFilter) -> Unit,
    val onViewOptionsChange: (ViewOptions) -> Unit,
    val onRequestDeleteTag: (String) -> Unit,
)

private class HomeListSectionState(
    val filterControlScrollState: ScrollState,
    val expandedFilterDropdown: ActiveFilterDropdown?,
    val onExpandedFilterDropdownChange: (ActiveFilterDropdown?) -> Unit,
    val tagsChipScrollRequest: Int,
    val collapsedSectionKeys: Set<String>,
    val onCollapsedSectionKeysChange: (Set<String>) -> Unit,
    val archiveSectionExpanded: Boolean,
    val onToggleArchiveSection: () -> Unit,
    val trashSectionExpanded: Boolean,
    val onToggleTrashSection: () -> Unit,
)

private class HomeListRevealState(
    val revealedNoteCardId: Long?,
    val onRevealStarted: (Long?) -> Unit,
    val onRevealBoundsChanged: (Long, Rect) -> Unit,
    val onRevealClosed: () -> Unit,
)

private class HomeListAnimSpecs(
    val fadeIn: FiniteAnimationSpec<Float>,
    val fadeOut: FiniteAnimationSpec<Float>,
    val placement: FiniteAnimationSpec<IntOffset>,
)

@Composable
private fun HomeHeaderItem(
    item: HomeListItem.Header,
    collapsedSectionKeys: Set<String>,
    onCollapsedSectionKeysChange: (Set<String>) -> Unit,
    modifier: Modifier = Modifier,
) {
    GroupHeader(
        label = item.labelRes?.let { stringResource(it) } ?: item.label,
        count = item.count,
        collapsible = item.collapsible,
        collapsed = item.stableKey in collapsedSectionKeys,
        onToggle =
            if (item.collapsible) {
                {
                    onCollapsedSectionKeysChange(
                        if (item.stableKey in collapsedSectionKeys) {
                            collapsedSectionKeys - item.stableKey
                        } else {
                            collapsedSectionKeys + item.stableKey
                        },
                    )
                }
            } else {
                null
            },
        // Bookend sections (Pinned and Overdue at top, Done at bottom) stay put when the
        // user reverses sort or changes grouping. Each gets its own badge naming what it
        // is; ordinary grouping sections get none, so the badge itself also reads as
        // "this one is fixed".
        badgeSymbolName = item.bookendBadgeSymbol(),
        overdue = item.stableKey == OVERDUE_SECTION_KEY,
        modifier = modifier,
    )
}

@Composable
private fun HomeNoteRowItem(
    item: HomeListItem.NoteRow,
    display: HomeListDisplayState,
    actions: HomeListActions,
    reveal: HomeListRevealState,
    interaction: InteractionState,
    modifier: Modifier = Modifier,
) {
    val noteId = item.card.id
    val isSelected = noteId in display.state.selectedIds
    val isActiveInDetailPane = !display.state.inSelectionMode && display.activeNoteId == noteId
    val isRevealedCard = reveal.revealedNoteCardId == noteId
    SwipeableRememberNoteCard(
        note = item.note,
        model = item.card,
        interaction = interaction,
        onOpenNote = { note ->
            if (display.state.inSelectionMode) {
                actions.onToggleSelection(note.note.id)
            } else {
                actions.onOpenNote(note)
            }
        },
        onSwipeAction = actions.onSwipeAction,
        modifier =
            if (isRevealedCard) {
                modifier.onGloballyPositioned { coordinates ->
                    reveal.onRevealBoundsChanged(noteId, coordinates.boundsInRoot())
                }
            } else {
                modifier
            },
        selected = isSelected,
        activeInDetailPane = isActiveInDetailPane,
        onLongClick = { actions.onToggleSelection(noteId) },
        activeRevealKey = reveal.revealedNoteCardId,
        onRevealStarted = { revealedNoteId -> reveal.onRevealStarted(revealedNoteId) },
        onRevealClosed = { revealedNoteId ->
            if (reveal.revealedNoteCardId == revealedNoteId) {
                reveal.onRevealClosed()
            }
        },
        // Swipes are meaningless during bulk-select and would visually fight the
        // tap-to-toggle gesture.
        swipeEnabled = !display.state.inSelectionMode,
        reminderNotificationsAllowed = display.notificationsAllowed,
    )
}

private fun LazyStaggeredGridScope.mosaicListContent(
    display: HomeListDisplayState,
    actions: HomeListActions,
    sectionState: HomeListSectionState,
    reveal: HomeListRevealState,
    animSpecs: HomeListAnimSpecs,
    interaction: InteractionState,
    showFilterControls: Boolean,
    showEmptyState: Boolean,
    emptyStateMinHeight: Dp,
) {
    if (showFilterControls) {
        item(
            key = "__chips__",
            contentType = "chips",
            span = StaggeredGridItemSpan.FullLine,
        ) {
            ActiveFilterChips(
                filter = display.state.filter,
                onChange = actions.onFilterChange,
                viewOptions = display.state.viewOptions,
                onViewOptionsChange = actions.onViewOptionsChange,
                availableTags = display.state.availableTags,
                scrollState = sectionState.filterControlScrollState,
                expandedDropdown = sectionState.expandedFilterDropdown,
                onExpandedDropdownChange = sectionState.onExpandedFilterDropdownChange,
                onTagLongClick = actions.onRequestDeleteTag,
                scrollToTagsChipRequest = sectionState.tagsChipScrollRequest,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .animateItem(
                            fadeInSpec = animSpecs.fadeIn,
                            placementSpec = animSpecs.placement,
                            fadeOutSpec = animSpecs.fadeOut,
                        ),
            )
        }
    }
    if (display.pendingNewNoteKind != null) {
        item(
            key = "__pending_new_note__",
            contentType = "pendingNewNote",
            span = StaggeredGridItemSpan.FullLine,
        ) {
            PendingNewNoteCard(
                kind = display.pendingNewNoteKind,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .animateItem(
                            fadeInSpec = animSpecs.fadeIn,
                            placementSpec = animSpecs.placement,
                            fadeOutSpec = animSpecs.fadeOut,
                        ),
            )
        }
    }
    if (showEmptyState) {
        item(
            key = "__empty_state__",
            contentType = "emptyState",
            span = StaggeredGridItemSpan.FullLine,
        ) {
            Box(
                modifier =
                    Modifier
                        .heightIn(min = emptyStateMinHeight)
                        .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                NotesEmptyState(
                    filter = display.state.filter,
                    totalUnfilteredNotes = display.state.totalActive,
                    onCreateNote = actions.onCreateNote,
                    onCreateList = actions.onCreateList,
                    showCreateActions = display.showSelectionActionBar,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 24.dp),
                )
            }
        }
        return
    }
    display.displayedItems.forEach { item ->
        item(
            key = homeListItemKey(item, display.duplicatedRowNoteIds),
            contentType =
                when (item) {
                    is HomeListItem.Header -> "header"
                    is HomeListItem.NoteRow -> "noteRow"
                },
            span =
                if (item is HomeListItem.Header) {
                    StaggeredGridItemSpan.FullLine
                } else {
                    null
                },
        ) {
            when (item) {
                is HomeListItem.Header ->
                    HomeHeaderItem(
                        item = item,
                        collapsedSectionKeys = sectionState.collapsedSectionKeys,
                        onCollapsedSectionKeysChange = sectionState.onCollapsedSectionKeysChange,
                        modifier =
                            Modifier.animateItem(
                                fadeInSpec = animSpecs.fadeIn,
                                placementSpec = animSpecs.placement,
                                fadeOutSpec = animSpecs.fadeOut,
                            ),
                    )

                is HomeListItem.NoteRow ->
                    HomeNoteRowItem(
                        item = item,
                        display = display,
                        actions = actions,
                        reveal = reveal,
                        interaction = interaction,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .animateItem(
                                    fadeInSpec = animSpecs.fadeIn,
                                    placementSpec = animSpecs.placement,
                                    fadeOutSpec = animSpecs.fadeOut,
                                ),
                    )
            }
        }
    }
    if (display.state.archivedMatches.isNotEmpty()) {
        item(
            key = "__archive_divider__",
            contentType = "sectionDivider",
            span = StaggeredGridItemSpan.FullLine,
        ) {
            SearchSectionPillDivider(
                label = stringResource(R.string.home_search_section_archive),
                count = display.state.archivedMatches.size,
                expanded = sectionState.archiveSectionExpanded,
                onToggle = sectionState.onToggleArchiveSection,
                muted = false,
                modifier =
                    Modifier.animateItem(
                        fadeInSpec = animSpecs.fadeIn,
                        placementSpec = animSpecs.placement,
                        fadeOutSpec = animSpecs.fadeOut,
                    ),
            )
        }
        if (sectionState.archiveSectionExpanded) {
            display.state.archivedMatches.forEach { note ->
                item(key = "arch:${note.note.id}", contentType = "archivedRow") {
                    StateBadgedNoteCard(
                        note = note,
                        model = remember(note) { note.toNoteCardUiModel() },
                        interaction = interaction,
                        onOpen = actions.onOpenNote,
                        onSwipeAction = actions.onSwipeAction,
                        badgeText = stringResource(R.string.home_search_section_badge_archive),
                        badgeStyle = SectionBadgeStyle.ARCHIVE,
                        reminderNotificationsAllowed = display.notificationsAllowed,
                        modifier =
                            Modifier.animateItem(
                                fadeInSpec = animSpecs.fadeIn,
                                placementSpec = animSpecs.placement,
                                fadeOutSpec = animSpecs.fadeOut,
                            ),
                    )
                }
            }
        }
    }
    if (display.state.trashedMatches.isNotEmpty()) {
        item(
            key = "__trash_divider__",
            contentType = "sectionDivider",
            span = StaggeredGridItemSpan.FullLine,
        ) {
            SearchSectionPillDivider(
                label = stringResource(R.string.home_search_section_trash),
                count = display.state.trashedMatches.size,
                expanded = sectionState.trashSectionExpanded,
                onToggle = sectionState.onToggleTrashSection,
                muted = true,
                modifier =
                    Modifier.animateItem(
                        fadeInSpec = animSpecs.fadeIn,
                        placementSpec = animSpecs.placement,
                        fadeOutSpec = animSpecs.fadeOut,
                    ),
            )
        }
        if (sectionState.trashSectionExpanded) {
            display.state.trashedMatches.forEach { note ->
                item(key = "trash:${note.note.id}", contentType = "trashedRow") {
                    StateBadgedNoteCard(
                        note = note,
                        model = remember(note) { note.toNoteCardUiModel() },
                        interaction = interaction,
                        onOpen = actions.onOpenNote,
                        onSwipeAction = actions.onSwipeAction,
                        badgeText = stringResource(R.string.home_search_section_badge_trash),
                        badgeStyle = SectionBadgeStyle.TRASH,
                        reminderNotificationsAllowed = display.notificationsAllowed,
                        modifier =
                            Modifier.animateItem(
                                fadeInSpec = animSpecs.fadeIn,
                                placementSpec = animSpecs.placement,
                                fadeOutSpec = animSpecs.fadeOut,
                            ),
                    )
                }
            }
        }
    }
}

private fun LazyListScope.linearListContent(
    display: HomeListDisplayState,
    actions: HomeListActions,
    sectionState: HomeListSectionState,
    reveal: HomeListRevealState,
    animSpecs: HomeListAnimSpecs,
    interaction: InteractionState,
    showFilterControls: Boolean,
    showEmptyState: Boolean,
    emptyStateMinHeight: Dp,
) {
    if (showFilterControls) {
        item(key = "__chips__", contentType = "chips") {
            ActiveFilterChips(
                filter = display.state.filter,
                onChange = actions.onFilterChange,
                viewOptions = display.state.viewOptions,
                onViewOptionsChange = actions.onViewOptionsChange,
                availableTags = display.state.availableTags,
                scrollState = sectionState.filterControlScrollState,
                expandedDropdown = sectionState.expandedFilterDropdown,
                onExpandedDropdownChange = sectionState.onExpandedFilterDropdownChange,
                onTagLongClick = actions.onRequestDeleteTag,
                scrollToTagsChipRequest = sectionState.tagsChipScrollRequest,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .animateItem(
                            fadeInSpec = animSpecs.fadeIn,
                            placementSpec = animSpecs.placement,
                            fadeOutSpec = animSpecs.fadeOut,
                        ),
            )
        }
    }
    // After the chips: the placeholder for a pane-mode new note belongs under
    // the filter row, like any other list entry.
    if (display.pendingNewNoteKind != null) {
        item(key = "__pending_new_note__", contentType = "pendingNewNote") {
            PendingNewNoteCard(
                kind = display.pendingNewNoteKind,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .animateItem(
                            fadeInSpec = animSpecs.fadeIn,
                            placementSpec = animSpecs.placement,
                            fadeOutSpec = animSpecs.fadeOut,
                        ),
            )
        }
    }
    if (showEmptyState) {
        item(key = "__empty_state__", contentType = "emptyState") {
            Box(
                modifier =
                    Modifier
                        .heightIn(min = emptyStateMinHeight)
                        .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                NotesEmptyState(
                    filter = display.state.filter,
                    totalUnfilteredNotes = display.state.totalActive,
                    onCreateNote = actions.onCreateNote,
                    onCreateList = actions.onCreateList,
                    showCreateActions = display.showSelectionActionBar,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 24.dp),
                )
            }
        }
        return
    }
    items(
        items = display.displayedItems,
        key = { item -> homeListItemKey(item, display.duplicatedRowNoteIds) },
        contentType = { item ->
            when (item) {
                is HomeListItem.Header -> "header"
                is HomeListItem.NoteRow -> "noteRow"
            }
        },
    ) { item ->
        when (item) {
            is HomeListItem.Header ->
                HomeHeaderItem(
                    item = item,
                    collapsedSectionKeys = sectionState.collapsedSectionKeys,
                    onCollapsedSectionKeysChange = sectionState.onCollapsedSectionKeysChange,
                    modifier =
                        Modifier.animateItem(
                            fadeInSpec = animSpecs.fadeIn,
                            placementSpec = animSpecs.placement,
                            fadeOutSpec = animSpecs.fadeOut,
                        ),
                )

            is HomeListItem.NoteRow ->
                HomeNoteRowItem(
                    item = item,
                    display = display,
                    actions = actions,
                    reveal = reveal,
                    interaction = interaction,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .animateItem(
                                fadeInSpec = animSpecs.fadeIn,
                                placementSpec = animSpecs.placement,
                                fadeOutSpec = animSpecs.fadeOut,
                            ),
                )
        }
    }
    // Archive section: collapsed pill divider, expands in place to reveal dimmed
    // cards tagged with an ARCHIVE badge. Only appears while a search is running
    // and archived notes match the query.
    if (display.state.archivedMatches.isNotEmpty()) {
        item(key = "__archive_divider__", contentType = "sectionDivider") {
            SearchSectionPillDivider(
                label = stringResource(R.string.home_search_section_archive),
                count = display.state.archivedMatches.size,
                expanded = sectionState.archiveSectionExpanded,
                onToggle = sectionState.onToggleArchiveSection,
                muted = false,
                modifier =
                    Modifier.animateItem(
                        fadeInSpec = animSpecs.fadeIn,
                        placementSpec = animSpecs.placement,
                        fadeOutSpec = animSpecs.fadeOut,
                    ),
            )
        }
        if (sectionState.archiveSectionExpanded) {
            items(
                items = display.state.archivedMatches,
                key = { note -> "arch:${note.note.id}" },
                contentType = { "archivedRow" },
            ) { note ->
                StateBadgedNoteCard(
                    note = note,
                    model = remember(note) { note.toNoteCardUiModel() },
                    interaction = interaction,
                    onOpen = actions.onOpenNote,
                    onSwipeAction = actions.onSwipeAction,
                    badgeText = stringResource(R.string.home_search_section_badge_archive),
                    badgeStyle = SectionBadgeStyle.ARCHIVE,
                    reminderNotificationsAllowed = display.notificationsAllowed,
                    modifier =
                        Modifier.animateItem(
                            fadeInSpec = animSpecs.fadeIn,
                            placementSpec = animSpecs.placement,
                            fadeOutSpec = animSpecs.fadeOut,
                        ),
                )
            }
        }
    }
    // Trash section: same pattern as Archive but rendered a shade quieter because
    // these notes are already on their way out.
    if (display.state.trashedMatches.isNotEmpty()) {
        item(key = "__trash_divider__", contentType = "sectionDivider") {
            SearchSectionPillDivider(
                label = stringResource(R.string.home_search_section_trash),
                count = display.state.trashedMatches.size,
                expanded = sectionState.trashSectionExpanded,
                onToggle = sectionState.onToggleTrashSection,
                muted = true,
                modifier =
                    Modifier.animateItem(
                        fadeInSpec = animSpecs.fadeIn,
                        placementSpec = animSpecs.placement,
                        fadeOutSpec = animSpecs.fadeOut,
                    ),
            )
        }
        if (sectionState.trashSectionExpanded) {
            items(
                items = display.state.trashedMatches,
                key = { note -> "trash:${note.note.id}" },
                contentType = { "trashedRow" },
            ) { note ->
                StateBadgedNoteCard(
                    note = note,
                    model = remember(note) { note.toNoteCardUiModel() },
                    interaction = interaction,
                    onOpen = actions.onOpenNote,
                    onSwipeAction = actions.onSwipeAction,
                    badgeText = stringResource(R.string.home_search_section_badge_trash),
                    badgeStyle = SectionBadgeStyle.TRASH,
                    reminderNotificationsAllowed = display.notificationsAllowed,
                    modifier =
                        Modifier.animateItem(
                            fadeInSpec = animSpecs.fadeIn,
                            placementSpec = animSpecs.placement,
                            fadeOutSpec = animSpecs.fadeOut,
                        ),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun StickyDeleteTagSnackbar(
    tagName: String?,
    onCancel: () -> Unit,
    onDelete: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var displayedTag by rememberSaveable { mutableStateOf(tagName) }
    if (tagName != null) {
        displayedTag = tagName
    }
    val fadeInSpec = reducedMotionAwareSpec(MaterialTheme.motionScheme.defaultEffectsSpec<Float>())
    val fadeOutSpec = reducedMotionAwareSpec(MaterialTheme.motionScheme.fastEffectsSpec<Float>())
    val slideInSpec = reducedMotionAwareSpec(MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>())
    val slideOutSpec = reducedMotionAwareSpec(MaterialTheme.motionScheme.fastSpatialSpec<IntOffset>())

    AnimatedVisibility(
        visible = tagName != null,
        enter = fadeIn(animationSpec = fadeInSpec) + slideInVertically(animationSpec = slideInSpec) { it / 2 },
        exit = fadeOut(animationSpec = fadeOutSpec) + slideOutVertically(animationSpec = slideOutSpec) { it / 2 },
        modifier = modifier,
    ) {
        val activeTag = displayedTag ?: return@AnimatedVisibility
        Snackbar(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            contentColor = MaterialTheme.colorScheme.onSurface,
            action = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    RememberTextButton(onClick = onCancel) {
                        Text(
                            text = stringResource(R.string.common_cancel),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    RememberTextButton(onClick = { onDelete(activeTag) }) {
                        Text(
                            text = stringResource(R.string.tag_editor_delete_action),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            },
        ) {
            Text(
                text = stringResource(R.string.tag_delete_snackbar_message, activeTag),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun HomeSearchBackHandler(
    enabled: Boolean,
    onClearSearch: () -> Unit,
) {
    val isImeVisible = if (enabled) WindowInsets.ime.getBottom(LocalDensity.current) > 0 else false
    androidx.activity.compose.BackHandler(
        enabled = enabled && !isImeVisible,
        onBack = onClearSearch,
    )
}
