package dev.bikram.remember.ui.nav

import androidx.activity.ComponentActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDragHandle
import androidx.compose.material3.VerticalDragHandleDefaults
import androidx.compose.material3.adaptive.layout.AnimatedPane
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffold
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffoldRole
import androidx.compose.material3.adaptive.layout.PaneExpansionState
import androidx.compose.material3.adaptive.layout.PaneExpansionStateKey
import androidx.compose.material3.adaptive.layout.PaneScaffoldDirective
import androidx.compose.material3.adaptive.layout.ThreePaneScaffoldScope
import androidx.compose.material3.adaptive.layout.rememberPaneExpansionState
import androidx.compose.material3.adaptive.navigation.rememberListDetailPaneScaffoldNavigator
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import dagger.hilt.android.EntryPointAccessors
import dev.bikram.remember.R
import dev.bikram.remember.data.InteractionPrefs
import dev.bikram.remember.data.NoteKind
import dev.bikram.remember.data.NoteWithItems
import dev.bikram.remember.di.SettingsDependenciesEntryPoint
import dev.bikram.remember.ui.common.AppBottomSheet
import dev.bikram.remember.ui.common.RememberMaterialRoundedSymbol
import dev.bikram.remember.ui.common.isLandscape
import dev.bikram.remember.ui.common.isSmallLandscape
import dev.bikram.remember.ui.components.RememberButton
import dev.bikram.remember.ui.components.RememberFilledTonalButton
import dev.bikram.remember.ui.components.RememberFloatingActionButton
import dev.bikram.remember.ui.components.RememberOutlinedButton
import dev.bikram.remember.ui.components.RememberTextButton
import dev.bikram.remember.ui.edit.EditListRoute
import dev.bikram.remember.ui.edit.EditNoteRoute
import dev.bikram.remember.ui.feedback.appClickable
import dev.bikram.remember.ui.help.HelpScreen
import dev.bikram.remember.ui.help.HelpViewModel
import dev.bikram.remember.ui.history.HistoryRoute
import dev.bikram.remember.ui.history.HistorySection
import dev.bikram.remember.ui.history.HistoryViewModel
import dev.bikram.remember.ui.home.BulkTagSheet
import dev.bikram.remember.ui.home.HomeListItem
import dev.bikram.remember.ui.home.HomeRoute
import dev.bikram.remember.ui.home.HomeViewModel
import dev.bikram.remember.ui.home.buildBulkTagCoverage
import dev.bikram.remember.ui.main.NotesCreateFabMenu
import dev.bikram.remember.ui.settings.AboutSection
import dev.bikram.remember.ui.settings.DevOptionsRoute
import dev.bikram.remember.ui.settings.RememberUpdateViewModel
import dev.bikram.remember.ui.settings.SettingsRoute
import dev.bikram.remember.ui.settings.SettingsSectionKey
import dev.bikram.remember.ui.settings.settingsPaneSections
import dev.bikram.remember.ui.settings.settingsSectionKeyForHighlight
import dev.bikram.remember.ui.theme.LiquidGlassBackdropHost
import dev.bikram.remember.ui.theme.LocalIsDark
import dev.bikram.remember.ui.theme.LocalLiquidGlass
import dev.bikram.remember.ui.theme.LocalLiquidGlassBackdrop
import dev.bikram.remember.ui.theme.LocalUseGradient
import dev.bikram.remember.ui.theme.reducedMotionAwareSpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

private const val NEW_NOTE_DETAIL_ID = -10L
private const val NEW_LIST_DETAIL_ID = -11L

@Composable
fun NotesTwoPaneRoute(
    paneScaffoldDirective: PaneScaffoldDirective,
    interactionPrefs: InteractionPrefs,
    appScope: CoroutineScope,
    closeRevealRequest: Int,
    onOpenIntro: () -> Unit,
    onImportGoogleTasks: () -> Unit,
    onOpenNoteInSinglePane: (NoteWithItems, Boolean, String?) -> Unit,
    onCreateNoteInSinglePane: () -> Unit,
    onCreateListInSinglePane: () -> Unit,
    onRegisterCreateNoteInPane: ((() -> Unit)?) -> Unit,
    onRegisterCreateListInPane: ((() -> Unit)?) -> Unit,
) {
    val navigator =
        rememberListDetailPaneScaffoldNavigator<Long>(
            scaffoldDirective = paneScaffoldDirective,
        )
    val isMultiPane = navigator.scaffoldDirective.maxHorizontalPartitions > 1
    val isLandscape = isLandscape()

    if (!isMultiPane) {
        HomeRoute(
            interactionPrefs = interactionPrefs,
            closeRevealRequest = closeRevealRequest,
            onOpenNote = onOpenNoteInSinglePane,
            onCreateNote = onCreateNoteInSinglePane,
            onCreateList = onCreateListInSinglePane,
        )
        return
    }

    val viewModel: HomeViewModel = hiltViewModel()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var activeDetailId by rememberSaveable { mutableStateOf<Long?>(null) }
    var activeDetailKind by rememberSaveable { mutableStateOf(NoteKind.NOTE) }
    var activeDetailForceEdit by rememberSaveable { mutableStateOf(false) }
    var activeDetailSearchQuery by rememberSaveable { mutableStateOf<String?>(null) }
    var previousDetailIdBeforeNew by rememberSaveable { mutableStateOf<Long?>(null) }
    var pendingSavedNoteId by rememberSaveable { mutableStateOf<Long?>(null) }
    var tagSheetOpen by rememberSaveable { mutableStateOf(false) }
    var createFabExpanded by rememberSaveable { mutableStateOf(false) }
    var selectableVisibleNoteIds by remember { mutableStateOf(emptySet<Long>()) }
    val visibleNotes =
        remember(state.items) {
            state.items.mapNotNull { item ->
                (item as? HomeListItem.NoteRow)?.note
            }
        }
    // Archived/trashed search hits live outside state.items but are tappable in the
    // list pane, so the detail pane must be allowed to keep hosting them.
    val searchShelfIds =
        remember(state.archivedMatches, state.trashedMatches) {
            buildSet {
                state.archivedMatches.forEach { match -> add(match.note.id) }
                state.trashedMatches.forEach { match -> add(match.note.id) }
            }
        }

    fun showNoteInDetailPane(
        note: NoteWithItems,
        forceEdit: Boolean = false,
        searchQuery: String? = null,
    ) {
        activeDetailId = note.note.id
        activeDetailKind = note.note.kind
        activeDetailForceEdit = forceEdit
        activeDetailSearchQuery = searchQuery?.trim()?.takeIf { it.isNotEmpty() }
        previousDetailIdBeforeNew = null
        pendingSavedNoteId = null
        scope.launch {
            navigator.navigateTo(ListDetailPaneScaffoldRole.Detail, note.note.id)
        }
    }

    fun showNewDetailPane(kind: NoteKind) {
        previousDetailIdBeforeNew = activeDetailId
        activeDetailKind = kind
        activeDetailForceEdit = false
        activeDetailSearchQuery = null
        activeDetailId =
            when (kind) {
                NoteKind.NOTE -> NEW_NOTE_DETAIL_ID
                NoteKind.LIST -> NEW_LIST_DETAIL_ID
            }
        scope.launch {
            navigator.navigateTo(ListDetailPaneScaffoldRole.Detail, activeDetailId)
        }
    }

    DisposableEffect(onRegisterCreateNoteInPane, onRegisterCreateListInPane) {
        onRegisterCreateNoteInPane { showNewDetailPane(NoteKind.NOTE) }
        onRegisterCreateListInPane { showNewDetailPane(NoteKind.LIST) }
        onDispose {
            onRegisterCreateNoteInPane(null)
            onRegisterCreateListInPane(null)
        }
    }

    fun closePendingNewDetail() {
        val visibleIds = visibleNotes.map { note -> note.note.id }
        val fallbackId =
            when {
                previousDetailIdBeforeNew != null && previousDetailIdBeforeNew in visibleIds -> previousDetailIdBeforeNew
                visibleNotes.isNotEmpty() -> visibleNotes.first().note.id
                else -> null
            }
        val fallbackNote = visibleNotes.firstOrNull { note -> note.note.id == fallbackId }
        previousDetailIdBeforeNew = null
        activeDetailId = fallbackId
        activeDetailKind = fallbackNote?.note?.kind ?: NoteKind.NOTE
        scope.launch {
            if (fallbackId == null) {
                navigator.navigateBack()
            } else {
                navigator.navigateTo(ListDetailPaneScaffoldRole.Detail, fallbackId)
            }
        }
    }

    val liveSearchQuery =
        state.filter.text
            .trim()
            .takeIf { it.isNotEmpty() }
    LaunchedEffect(liveSearchQuery) {
        activeDetailSearchQuery = liveSearchQuery
    }

    // No event collector here: the HomeRoute hosted in the list pane shares this
    // ViewModel and already handles OpenNote (via onOpenNote) and bulk-action
    // snackbars. A second collector would double-handle every event.

    LaunchedEffect(state.inSelectionMode) {
        if (state.inSelectionMode) {
            createFabExpanded = false
        }
    }

    LaunchedEffect(visibleNotes, activeDetailId, searchShelfIds) {
        val visibleIds = visibleNotes.map { note -> note.note.id }
        val currentDetailId = activeDetailId
        if (pendingSavedNoteId != null && pendingSavedNoteId in visibleIds) {
            pendingSavedNoteId = null
            previousDetailIdBeforeNew = null
        }
        val targetNote =
            when {
                currentDetailId == NEW_NOTE_DETAIL_ID || currentDetailId == NEW_LIST_DETAIL_ID -> null
                currentDetailId != null && currentDetailId == pendingSavedNoteId -> null
                currentDetailId != null -> visibleNotes.firstOrNull { note -> note.note.id == currentDetailId }
                else -> visibleNotes.firstOrNull()
            }
        if (targetNote != null && targetNote.note.id != currentDetailId) {
            activeDetailId = targetNote.note.id
            activeDetailKind = targetNote.note.kind
            navigator.navigateTo(ListDetailPaneScaffoldRole.Detail, targetNote.note.id)
        } else if (currentDetailId != null &&
            currentDetailId > 0 &&
            // A just-saved note may not have landed in the Room flow yet; don't treat
            // it as deleted and steal its selection.
            currentDetailId != pendingSavedNoteId &&
            currentDetailId !in visibleIds &&
            // Archived/trashed search hits stay hosted while their list rows exist.
            currentDetailId !in searchShelfIds
        ) {
            val fallbackNote = visibleNotes.firstOrNull()
            activeDetailId = fallbackNote?.note?.id
            activeDetailKind = fallbackNote?.note?.kind ?: NoteKind.NOTE
            if (fallbackNote != null) {
                navigator.navigateTo(ListDetailPaneScaffoldRole.Detail, fallbackNote.note.id)
            } else {
                navigator.navigateBack()
            }
        }
    }

    val paneSplit =
        rememberFlatScreenFreeDragPaneSplit(
            directive = navigator.scaffoldDirective,
        )
    ListDetailPaneScaffold(
        directive = navigator.scaffoldDirective,
        scaffoldState = navigator.scaffoldState,
        listPane = {
            AnimatedPane {
                TwoPaneListPaneWithBackdrop(
                    content = {
                        HomeRoute(
                            interactionPrefs = interactionPrefs,
                            closeRevealRequest = closeRevealRequest,
                            onOpenNote = { note, forceEdit, searchQuery -> showNoteInDetailPane(note, forceEdit, searchQuery) },
                            onCreateNote = { showNewDetailPane(NoteKind.NOTE) },
                            onCreateList = { showNewDetailPane(NoteKind.LIST) },
                            activeNoteId = activeDetailId?.takeIf { it > 0L },
                            pendingNewNoteKind =
                                when (activeDetailId) {
                                    NEW_NOTE_DETAIL_ID -> NoteKind.NOTE
                                    NEW_LIST_DETAIL_ID -> NoteKind.LIST
                                    else -> null
                                },
                            showSelectionActionBar = false,
                            onSelectableVisibleIdsChanged = { noteIds ->
                                selectableVisibleNoteIds = noteIds
                            },
                        )
                    },
                    overlay = {
                        // Touch catcher under the FAB menu: tapping the list while the speed
                        // dial is open collapses it instead of activating the tap target,
                        // matching the phone scrim in MainTabScaffold.
                        if (createFabExpanded && !state.inSelectionMode) {
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .appClickable(onClick = { createFabExpanded = false }),
                            )
                        }
                        AnimatedVisibility(
                            visible = !state.inSelectionMode,
                            enter =
                                scaleIn(
                                    initialScale = 0.8f,
                                    animationSpec = reducedMotionAwareSpec(MaterialTheme.motionScheme.defaultSpatialSpec()),
                                ) + fadeIn(reducedMotionAwareSpec(MaterialTheme.motionScheme.defaultEffectsSpec())),
                            exit =
                                scaleOut(
                                    targetScale = 0.8f,
                                    animationSpec = reducedMotionAwareSpec(MaterialTheme.motionScheme.fastSpatialSpec()),
                                ) + fadeOut(reducedMotionAwareSpec(MaterialTheme.motionScheme.fastEffectsSpec())),
                            modifier =
                                Modifier
                                    .align(Alignment.BottomEnd)
                                    // FloatingActionButtonMenu pads its button 16dp from the
                                    // wrapper's edges; 4dp lands the FAB element on the same
                                    // 20dp baseline as the History/Settings pane FABs.
                                    .padding(
                                        end = 4.dp,
                                        bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + (if (isLandscape) 0.dp else 4.dp),
                                    ),
                        ) {
                            NotesListPaneFabMenu(
                                expanded = createFabExpanded,
                                onExpandedChange = { expanded -> createFabExpanded = expanded },
                                onImportGoogleTasks = onImportGoogleTasks,
                                onCreateList = { showNewDetailPane(NoteKind.LIST) },
                                onCreateNote = { showNewDetailPane(NoteKind.NOTE) },
                            )
                        }
                    },
                )
            }
        },
        detailPane = {
            AnimatedPane {
                val selectedDetailId = activeDetailId
                Box(Modifier.fillMaxSize()) {
                    if (state.selectedIds.isNotEmpty()) {
                        NotesSelectionActionPane(
                            selectedCount = state.selectedIds.count { noteId -> noteId in selectableVisibleNoteIds },
                            totalVisibleCount = selectableVisibleNoteIds.size,
                            onSelectAll = {
                                viewModel.selectNotes(selectableVisibleNoteIds)
                            },
                            onClearSelection = viewModel::clearSelection,
                            onTagSelected = { tagSheetOpen = true },
                            onPinSelected = viewModel::pinSelected,
                            pinEnabled = state.canPinSelected,
                            onStarSelected = viewModel::starSelected,
                            starEnabled = state.canStarSelected,
                            onMarkDoneSelected = viewModel::markSelectedDone,
                            onArchiveSelected = viewModel::archiveSelected,
                            onTrashSelected = viewModel::trashSelected,
                        )
                    } else if (selectedDetailId == null ||
                        // Never trust activeDetailId alone: the pane may only host notes
                        // still reachable from the list pane (active rows, search shelf
                        // hits), placeholders, or a just-saved note awaiting the Room
                        // emission. Anything else (e.g. a note that was bulk-archived
                        // while open) immediately falls back to the empty state instead
                        // of lingering on screen.
                        !(
                            selectedDetailId < 0L ||
                                selectedDetailId == pendingSavedNoteId ||
                                selectedDetailId in searchShelfIds ||
                                visibleNotes.any { note -> note.note.id == selectedDetailId }
                        )
                    ) {
                        AboutEmptyDetailPane(onOpenIntro = onOpenIntro)
                    } else {
                        NoteDetailPaneHost(
                            detailId = selectedDetailId,
                            detailKind = activeDetailKind,
                            forceEdit = activeDetailForceEdit,
                            initialSearchQuery = activeDetailSearchQuery,
                            appScope = appScope,
                            onPersistedNoteId = { noteId, kind ->
                                if (activeDetailId == NEW_NOTE_DETAIL_ID ||
                                    activeDetailId == NEW_LIST_DETAIL_ID ||
                                    activeDetailId != noteId
                                ) {
                                    activeDetailId = noteId
                                    activeDetailKind = kind
                                    pendingSavedNoteId = noteId
                                    previousDetailIdBeforeNew = null
                                    scope.launch {
                                        navigator.navigateTo(ListDetailPaneScaffoldRole.Detail, noteId)
                                    }
                                }
                            },
                            onBack = {
                                // Read activeDetailId live: a save-and-back reports the persisted
                                // id (switching the selection) before this runs, and the pending
                                // placeholder must only be closed when nothing was saved.
                                if (activeDetailId == NEW_NOTE_DETAIL_ID || activeDetailId == NEW_LIST_DETAIL_ID) {
                                    closePendingNewDetail()
                                }
                            },
                        )
                    }
                    // Companion touch catcher: taps in the detail pane also collapse the
                    // open speed dial instead of reaching the editor.
                    if (createFabExpanded && !state.inSelectionMode) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .appClickable(onClick = { createFabExpanded = false }),
                        )
                    }
                }
            }
        },
        modifier =
            Modifier
                .fillMaxSize()
                .onSizeChanged { size -> paneSplit.layoutState.scaffoldWidthPx = size.width },
        paneExpansionState = paneSplit.expansionState,
        paneExpansionDragHandle =
            if (paneSplit.allowDraggableSplit) {
                { expansionState ->
                    TwoPaneDragHandle(
                        paneExpansionState = expansionState,
                        onHandleCenterXChanged = { centerX -> paneSplit.layoutState.handleCenterXPx = centerX },
                    )
                }
            } else {
                null
            },
    )

    if (tagSheetOpen) {
        val bulkTagCoverage =
            remember(visibleNotes, state.availableTags, state.selectedIds) {
                buildBulkTagCoverage(
                    availableTags = state.availableTags,
                    selectedNoteTags =
                        visibleNotes
                            .filter { note -> note.note.id in state.selectedIds }
                            .map { note -> note.note.tags },
                )
            }
        BulkTagSheet(
            tagCoverage = bulkTagCoverage,
            selectedNoteCount = state.selectedIds.size,
            onApply = viewModel::applyTagsToSelection,
            onDismiss = { tagSheetOpen = false },
        )
    }
}

@Composable
fun SettingsTwoPaneRoute(
    paneScaffoldDirective: PaneScaffoldDirective,
    onOpenIntro: () -> Unit,
    onOpenHelp: () -> Unit,
    onOpenDevOptions: () -> Unit,
    updateVm: RememberUpdateViewModel,
    onUpdateCheckStarted: () -> Unit,
    onShareApp: () -> Unit,
    highlightSectionKey: String?,
    onHighlightHandled: () -> Unit,
    helpVm: HelpViewModel = hiltViewModel(),
) {
    val navigator =
        rememberListDetailPaneScaffoldNavigator<String>(
            scaffoldDirective = paneScaffoldDirective,
        )
    val isMultiPane = navigator.scaffoldDirective.maxHorizontalPartitions > 1
    val isLandscape = isLandscape()
    val isSmallLandscape = isSmallLandscape()

    if (!isMultiPane) {
        SettingsRoute(
            onOpenIntro = onOpenIntro,
            onOpenHelp = onOpenHelp,
            onOpenDevOptions = onOpenDevOptions,
            updateVm = updateVm,
            onUpdateCheckStarted = onUpdateCheckStarted,
            highlightSectionKey = highlightSectionKey,
            onHighlightHandled = onHighlightHandled,
        )
        return
    }

    val context = LocalContext.current
    val settingsDependencies =
        remember(context) {
            EntryPointAccessors.fromApplication(
                context.applicationContext,
                SettingsDependenciesEntryPoint::class.java,
            )
        }
    val devModePrefs = settingsDependencies.devModePrefs()
    val devModeEnabled by devModePrefs.isEnabled.collectAsStateWithLifecycle(initialValue = false)
    val scope = rememberCoroutineScope()
    var selectedSectionKey by rememberSaveable { mutableStateOf(SettingsSectionKey.Appearance) }

    fun showSection(sectionKey: SettingsSectionKey) {
        selectedSectionKey = sectionKey
        scope.launch {
            navigator.navigateTo(ListDetailPaneScaffoldRole.Detail, sectionKey.routeKey)
        }
    }

    LaunchedEffect(highlightSectionKey) {
        val sectionKey = settingsSectionKeyForHighlight(highlightSectionKey) ?: return@LaunchedEffect
        showSection(sectionKey)
    }
    LaunchedEffect(devModeEnabled, selectedSectionKey) {
        if (!devModeEnabled && selectedSectionKey == SettingsSectionKey.DevOptions) {
            showSection(SettingsSectionKey.About)
        }
    }

    val paneSplit =
        rememberFlatScreenFreeDragPaneSplit(
            directive = navigator.scaffoldDirective,
        )
    ListDetailPaneScaffold(
        directive = navigator.scaffoldDirective,
        scaffoldState = navigator.scaffoldState,
        listPane = {
            AnimatedPane {
                TwoPaneListPaneWithBackdrop(
                    content = {
                        SettingsSectionListPane(
                            selectedSectionKey = selectedSectionKey,
                            developerOptionsEnabled = devModeEnabled,
                            onSectionSelected = ::showSection,
                        )
                    },
                    overlay = {
                        SimplePaneFab(
                            symbolName = "share",
                            description = stringResource(R.string.main_menu_share_app),
                            enabled = true,
                            iconSize = if (isSmallLandscape) 22.dp else 26.dp,
                            onClick = onShareApp,
                            modifier =
                                Modifier
                                    .align(Alignment.BottomEnd)
                                    .navigationBarsPadding()
                                    .padding(
                                        end = 20.dp,
                                        bottom = if (isSmallLandscape) 10.dp else 20.dp,
                                    ),
                        )
                    },
                )
            }
        },
        detailPane = {
            AnimatedPane {
                Box(Modifier.fillMaxSize()) {
                    when (selectedSectionKey) {
                        SettingsSectionKey.Help -> {
                            HelpScreen(
                                onBack = { showSection(SettingsSectionKey.About) },
                                onOpenAppSection = { sectionKey ->
                                    settingsSectionKeyForHighlight(sectionKey)?.let(::showSection)
                                },
                                helpVm = helpVm,
                                showNavigateBack = false,
                                suppressBlur = true,
                            )
                        }

                        SettingsSectionKey.DevOptions -> {
                            DevOptionsRoute(
                                onBack = { showSection(SettingsSectionKey.About) },
                                showNavigateBack = false,
                            )
                        }

                        else -> {
                            SettingsRoute(
                                onOpenIntro = onOpenIntro,
                                onOpenHelp = { showSection(SettingsSectionKey.Help) },
                                onOpenDevOptions = {
                                    showSection(SettingsSectionKey.DevOptions)
                                },
                                updateVm = updateVm,
                                onUpdateCheckStarted = onUpdateCheckStarted,
                                selectedSectionKey = selectedSectionKey,
                                showTopActions = false,
                                showSectionHeaders = false,
                                showAboutHeaderTitle = false,
                                highlightSectionKey = highlightSectionKey,
                                onHighlightHandled = onHighlightHandled,
                            )
                        }
                    }
                }
            }
        },
        modifier =
            Modifier
                .fillMaxSize()
                .onSizeChanged { size -> paneSplit.layoutState.scaffoldWidthPx = size.width },
        paneExpansionState = paneSplit.expansionState,
        paneExpansionDragHandle =
            if (paneSplit.allowDraggableSplit) {
                { expansionState ->
                    TwoPaneDragHandle(
                        paneExpansionState = expansionState,
                        onHandleCenterXChanged = { centerX -> paneSplit.layoutState.handleCenterXPx = centerX },
                    )
                }
            } else {
                null
            },
    )
}

@Composable
fun HistoryTwoPaneRoute(
    paneScaffoldDirective: PaneScaffoldDirective,
    interactionPrefs: InteractionPrefs,
    appScope: CoroutineScope,
    onOpenIntro: () -> Unit,
    section: HistorySection,
    onSectionChange: (HistorySection) -> Unit,
    onVisibleItemCountChange: (Int) -> Unit,
    onOpenNoteInSinglePane: (NoteWithItems, Boolean) -> Unit,
) {
    val navigator =
        rememberListDetailPaneScaffoldNavigator<Long>(
            scaffoldDirective = paneScaffoldDirective,
        )
    val isMultiPane = navigator.scaffoldDirective.maxHorizontalPartitions > 1
    val isLandscape = isLandscape()

    if (!isMultiPane) {
        HistoryRoute(
            interactionPrefs = interactionPrefs,
            section = section,
            onSectionChange = onSectionChange,
            onVisibleItemCountChange = onVisibleItemCountChange,
            onOpenNote = onOpenNoteInSinglePane,
        )
        return
    }

    val viewModel: HistoryViewModel = hiltViewModel()
    val archived by viewModel.archivedItems.collectAsStateWithLifecycle()
    val trashed by viewModel.trashedItems.collectAsStateWithLifecycle()
    val selectedIds by viewModel.selectedIds.collectAsStateWithLifecycle()
    val visibleNotes =
        when (section) {
            HistorySection.ARCHIVE -> archived
            HistorySection.TRASH -> trashed
        }
    val scope = rememberCoroutineScope()
    var activeDetailId by rememberSaveable { mutableStateOf<Long?>(null) }
    var activeDetailKind by rememberSaveable { mutableStateOf(NoteKind.NOTE) }
    var activeDetailForceEdit by rememberSaveable { mutableStateOf(false) }
    var clearTrashOpen by rememberSaveable { mutableStateOf(false) }
    var moveArchiveToTrashOpen by rememberSaveable { mutableStateOf(false) }
    var bulkDeleteForeverOpen by rememberSaveable { mutableStateOf(false) }

    fun showNoteInDetailPane(
        note: NoteWithItems,
        forceEdit: Boolean = false,
    ) {
        activeDetailId = note.note.id
        activeDetailKind = note.note.kind
        activeDetailForceEdit = forceEdit
        scope.launch {
            navigator.navigateTo(ListDetailPaneScaffoldRole.Detail, note.note.id)
        }
    }

    // No event collector here: the HistoryRoute hosted in the list pane shares this
    // ViewModel and already shows the bulk-action snackbar. A second collector would
    // show every snackbar twice.

    LaunchedEffect(section) {
        activeDetailId = null
    }

    LaunchedEffect(visibleNotes, activeDetailId) {
        val visibleIds = visibleNotes.map { note -> note.note.id }
        val currentDetailId = activeDetailId
        val targetNote =
            when {
                currentDetailId != null -> visibleNotes.firstOrNull { note -> note.note.id == currentDetailId }
                else -> visibleNotes.firstOrNull()
            }
        if (targetNote != null && targetNote.note.id != currentDetailId) {
            activeDetailId = targetNote.note.id
            activeDetailKind = targetNote.note.kind
            navigator.navigateTo(ListDetailPaneScaffoldRole.Detail, targetNote.note.id)
        } else if (currentDetailId != null && currentDetailId !in visibleIds) {
            val fallbackNote = visibleNotes.firstOrNull()
            activeDetailId = fallbackNote?.note?.id
            activeDetailKind = fallbackNote?.note?.kind ?: NoteKind.NOTE
            if (fallbackNote != null) {
                navigator.navigateTo(ListDetailPaneScaffoldRole.Detail, fallbackNote.note.id)
            } else {
                navigator.navigateBack()
            }
        }
    }

    val paneSplit =
        rememberFlatScreenFreeDragPaneSplit(
            directive = navigator.scaffoldDirective,
        )
    ListDetailPaneScaffold(
        directive = navigator.scaffoldDirective,
        scaffoldState = navigator.scaffoldState,
        listPane = {
            AnimatedPane {
                TwoPaneListPaneWithBackdrop(
                    content = {
                        HistoryRoute(
                            interactionPrefs = interactionPrefs,
                            section = section,
                            onSectionChange = onSectionChange,
                            onVisibleItemCountChange = onVisibleItemCountChange,
                            onOpenNote = { note, forceEdit -> showNoteInDetailPane(note, forceEdit) },
                            activeNoteId = activeDetailId,
                            showSelectionActionBar = false,
                        )
                    },
                    overlay = {
                        val isSmallLandscape = isSmallLandscape()
                        val shouldShowPaneFab =
                            selectedIds.isEmpty() &&
                                if (isSmallLandscape) {
                                    visibleNotes.isNotEmpty()
                                } else {
                                    true
                                }
                        AnimatedVisibility(
                            visible = shouldShowPaneFab,
                            enter =
                                scaleIn(
                                    initialScale = 0.8f,
                                    animationSpec = reducedMotionAwareSpec(MaterialTheme.motionScheme.defaultSpatialSpec()),
                                ) + fadeIn(reducedMotionAwareSpec(MaterialTheme.motionScheme.defaultEffectsSpec())),
                            exit =
                                scaleOut(
                                    targetScale = 0.8f,
                                    animationSpec = reducedMotionAwareSpec(MaterialTheme.motionScheme.fastSpatialSpec()),
                                ) + fadeOut(reducedMotionAwareSpec(MaterialTheme.motionScheme.fastEffectsSpec())),
                            modifier =
                                Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(
                                        end = 20.dp,
                                        bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + (if (isLandscape) 10.dp else 20.dp),
                                    ),
                        ) {
                            HistoryPaneFab(
                                section = section,
                                visibleItemCount = visibleNotes.size,
                                useCompactIcon = isSmallLandscape,
                                onMoveArchiveToTrashRequest = { moveArchiveToTrashOpen = true },
                                onClearTrashRequest = { clearTrashOpen = true },
                            )
                        }
                    },
                )
            }
        },
        detailPane = {
            AnimatedPane {
                val selectedDetailId = activeDetailId
                if (selectedIds.isNotEmpty()) {
                    HistorySelectionActionPane(
                        section = section,
                        selectedCount = selectedIds.size,
                        totalVisibleCount = visibleNotes.size,
                        onSelectAll = {
                            viewModel.selectNotes(visibleNotes.map { note -> note.note.id }.toSet())
                        },
                        onClearSelection = viewModel::clearSelection,
                        onRestoreSelected = viewModel::restoreSelected,
                        onArchiveSelected = viewModel::archiveSelectedFromTrash,
                        onUnarchiveSelected = viewModel::unarchiveSelected,
                        onTrashSelected = viewModel::moveSelectedArchivedToTrash,
                        // Permanent delete is gated by the confirmation sheet below, matching
                        // the single-pane action bar.
                        onDeleteForeverSelected = { bulkDeleteForeverOpen = true },
                    )
                } else if (selectedDetailId == null ||
                    // Same guard as the Notes route: only host notes still present in the
                    // current section so bulk restore/delete can't leave a stale editor.
                    visibleNotes.none { note -> note.note.id == selectedDetailId }
                ) {
                    AboutEmptyDetailPane(onOpenIntro = onOpenIntro)
                } else {
                    NoteDetailPaneHost(
                        detailId = selectedDetailId,
                        detailKind = activeDetailKind,
                        forceEdit = activeDetailForceEdit,
                        appScope = appScope,
                        onPersistedNoteId = { noteId, kind ->
                            if (activeDetailId != noteId) {
                                activeDetailId = noteId
                                activeDetailKind = kind
                                scope.launch {
                                    navigator.navigateTo(ListDetailPaneScaffoldRole.Detail, noteId)
                                }
                            }
                        },
                        onBack = {},
                    )
                }
            }
        },
        modifier =
            Modifier
                .fillMaxSize()
                .onSizeChanged { size -> paneSplit.layoutState.scaffoldWidthPx = size.width },
        paneExpansionState = paneSplit.expansionState,
        paneExpansionDragHandle =
            if (paneSplit.allowDraggableSplit) {
                { expansionState ->
                    TwoPaneDragHandle(
                        paneExpansionState = expansionState,
                        onHandleCenterXChanged = { centerX -> paneSplit.layoutState.handleCenterXPx = centerX },
                    )
                }
            } else {
                null
            },
    )

    if (clearTrashOpen) {
        AppBottomSheet(
            title = stringResource(R.string.main_empty_trash_title),
            subtitle = stringResource(R.string.main_empty_trash_subtitle),
            onDismiss = { clearTrashOpen = false },
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 0.dp),
            subtitleSpacing = 12.dp,
            actions = {
                RememberTextButton(onClick = { clearTrashOpen = false }) { Text(stringResource(R.string.common_cancel)) }
                RememberTextButton(
                    onClick = {
                        clearTrashOpen = false
                        viewModel.emptyTrash()
                    },
                ) {
                    Text(stringResource(R.string.common_empty))
                }
            },
        ) {
            // No body content - subtitle covers the warning.
        }
    }

    if (bulkDeleteForeverOpen) {
        // Mirrors the single-pane action bar's confirmation so two-pane mode never
        // permanently deletes without asking.
        AppBottomSheet(
            title = stringResource(R.string.bulk_delete_forever_confirm_title),
            subtitle = stringResource(R.string.bulk_delete_forever_confirm_subtitle),
            onDismiss = { bulkDeleteForeverOpen = false },
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 0.dp),
            subtitleSpacing = 12.dp,
            actions = {
                RememberTextButton(onClick = { bulkDeleteForeverOpen = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
                RememberTextButton(
                    onClick = {
                        bulkDeleteForeverOpen = false
                        viewModel.deleteSelectedForever()
                    },
                ) {
                    Text(stringResource(R.string.edit_bottom_bar_delete_forever))
                }
            },
        ) {
            // The subtitle covers the warning fully; no extra body content.
        }
    }

    if (moveArchiveToTrashOpen) {
        AppBottomSheet(
            title = stringResource(R.string.main_move_archive_to_trash_title),
            subtitle = stringResource(R.string.main_move_archive_to_trash_subtitle),
            onDismiss = { moveArchiveToTrashOpen = false },
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 0.dp),
            subtitleSpacing = 12.dp,
            actions = {
                RememberTextButton(onClick = { moveArchiveToTrashOpen = false }) { Text(stringResource(R.string.common_cancel)) }
                RememberTextButton(
                    onClick = {
                        moveArchiveToTrashOpen = false
                        viewModel.moveAllArchivedToTrash()
                    },
                ) {
                    Text(stringResource(R.string.edit_bottom_bar_trash))
                }
            },
        ) {
            // No body content - subtitle covers the retention warning.
        }
    }
}

@Composable
private fun NoteDetailPaneHost(
    detailId: Long,
    detailKind: NoteKind,
    forceEdit: Boolean,
    appScope: CoroutineScope,
    onPersistedNoteId: (Long, NoteKind) -> Unit,
    onBack: () -> Unit,
    initialSearchQuery: String? = null,
) {
    // forceEdit joins the key so a swipe-Edit on the already-selected note reopens its
    // host in edit mode; unsaved edits are flushed by the editors' dispose autosave.
    // Keep initialSearchQuery out of detailKey so live typing in the list pane's search box
    // updates the highlight query in place without tearing down the detail editor's ViewModel.
    val detailKey =
        RememberScreen.EditContent(
            id = detailId,
            type = detailKind,
            forceEdit = forceEdit,
        )
    NavDisplay(
        backStack = listOf(detailKey),
        onBack = onBack,
        entryDecorators =
            listOf(
                rememberSaveableStateHolderNavEntryDecorator(),
                rememberViewModelStoreNavEntryDecorator(),
            ),
        transitionSpec = { EnterTransition.None togetherWith ExitTransition.None },
        popTransitionSpec = { EnterTransition.None togetherWith ExitTransition.None },
        entryProvider =
            entryProvider {
                entry<RememberScreen.EditContent> { key ->
                    val entryNoteId = key.id?.takeIf { it > 0L }
                    // Only a pending new note intercepts system back (back cancels the
                    // placeholder); existing notes leave back to the system so the app
                    // stays exitable while the editor lives permanently in this pane.
                    //
                    // The editor and the list pane's note card both register shared bounds under
                    // "note-card-<id>", and in two-pane mode both resolve to this tab's nav
                    // destination scope - two visible halves of one shared element. That made the
                    // editor render at the card's bounds over in the list pane and slide across on
                    // every tab switch. Nothing here is the target of a nav transition (the pane is
                    // part of the tab that's already arriving), so the editor opts out of the nav
                    // scope and simply appears where it is. The cards keep theirs, for the
                    // single-pane push where the editor really is a separate destination.
                    CompositionLocalProvider(LocalNavAnimatedVisibilityScope provides null) {
                        when (key.type ?: detailKind) {
                            NoteKind.NOTE ->
                                EditNoteRoute(
                                    appScope = appScope,
                                    noteId = entryNoteId,
                                    forceEdit = key.forceEdit,
                                    showNavigateBack = false,
                                    allowInitialTitleFocus = false,
                                    interceptBack = entryNoteId == null,
                                    initialSearchQuery = initialSearchQuery,
                                    onPersistedNoteIdChanged = { persistedNoteId ->
                                        onPersistedNoteId(persistedNoteId, NoteKind.NOTE)
                                    },
                                    onConvertedToList = { convertedId ->
                                        onPersistedNoteId(convertedId, NoteKind.LIST)
                                    },
                                    onBack = onBack,
                                    onNavigateUp = onBack,
                                )
                            NoteKind.LIST ->
                                EditListRoute(
                                    appScope = appScope,
                                    noteId = entryNoteId,
                                    forceEdit = key.forceEdit,
                                    showNavigateBack = false,
                                    allowInitialTitleFocus = false,
                                    interceptBack = entryNoteId == null,
                                    initialSearchQuery = initialSearchQuery,
                                    onPersistedNoteIdChanged = { persistedNoteId ->
                                        onPersistedNoteId(persistedNoteId, NoteKind.LIST)
                                    },
                                    onConvertedToNote = { convertedId ->
                                        onPersistedNoteId(convertedId, NoteKind.NOTE)
                                    },
                                    onBack = onBack,
                                    onNavigateUp = onBack,
                                )
                        }
                    }
                }
            },
    )
}

/**
 * Detail-pane filler when nothing is selected: the Settings About card, mirroring
 * FilePipe's two-pane filler. No explicit background so the shared app background
 * (gradient or black) shows through and both panes match.
 */
@Composable
private fun AboutEmptyDetailPane(onOpenIntro: () -> Unit) {
    val context = LocalContext.current
    val settingsDependencies =
        remember(context) {
            EntryPointAccessors.fromApplication(
                context.applicationContext,
                SettingsDependenciesEntryPoint::class.java,
            )
        }
    val devModePrefs = settingsDependencies.devModePrefs()
    val appReviewLauncher = remember(settingsDependencies) { settingsDependencies.appReviewLauncher() }
    val devModeEnabled by devModePrefs.isEnabled.collectAsStateWithLifecycle(initialValue = false)
    val scope = rememberCoroutineScope()
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            // Full-bleed scroll with the insets/margins inside, like the selection panes:
            // short windows scroll edge-to-edge instead of clipping the card.
            modifier =
                Modifier
                    .fillMaxWidth()
                    .widthIn(max = 560.dp)
                    .verticalScroll(rememberScrollState())
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(24.dp),
        ) {
            AboutSection(
                onOpenIntro = onOpenIntro,
                showHeader = false,
                devModeEnabled = devModeEnabled,
                onDevModeActivated = {
                    scope.launch { devModePrefs.setEnabled(true) }
                },
                onLaunchPlayReview = { onFlowFinished ->
                    val hostActivity = context as? ComponentActivity
                    if (hostActivity != null) {
                        appReviewLauncher.tryLaunchInAppReview(hostActivity, onFlowFinished)
                    } else {
                        onFlowFinished()
                    }
                },
            )
        }
    }
}

@Composable
private fun NotesListPaneFabMenu(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onImportGoogleTasks: () -> Unit,
    onCreateList: () -> Unit,
    onCreateNote: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Same speed dial as phone mode (shape morph included) so the FAB does not change
    // appearance between single- and dual-pane layouts.
    NotesCreateFabMenu(
        expanded = expanded,
        onToggle = { onExpandedChange(!expanded) },
        onPickImport = {
            onExpandedChange(false)
            onImportGoogleTasks()
        },
        onPickList = {
            onExpandedChange(false)
            onCreateList()
        },
        onPickNote = {
            onExpandedChange(false)
            onCreateNote()
        },
        modifier = modifier,
    )
}

@Composable
private fun HistoryPaneFab(
    section: HistorySection,
    visibleItemCount: Int,
    useCompactIcon: Boolean,
    onMoveArchiveToTrashRequest: () -> Unit,
    onClearTrashRequest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isArchive = section == HistorySection.ARCHIVE
    SimplePaneFab(
        symbolName = if (isArchive) "delete_sweep" else "delete_forever",
        description =
            if (isArchive) {
                stringResource(R.string.common_move_to_trash)
            } else {
                stringResource(R.string.edit_bottom_bar_delete_forever)
            },
        enabled = visibleItemCount > 0,
        iconSize = if (useCompactIcon || !isArchive) 22.dp else 24.dp,
        onClick =
            if (isArchive) {
                onMoveArchiveToTrashRequest
            } else {
                onClearTrashRequest
            },
        modifier = modifier,
    )
}

@Composable
private fun TwoPaneListPaneWithBackdrop(
    content: @Composable BoxScope.() -> Unit,
    overlay: @Composable BoxScope.() -> Unit,
) {
    // PARITY with FilePipe's TwoPaneListPaneWithFab: capture the list pane into its own
    // LayerBackdrop so dual-pane FABs (Create speed-dial, History trash, Settings share) refract
    // live list content in Liquid Glass mode instead of falling back to opaque containers.
    val liquidGlass = LocalLiquidGlass.current
    val paneBackdropBaseColor =
        if (LocalUseGradient.current) {
            MaterialTheme.colorScheme.surface
        } else {
            MaterialTheme.colorScheme.background
        }
    val paneBackdrop =
        rememberLayerBackdrop {
            drawRect(paneBackdropBaseColor)
            drawContent()
        }
    Box(Modifier.fillMaxSize()) {
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .then(if (liquidGlass) Modifier.layerBackdrop(paneBackdrop) else Modifier),
            content = content,
        )
        CompositionLocalProvider(
            LocalLiquidGlassBackdrop provides if (liquidGlass) paneBackdrop else null,
        ) {
            overlay()
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SimplePaneFab(
    symbolName: String,
    description: String,
    enabled: Boolean,
    iconSize: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val containerColor =
        if (enabled) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        }
    val contentColor =
        if (enabled) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
        }
    val fabShape = MaterialShapes.Cookie9Sided.toShape()
    val liquidGlass = LocalLiquidGlass.current
    val isDark = LocalIsDark.current
    // RememberFloatingActionButton applies its modifier to the FAB inside a tooltip
    // wrapper, which would drop the caller's BoxScope.align parentData — anchor it on
    // a plain Box instead so pane placement actually takes effect.
    Box(modifier) {
        LiquidGlassBackdropHost(
            shape = fabShape,
            tintColor = containerColor.copy(alpha = if (isDark) 0.44f else 0.54f),
            blurRadius = 6.dp,
            refractionHeight = 12.dp,
            refractionAmount = 24.dp,
        ) {
            RememberFloatingActionButton(
                onClick = onClick,
                enabled = enabled,
                shape = fabShape,
                containerColor = if (liquidGlass) Color.Transparent else containerColor,
                contentColor = contentColor,
                elevation =
                    if (liquidGlass) {
                        FloatingActionButtonDefaults.elevation(0.dp, 0.dp, 0.dp, 0.dp)
                    } else {
                        FloatingActionButtonDefaults.elevation(defaultElevation = 2.dp)
                    },
                tooltipLabel = description,
            ) {
                RememberMaterialRoundedSymbol(
                    name = symbolName,
                    size = iconSize,
                    tint = contentColor,
                    weight = FontWeight.Medium,
                    modifier = Modifier.semantics { contentDescription = description },
                )
            }
        }
    }
}

@Composable
private fun SettingsSectionListPane(
    selectedSectionKey: SettingsSectionKey,
    developerOptionsEnabled: Boolean,
    onSectionSelected: (SettingsSectionKey) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding =
            PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 72.dp,
                // 56dp FAB + its 20dp bottom margin + 24dp clearance: the last row must
                // scroll above the share FAB instead of sitting underneath it.
                bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 100.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(
            items = settingsPaneSections,
            key = { sectionKey -> sectionKey.routeKey },
        ) { sectionKey ->
            SettingsPaneSectionRow(
                iconName = sectionKey.iconName,
                title = stringResource(sectionKey.titleRes),
                selected = selectedSectionKey == sectionKey,
                onClick = { onSectionSelected(sectionKey) },
            )
        }
        if (developerOptionsEnabled) {
            item(key = SettingsSectionKey.DevOptions.routeKey) {
                SettingsPaneSectionRow(
                    iconName = SettingsSectionKey.DevOptions.iconName,
                    title = stringResource(SettingsSectionKey.DevOptions.titleRes),
                    selected = selectedSectionKey == SettingsSectionKey.DevOptions,
                    onClick = { onSectionSelected(SettingsSectionKey.DevOptions) },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SettingsPaneSectionRow(
    iconName: String,
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    trailingIconName: String = "chevron_right",
) {
    val colorSpec = reducedMotionAwareSpec(MaterialTheme.motionScheme.defaultEffectsSpec<Color>())
    val containerColor by animateColorAsState(
        targetValue =
            if (selected) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            },
        animationSpec = colorSpec,
        label = "settings_section_list_container",
    )
    val contentColor =
        if (selected) {
            MaterialTheme.colorScheme.onSecondaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        }
    Surface(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .appClickable(
                    onClick = onClick,
                    indication = null,
                ),
        shape = RoundedCornerShape(28.dp),
        color = containerColor,
        contentColor = contentColor,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier =
                    Modifier
                        .size(36.dp)
                        .clip(MaterialTheme.shapes.extraExtraLarge)
                        .background(
                            if (selected) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                            } else {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.48f)
                            },
                        ),
                contentAlignment = Alignment.Center,
            ) {
                RememberMaterialRoundedSymbol(
                    name = iconName,
                    size = 21.dp,
                    tint =
                        if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    weight = FontWeight.Medium,
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            RememberMaterialRoundedSymbol(
                name = trailingIconName,
                size = 20.dp,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                weight = FontWeight.Medium,
            )
        }
    }
}

// Mirrors FilePipe's RulesSelectionActionPane: a centered stack of full-width pill
// buttons (icon + label), tonal for regular actions, outlined for cancel, filled
// error for the destructive one. Keep the two apps' selection panes in sync.
private val SelectionPaneButtonShape = RoundedCornerShape(percent = 50)
private val SelectionPaneButtonPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)
private val CompactSelectionPaneButtonPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp)

@Composable
private fun SelectionPaneButtonContent(
    iconName: String,
    label: String,
    compact: Boolean,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RememberMaterialRoundedSymbol(
            name = iconName,
            size = if (compact) 18.dp else 20.dp,
            weight = FontWeight.Medium,
        )
        Spacer(Modifier.width(if (compact) 6.dp else 8.dp))
        Text(
            text = label,
            style = if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge,
        )
    }
}

@Composable
private fun NotesSelectionActionPane(
    selectedCount: Int,
    totalVisibleCount: Int,
    onSelectAll: () -> Unit,
    onClearSelection: () -> Unit,
    onTagSelected: () -> Unit,
    onPinSelected: () -> Unit,
    pinEnabled: Boolean,
    onStarSelected: () -> Unit,
    starEnabled: Boolean,
    onMarkDoneSelected: () -> Unit,
    onArchiveSelected: () -> Unit,
    onTrashSelected: () -> Unit,
) {
    val compact = isSmallLandscape()
    val buttonHeight = if (compact) 40.dp else 56.dp
    val buttonPadding = if (compact) CompactSelectionPaneButtonPadding else SelectionPaneButtonPadding
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            // The scroll container spans the whole pane and the insets/margins live
            // INSIDE it: on low-height windows the stack scrolls edge-to-edge instead
            // of being clipped at an invisible padded boundary (which reads as a solid
            // bar covering the bottom button).
            modifier =
                Modifier
                    .fillMaxWidth()
                    .widthIn(max = 360.dp)
                    .verticalScroll(rememberScrollState())
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(if (compact) 12.dp else 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 12.dp),
        ) {
            Text(
                text = stringResource(R.string.two_pane_notes_selection_title, selectedCount),
                style = if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            RememberFilledTonalButton(
                onClick = onSelectAll,
                enabled = totalVisibleCount > 0 && selectedCount < totalVisibleCount,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(buttonHeight),
                shape = SelectionPaneButtonShape,
                contentPadding = buttonPadding,
            ) {
                SelectionPaneButtonContent("select_all", stringResource(R.string.home_select_all), compact)
            }
            RememberOutlinedButton(
                onClick = onClearSelection,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(buttonHeight),
                shape = SelectionPaneButtonShape,
                colors =
                    ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f),
                    ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                contentPadding = buttonPadding,
            ) {
                SelectionPaneButtonContent("close", stringResource(R.string.home_unselect_all), compact)
            }
            RememberFilledTonalButton(
                onClick = onTagSelected,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(buttonHeight),
                shape = SelectionPaneButtonShape,
                contentPadding = buttonPadding,
            ) {
                SelectionPaneButtonContent("label", stringResource(R.string.home_bulk_tag), compact)
            }
            RememberFilledTonalButton(
                onClick = onPinSelected,
                enabled = pinEnabled,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(buttonHeight),
                shape = SelectionPaneButtonShape,
                contentPadding = buttonPadding,
            ) {
                SelectionPaneButtonContent("push_pin", stringResource(R.string.edit_bottom_bar_pin), compact)
            }
            RememberFilledTonalButton(
                onClick = onStarSelected,
                enabled = starEnabled,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(buttonHeight),
                shape = SelectionPaneButtonShape,
                contentPadding = buttonPadding,
            ) {
                SelectionPaneButtonContent("star", stringResource(R.string.edit_bottom_bar_star), compact)
            }
            RememberFilledTonalButton(
                onClick = onMarkDoneSelected,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(buttonHeight),
                shape = SelectionPaneButtonShape,
                contentPadding = buttonPadding,
            ) {
                SelectionPaneButtonContent("check_circle", stringResource(R.string.edit_bottom_bar_mark_done), compact)
            }
            RememberFilledTonalButton(
                onClick = onArchiveSelected,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(buttonHeight),
                shape = SelectionPaneButtonShape,
                contentPadding = buttonPadding,
            ) {
                SelectionPaneButtonContent("archive", stringResource(R.string.edit_bottom_bar_archive), compact)
            }
            RememberButton(
                onClick = onTrashSelected,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(buttonHeight),
                shape = SelectionPaneButtonShape,
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    ),
                contentPadding = buttonPadding,
            ) {
                SelectionPaneButtonContent("delete", stringResource(R.string.home_bulk_trash), compact)
            }
        }
    }
}

@Composable
private fun HistorySelectionActionPane(
    section: HistorySection,
    selectedCount: Int,
    totalVisibleCount: Int,
    onSelectAll: () -> Unit,
    onClearSelection: () -> Unit,
    onRestoreSelected: () -> Unit,
    onArchiveSelected: () -> Unit,
    onUnarchiveSelected: () -> Unit,
    onTrashSelected: () -> Unit,
    onDeleteForeverSelected: () -> Unit,
) {
    val compact = isSmallLandscape()
    val buttonHeight = if (compact) 40.dp else 56.dp
    val buttonPadding = if (compact) CompactSelectionPaneButtonPadding else SelectionPaneButtonPadding
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            // Same full-bleed scroll structure as the Notes pane: insets/margins live
            // inside the scroll container so nothing gets clipped at a padded boundary.
            modifier =
                Modifier
                    .fillMaxWidth()
                    .widthIn(max = 360.dp)
                    .verticalScroll(rememberScrollState())
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(if (compact) 12.dp else 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 12.dp),
        ) {
            Text(
                text = stringResource(R.string.two_pane_notes_selection_title, selectedCount),
                style = if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            RememberFilledTonalButton(
                onClick = onSelectAll,
                enabled = totalVisibleCount > 0 && selectedCount < totalVisibleCount,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(buttonHeight),
                shape = SelectionPaneButtonShape,
                contentPadding = buttonPadding,
            ) {
                SelectionPaneButtonContent("select_all", stringResource(R.string.home_select_all), compact)
            }
            RememberOutlinedButton(
                onClick = onClearSelection,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(buttonHeight),
                shape = SelectionPaneButtonShape,
                colors =
                    ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f),
                    ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                contentPadding = buttonPadding,
            ) {
                SelectionPaneButtonContent("close", stringResource(R.string.home_unselect_all), compact)
            }
            if (section == HistorySection.TRASH) {
                RememberFilledTonalButton(
                    onClick = onRestoreSelected,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .height(buttonHeight),
                    shape = SelectionPaneButtonShape,
                    contentPadding = buttonPadding,
                ) {
                    SelectionPaneButtonContent("restore_from_trash", stringResource(R.string.edit_bottom_bar_restore), compact)
                }
                RememberFilledTonalButton(
                    onClick = onArchiveSelected,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .height(buttonHeight),
                    shape = SelectionPaneButtonShape,
                    contentPadding = buttonPadding,
                ) {
                    SelectionPaneButtonContent("archive", stringResource(R.string.edit_bottom_bar_archive), compact)
                }
            } else {
                RememberFilledTonalButton(
                    onClick = onUnarchiveSelected,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .height(buttonHeight),
                    shape = SelectionPaneButtonShape,
                    contentPadding = buttonPadding,
                ) {
                    SelectionPaneButtonContent("unarchive", stringResource(R.string.edit_bottom_bar_unarchive), compact)
                }
                RememberFilledTonalButton(
                    onClick = onTrashSelected,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .height(buttonHeight),
                    shape = SelectionPaneButtonShape,
                    contentPadding = buttonPadding,
                ) {
                    SelectionPaneButtonContent("delete_sweep", stringResource(R.string.common_move_to_trash), compact)
                }
            }
            RememberButton(
                onClick = onDeleteForeverSelected,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(buttonHeight),
                shape = SelectionPaneButtonShape,
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    ),
                contentPadding = buttonPadding,
            ) {
                SelectionPaneButtonContent("delete_forever", stringResource(R.string.edit_bottom_bar_delete_forever), compact)
            }
        }
    }
}

private const val DEFAULT_FIRST_PANE_PROPORTION = 0.40f
private const val MIN_FIRST_PANE_PROPORTION = 0.30f
private const val MAX_FIRST_PANE_PROPORTION = 0.70f
private val MinTwoPaneWidth = 320.dp
private const val IDLE_DRAG_HANDLE_ALPHA = 0.24f

private object SharedTwoPaneSplitState {
    var firstPaneProportion by mutableFloatStateOf(DEFAULT_FIRST_PANE_PROPORTION)
}

private class TwoPaneDragLayoutState {
    var scaffoldWidthPx: Int = 0
    var handleCenterXPx: Float = -1f
    var lastAppliedProportion: Float = Float.NaN
}

private class FlatScreenPaneSplit(
    val expansionState: PaneExpansionState,
    val allowDraggableSplit: Boolean,
    val layoutState: TwoPaneDragLayoutState,
)

@Composable
private fun ThreePaneScaffoldScope.TwoPaneDragHandle(
    paneExpansionState: PaneExpansionState,
    onHandleCenterXChanged: (Float) -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    VerticalDragHandle(
        modifier =
            Modifier
                .onGloballyPositioned { coordinates ->
                    onHandleCenterXChanged(coordinates.positionInParent().x + coordinates.size.width / 2f)
                }.paneExpansionDraggable(
                    state = paneExpansionState,
                    minTouchTargetSize = LocalMinimumInteractiveComponentSize.current,
                    interactionSource = interactionSource,
                ),
        colors =
            VerticalDragHandleDefaults.colors(
                color = MaterialTheme.colorScheme.primary.copy(alpha = IDLE_DRAG_HANDLE_ALPHA),
                pressedColor = MaterialTheme.colorScheme.primary,
                draggedColor = MaterialTheme.colorScheme.primary,
            ),
        interactionSource = interactionSource,
    )
}

@Composable
private fun rememberFlatScreenFreeDragPaneSplit(
    directive: PaneScaffoldDirective,
): FlatScreenPaneSplit {
    val allowDraggableSplit =
        directive.excludedBounds.isEmpty() && directive.maxHorizontalPartitions > 1
    val sharedProportion = SharedTwoPaneSplitState.firstPaneProportion
    val minPaneWidthPx = with(LocalDensity.current) { MinTwoPaneWidth.toPx() }
    val layoutState = remember { TwoPaneDragLayoutState() }
    val paneExpansionState =
        rememberPaneExpansionState(
            key = PaneExpansionStateKey.Default,
            anchors = emptyList(),
            consumeDragDelta = { delta ->
                val totalWidth = layoutState.scaffoldWidthPx
                val currentCenter = layoutState.handleCenterXPx
                if (totalWidth <= 0 || currentCenter < 0f) {
                    delta
                } else {
                    val minCenter = (totalWidth * MIN_FIRST_PANE_PROPORTION).coerceAtLeast(minPaneWidthPx)
                    val maxCenter = (totalWidth * MAX_FIRST_PANE_PROPORTION).coerceAtMost(totalWidth - minPaneWidthPx)
                    if (minCenter >= maxCenter) {
                        0f
                    } else {
                        val clampedNext = (currentCenter + delta).coerceIn(minCenter, maxCenter)
                        val consumedDelta = clampedNext - currentCenter
                        layoutState.handleCenterXPx = clampedNext
                        val nextProportion = clampedNext / totalWidth.toFloat()
                        layoutState.lastAppliedProportion = nextProportion
                        SharedTwoPaneSplitState.firstPaneProportion = nextProportion
                        consumedDelta
                    }
                }
            },
        )
    LaunchedEffect(paneExpansionState, allowDraggableSplit, sharedProportion) {
        if (!allowDraggableSplit) {
            paneExpansionState.clear()
            layoutState.lastAppliedProportion = Float.NaN
        } else if (paneExpansionState.isUnspecified() || layoutState.lastAppliedProportion != sharedProportion) {
            paneExpansionState.setFirstPaneProportion(sharedProportion)
            layoutState.lastAppliedProportion = sharedProportion
        }
    }
    return remember(paneExpansionState, allowDraggableSplit, layoutState) {
        FlatScreenPaneSplit(
            expansionState = paneExpansionState,
            allowDraggableSplit = allowDraggableSplit,
            layoutState = layoutState,
        )
    }
}
