package dev.bikram.remember.ui.nav

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.layout.calculatePaneScaffoldDirective
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.scene.Scene
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import androidx.navigation3.ui.NavDisplay
import dev.bikram.remember.data.InteractionPrefs
import dev.bikram.remember.data.NoteKind
import dev.bikram.remember.data.NoteRepository
import dev.bikram.remember.data.NoteWithItems
import dev.bikram.remember.data.OnboardingPrefs
import dev.bikram.remember.di.LaunchAction
import dev.bikram.remember.googletasks.GoogleTasksImportRoute
import dev.bikram.remember.ui.common.LocalSystemPaneScaffoldDirective
import dev.bikram.remember.ui.common.LocalSystemWindowAdaptiveInfo
import dev.bikram.remember.ui.common.rememberNotificationsAllowed
import dev.bikram.remember.ui.common.rememberShareAppAction
import dev.bikram.remember.ui.common.supportsMultiPaneLayout
import dev.bikram.remember.ui.components.SelectionChromeState
import dev.bikram.remember.ui.components.UpdateChromeState
import dev.bikram.remember.ui.components.alertChromeSummary
import dev.bikram.remember.ui.components.showBackupRestoreOutcome
import dev.bikram.remember.ui.edit.EditListRoute
import dev.bikram.remember.ui.edit.EditNoteRoute
import dev.bikram.remember.ui.help.HelpScreen
import dev.bikram.remember.ui.help.HelpViewModel
import dev.bikram.remember.ui.help.LocalOpenHelp
import dev.bikram.remember.ui.history.HistoryRoute
import dev.bikram.remember.ui.history.HistorySection
import dev.bikram.remember.ui.home.HomeRoute
import dev.bikram.remember.ui.main.MainTab
import dev.bikram.remember.ui.main.MainTabScaffold
import dev.bikram.remember.ui.onboarding.OnboardingPermissionsScreen
import dev.bikram.remember.ui.onboarding.OnboardingTitleScreen
import dev.bikram.remember.ui.settings.DevOptionsRoute
import dev.bikram.remember.ui.settings.RememberUpdateViewModel
import dev.bikram.remember.ui.settings.SettingsRoute
import dev.bikram.remember.ui.theme.LocalReducedMotion
import dev.bikram.remember.ui.theme.LocalSnackbarHostState
import dev.bikram.remember.ui.theme.reducedMotionAwareSpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * The destination that backs each main tab. Exhaustive `when` on purpose: a new [MainTab] will not
 * compile until it is given a screen, so a tab can never silently lack a destination.
 */
private val MainTab.screen: RememberScreen
    get() =
        when (this) {
            MainTab.Notes -> RememberScreen.Notes
            MainTab.History -> RememberScreen.History
            MainTab.Settings -> RememberScreen.Settings
        }

private enum class RememberNavTransitionRole {
    OnboardingTitle,
    OnboardingPermissions,
    ExternalLaunch,
    Notes,
    History,
    Settings,
    EditContent,
    DevOptions,
    Other,
}

private const val NAV_ENTRY_ROLE_METADATA_KEY = "remember_nav_entry_role"

private val mainTabRoleOrdinals: Map<RememberNavTransitionRole, Int> =
    mapOf(
        RememberNavTransitionRole.Notes to MainTab.Notes.ordinal,
        RememberNavTransitionRole.History to MainTab.History.ordinal,
        RememberNavTransitionRole.Settings to MainTab.Settings.ordinal,
    )

@Composable
fun RememberNavGraph(
    repository: NoteRepository,
    onboardingPrefs: OnboardingPrefs,
    interactionPrefs: InteractionPrefs,
    appScope: CoroutineScope,
    launchFlow: MutableStateFlow<LaunchAction?>? = null,
    openSettingsRequest: Int = 0,
    updateVm: RememberUpdateViewModel,
    onUpdateCheckStarted: () -> Unit = {},
    updateBarState: UpdateChromeState = UpdateChromeState.Hidden,
    updateSignalEpoch: Int = 0,
    onUpdateClick: () -> Unit = {},
    onDismissUpdateAvailable: () -> Unit = {},
    onInstallUpdate: () -> Unit = {},
) {
    val helpVm: HelpViewModel = hiltViewModel()
    var settingsHighlightSection by remember { mutableStateOf<String?>(null) }
    var openSettingsUpdatesRequest by remember { mutableIntStateOf(0) }
    var pendingImportJsonText by remember { mutableStateOf<String?>(null) }
    val onboardingState by onboardingPrefs.state.collectAsStateWithLifecycle(initialValue = null)
    val currentOnboardingState = onboardingState
    val onboardingScope = rememberCoroutineScope()
    val reducedMotion = LocalReducedMotion.current
    val navSpatialSpec = reducedMotionAwareSpec(MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>())
    val navFadeInSpec = reducedMotionAwareSpec(MaterialTheme.motionScheme.defaultEffectsSpec<Float>())
    val navFadeOutSpec = reducedMotionAwareSpec(MaterialTheme.motionScheme.fastEffectsSpec<Float>())
    val devOptionsFadeSpec = reducedMotionAwareSpec(MaterialTheme.motionScheme.fastEffectsSpec<Float>())
    var historySection by rememberSaveable { mutableStateOf(HistorySection.ARCHIVE) }
    var historyVisibleItemCount by rememberSaveable { mutableIntStateOf(0) }
    var alertBarsExpanded by rememberSaveable { mutableStateOf(false) }
    var lastPresentedAlertKey by rememberSaveable { mutableStateOf<String?>(null) }
    var createNoteInPane by remember { mutableStateOf<(() -> Unit)?>(null) }
    var createListInPane by remember { mutableStateOf<(() -> Unit)?>(null) }
    var notesSelectionChrome by remember { mutableStateOf<SelectionChromeState?>(null) }
    var historySelectionChrome by remember { mutableStateOf<SelectionChromeState?>(null) }
    val shareApp = rememberShareAppAction()
    val windowAdaptiveInfo = LocalSystemWindowAdaptiveInfo.current ?: currentWindowAdaptiveInfoV2()
    val paneScaffoldDirective =
        LocalSystemPaneScaffoldDirective.current ?: calculatePaneScaffoldDirective(windowAdaptiveInfo)

    // Lint prefers LocalWindowInfo.current.containerSize, but converting that to dp needs
    // LocalDensity, which the theme replaces for visual scaling - the exact distortion this gate
    // exists to defend against. Configuration reports the OS width directly.
    @Suppress("ConfigurationScreenWidthHeight")
    val systemWindowWidthDp = LocalConfiguration.current.screenWidthDp
    val useDualPaneMode =
        supportsMultiPaneLayout(
            maxHorizontalPartitions = paneScaffoldDirective.maxHorizontalPartitions,
            screenWidthDp = systemWindowWidthDp,
        )

    if (currentOnboardingState == null) {
        Box(modifier = Modifier.fillMaxSize())
        return
    }

    // Latched on the first composition that has a loaded onboarding state - the null branch above
    // returns before this point, so there is no default-value frame to guard against.
    // PARITY: FilePipe latches the same value as `introSeenAtLaunch` in AppNavigation.kt.
    val introSeenAtLaunch = remember { currentOnboardingState.hasSeenIntro }
    val initialExternalLaunch =
        remember(launchFlow, introSeenAtLaunch) {
            introSeenAtLaunch &&
                launchFlow?.value?.let { action ->
                    action is LaunchAction.OpenNote && action.externalLaunch
                } == true
        }
    val lockedStartDestination =
        remember(introSeenAtLaunch, initialExternalLaunch) {
            when {
                !introSeenAtLaunch -> RememberScreen.OnboardingTitle
                initialExternalLaunch -> RememberScreen.ExternalLaunch
                else -> RememberScreen.Notes
            }
        }
    val backStack = rememberNavBackStack(lockedStartDestination)
    val currentScreen = backStack.lastOrNull() as? RememberScreen

    fun popBackStack() {
        if (backStack.size > 1) {
            backStack.removeLastOrNull()
        }
    }

    fun pushSingleTop(screen: RememberScreen) {
        if (backStack.lastOrNull() == screen) return
        // NavDisplay keys each entry by its NavKey; remove any earlier copy so duplicate keys
        // can never coexist in the back stack (e.g. rapid double-taps or Help -> Settings -> Help).
        backStack.removeAll { existing -> existing == screen }
        backStack.add(screen)
    }

    fun replaceRootWith(vararg screens: RememberScreen) {
        backStack.clear()
        screens.forEach { screen -> backStack.add(screen) }
    }

    // PARITY with FilePipe: the selected tab is derived from the back stack, not held as state.
    val currentMainTab = MainTab.entries.firstOrNull { tab -> currentScreen == tab.screen }
    val onMainTab = currentMainTab != null

    val notificationsAllowed = rememberNotificationsAllowed()
    val blockedReminderCountFlow =
        remember(repository, notificationsAllowed) {
            if (notificationsAllowed) {
                flowOf(0)
            } else {
                repository
                    .observeActive()
                    .map { activeNotes ->
                        val alertWindowEnd = System.currentTimeMillis() + REMINDER_NOTIFICATION_ALERT_WINDOW_MS
                        activeNotes.count { noteWithItems ->
                            val reminderAt = noteWithItems.note.reminderAt
                            reminderAt != null &&
                                reminderAt <= alertWindowEnd &&
                                noteWithItems.note.completedAt == null
                        }
                    }.distinctUntilChanged()
            }
        }
    val blockedReminderCount =
        blockedReminderCountFlow.collectAsStateWithLifecycle(initialValue = 0).value
    val alertSummary =
        remember(updateBarState, blockedReminderCount) {
            alertChromeSummary(updateBarState, blockedReminderCount)
        }
    val alertPresentationKey =
        remember(updateBarState, alertSummary.count, blockedReminderCount > 0) {
            if (alertSummary.count == 0) {
                null
            } else {
                "${updateStatePresentationKey(updateBarState)}:notifications-disabled-${blockedReminderCount > 0}"
            }
        }
    // Also keyed on lastPresentedAlertKey: re-running the update check clears it below,
    // which must re-present the alert even when the alert state itself never changed
    // (e.g. an update that is still "available" after a manual re-check).
    LaunchedEffect(alertPresentationKey, lastPresentedAlertKey) {
        val currentAlertKey = alertPresentationKey
        if (currentAlertKey == null) {
            alertBarsExpanded = false
            lastPresentedAlertKey = null
        } else if (currentAlertKey != lastPresentedAlertKey) {
            alertBarsExpanded = true
            lastPresentedAlertKey = currentAlertKey
        }
    }
    val handleUpdateCheckStarted = {
        // Forget the presented alert so the chrome pops again for the re-checked result.
        lastPresentedAlertKey = null
        onUpdateCheckStarted()
    }
    // Any (re-)delivery of an update — manual check, background worker, dev mock — bumps
    // the epoch and re-presents the alert. The handled epoch is saveable so rotation
    // does not count as a new delivery.
    var lastHandledUpdateSignalEpoch by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(updateSignalEpoch) {
        if (updateSignalEpoch != lastHandledUpdateSignalEpoch) {
            lastHandledUpdateSignalEpoch = updateSignalEpoch
            lastPresentedAlertKey = null
        }
    }

    /**
     * Select a main tab. Mirrors FilePipe's `navigateToTab`: Notes is always kept at the root
     * once tabs are reachable, so tab taps never stack up and Back from History/Settings returns
     * cleanly to Notes.
     */
    val openMainTab: (MainTab) -> Unit = { selectedTab ->
        val targetScreen = selectedTab.screen
        if (backStack.lastOrNull() != targetScreen || (targetScreen == RememberScreen.Notes && backStack.size > 1)) {
            val notesIndex = backStack.indexOf(RememberScreen.Notes)
            if (notesIndex >= 0) {
                while (backStack.size > notesIndex + 1) {
                    backStack.removeLastOrNull()
                }
                if (targetScreen != RememberScreen.Notes) {
                    backStack.add(targetScreen)
                }
            } else {
                backStack.clear()
                backStack.add(RememberScreen.Notes)
                if (targetScreen != RememberScreen.Notes) {
                    backStack.add(targetScreen)
                }
            }
        }
    }

    /** Bring the Settings tab to the front for an external request. Mirrors FilePipe's `openSettingsRoot`. */
    val openSettingsRoot: () -> Unit = {
        if (currentScreen != RememberScreen.Settings) {
            val settingsIndex = backStack.indexOfLast { entry -> entry == RememberScreen.Settings }
            if (settingsIndex >= 0) {
                while (backStack.size > settingsIndex + 1) {
                    backStack.removeLastOrNull()
                }
            } else {
                openMainTab(MainTab.Settings)
            }
        }
    }

    /**
     * [externalLaunch] means the editor is being opened from outside the app (a reminder
     * notification or a widget) rather than from a list the user was already looking at. Such a
     * launch plants the Notes tab underneath the editor so leaving it is an ordinary pop.
     */
    fun openEditRouteFor(
        note: NoteWithItems,
        forceEdit: Boolean = false,
        externalLaunch: Boolean = false,
        searchQuery: String? = null,
    ) {
        val editorScreen =
            RememberScreen.EditContent(
                id = note.note.id,
                type = note.note.kind,
                forceEdit = forceEdit,
                searchQuery = searchQuery?.trim()?.takeIf { it.isNotEmpty() },
            )
        if (externalLaunch) {
            replaceRootWith(RememberScreen.Notes, editorScreen)
        } else {
            pushSingleTop(editorScreen)
        }
    }

    // Collected only while this activity is RESUMED. The launch action is an app-scoped flow, so an
    // outgoing activity instance that is on its way out (an intent carrying FLAG_ACTIVITY_CLEAR_TASK
    // finishes the running instance, and it is destroyed only after the replacement has resumed) would
    // otherwise consume the action with its own doomed back stack, leaving the fresh instance with
    // nothing pending and parked on the start destination.
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(launchFlow, currentOnboardingState.hasSeenIntro, lifecycleOwner) {
        if (!currentOnboardingState.hasSeenIntro) return@LaunchedEffect
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            launchFlow?.collectLatest { action ->
                if (action == null) return@collectLatest
                var handled = false
                try {
                    when (action) {
                        is LaunchAction.NewNote ->
                            pushSingleTop(
                                RememberScreen.EditContent(
                                    type = NoteKind.NOTE,
                                    prefill = action.prefill,
                                ),
                            )
                        LaunchAction.NewList ->
                            pushSingleTop(
                                RememberScreen.EditContent(type = NoteKind.LIST),
                            )
                        is LaunchAction.OpenNote -> {
                            val note = repository.get(action.id)
                            if (note == null) {
                                if (action.externalLaunch) {
                                    replaceRootWith(RememberScreen.Notes)
                                }
                                handled = true
                                return@collectLatest
                            }
                            openEditRouteFor(
                                note = note,
                                forceEdit = action.forceEdit,
                                externalLaunch = action.externalLaunch,
                            )
                        }
                        LaunchAction.ShowNotesHome -> {
                            if (currentScreen != RememberScreen.Notes) {
                                replaceRootWith(RememberScreen.Notes)
                            }
                        }
                        LaunchAction.OpenSettingsUpdates -> {
                            openSettingsRoot()
                            openSettingsUpdatesRequest += 1
                            updateVm.requestOpenSheet()
                        }
                        is LaunchAction.OpenSettingsSection -> {
                            settingsHighlightSection = action.routeKey
                            openSettingsRoot()
                        }
                        is LaunchAction.OpenTaskImport -> {
                            pendingImportJsonText = action.jsonText
                            pushSingleTop(RememberScreen.GoogleTasksImport)
                        }
                    }
                    handled = true
                } finally {
                    // Left pending when this collector is cancelled part-way through (the activity
                    // stopped being resumed while the note was still being read), so the next resume
                    // retries it. A genuine failure still clears it, so a bad action cannot loop.
                    if (handled || currentCoroutineContext().isActive) launchFlow.value = null
                }
            }
        }
    }

    val settingsRequest = openSettingsRequest + openSettingsUpdatesRequest
    LaunchedEffect(settingsRequest) {
        if (settingsRequest > 0) {
            openSettingsRoot()
        }
    }
    // No LaunchedEffect on settingsHighlightSection: the Help deep link navigates itself via
    // goToSettingsFromHelp. Reacting to the highlight separately is what previously switched the tab
    // behind a Help screen that was never dismissed. FilePipe has no such effect either.
    SharedTransitionLayout {
        val sharedTransitionScope = this@SharedTransitionLayout
        val navDisplayContent: @Composable (State<Int>) -> Unit = { closeNotesRevealRequest ->
            NavDisplay(
                backStack = backStack,
                onBack = { popBackStack() },
                modifier = Modifier.fillMaxSize(),
                entryDecorators =
                    listOf(
                        rememberSaveableStateHolderNavEntryDecorator(),
                        rememberViewModelStoreNavEntryDecorator(),
                    ),
                transitionSpec = {
                    rememberNavTransition(
                        isPop = false,
                        reducedMotion = reducedMotion,
                        verticalMotion = useDualPaneMode,
                        spatialSpec = navSpatialSpec,
                        fadeInSpec = navFadeInSpec,
                        fadeOutSpec = navFadeOutSpec,
                        devOptionsFadeSpec = devOptionsFadeSpec,
                    )
                },
                popTransitionSpec = {
                    rememberNavTransition(
                        isPop = true,
                        reducedMotion = reducedMotion,
                        verticalMotion = useDualPaneMode,
                        spatialSpec = navSpatialSpec,
                        fadeInSpec = navFadeInSpec,
                        fadeOutSpec = navFadeOutSpec,
                        devOptionsFadeSpec = devOptionsFadeSpec,
                    )
                },
                // Reuse the same tab-slide logic the tapped pop uses instead of keying direction
                // off the swipe edge (which doesn't correlate with tab order). Parity with FilePipe.
                predictivePopTransitionSpec = {
                    rememberNavTransition(
                        isPop = true,
                        reducedMotion = reducedMotion,
                        verticalMotion = useDualPaneMode,
                        spatialSpec = navSpatialSpec,
                        fadeInSpec = navFadeInSpec,
                        fadeOutSpec = navFadeOutSpec,
                        devOptionsFadeSpec = devOptionsFadeSpec,
                    )
                },
                entryProvider =
                    entryProvider {
                        entry<RememberScreen.OnboardingTitle>(
                            metadata = mapOf(NAV_ENTRY_ROLE_METADATA_KEY to RememberNavTransitionRole.OnboardingTitle),
                        ) {
                            OnboardingTitleScreen(
                                onLetsBegin = {
                                    pushSingleTop(RememberScreen.OnboardingPermissions)
                                },
                            )
                        }

                        entry<RememberScreen.OnboardingPermissions>(
                            metadata = mapOf(NAV_ENTRY_ROLE_METADATA_KEY to RememberNavTransitionRole.OnboardingPermissions),
                        ) {
                            OnboardingPermissionsScreen(
                                onContinue = {
                                    onboardingScope.launch {
                                        onboardingPrefs.markIntroSeen()
                                        replaceRootWith(RememberScreen.Notes)
                                    }
                                },
                            )
                        }

                        entry<RememberScreen.ExternalLaunch>(
                            metadata = mapOf(NAV_ENTRY_ROLE_METADATA_KEY to RememberNavTransitionRole.ExternalLaunch),
                        ) {
                            Box(modifier = Modifier.fillMaxSize())
                        }

                        entry<RememberScreen.Notes>(
                            metadata = mapOf(NAV_ENTRY_ROLE_METADATA_KEY to RememberNavTransitionRole.Notes),
                        ) {
                            CompositionLocalProvider(
                                LocalNavAnimatedVisibilityScope provides LocalNavAnimatedContentScope.current,
                            ) {
                                if (useDualPaneMode) {
                                    NotesTwoPaneRoute(
                                        paneScaffoldDirective = paneScaffoldDirective,
                                        interactionPrefs = interactionPrefs,
                                        appScope = appScope,
                                        closeRevealRequest = closeNotesRevealRequest.value,
                                        onOpenIntro = { pushSingleTop(RememberScreen.OnboardingTitle) },
                                        onImportGoogleTasks = { pushSingleTop(RememberScreen.GoogleTasksImport) },
                                        onOpenNoteInSinglePane = { note, forceEdit, searchQuery ->
                                            openEditRouteFor(note, forceEdit, searchQuery = searchQuery)
                                        },
                                        onCreateNoteInSinglePane = {
                                            pushSingleTop(RememberScreen.EditContent(type = NoteKind.NOTE))
                                        },
                                        onCreateListInSinglePane = {
                                            pushSingleTop(RememberScreen.EditContent(type = NoteKind.LIST))
                                        },
                                        onRegisterCreateNoteInPane = { callback -> createNoteInPane = callback },
                                        onRegisterCreateListInPane = { callback -> createListInPane = callback },
                                    )
                                } else {
                                    HomeRoute(
                                        interactionPrefs = interactionPrefs,
                                        closeRevealRequest = closeNotesRevealRequest.value,
                                        onOpenNote = { note, forceEdit, searchQuery ->
                                            openEditRouteFor(note, forceEdit, searchQuery = searchQuery)
                                        },
                                        onCreateNote = {
                                            pushSingleTop(RememberScreen.EditContent(type = NoteKind.NOTE))
                                        },
                                        onCreateList = {
                                            pushSingleTop(RememberScreen.EditContent(type = NoteKind.LIST))
                                        },
                                        onSelectionChromeStateChange = { selectionState ->
                                            notesSelectionChrome = selectionState
                                        },
                                    )
                                }
                            }
                        }

                        entry<RememberScreen.History>(
                            metadata = mapOf(NAV_ENTRY_ROLE_METADATA_KEY to RememberNavTransitionRole.History),
                        ) {
                            CompositionLocalProvider(
                                LocalNavAnimatedVisibilityScope provides LocalNavAnimatedContentScope.current,
                            ) {
                                if (useDualPaneMode) {
                                    HistoryTwoPaneRoute(
                                        paneScaffoldDirective = paneScaffoldDirective,
                                        interactionPrefs = interactionPrefs,
                                        appScope = appScope,
                                        onOpenIntro = { pushSingleTop(RememberScreen.OnboardingTitle) },
                                        section = historySection,
                                        onSectionChange = { selectedSection -> historySection = selectedSection },
                                        onVisibleItemCountChange = { visibleItemCount ->
                                            historyVisibleItemCount = visibleItemCount
                                        },
                                        onOpenNoteInSinglePane = { note, forceEdit ->
                                            openEditRouteFor(note, forceEdit)
                                        },
                                    )
                                } else {
                                    HistoryRoute(
                                        interactionPrefs = interactionPrefs,
                                        section = historySection,
                                        onSectionChange = { selectedSection -> historySection = selectedSection },
                                        onVisibleItemCountChange = { visibleItemCount ->
                                            historyVisibleItemCount = visibleItemCount
                                        },
                                        onOpenNote = { note, forceEdit -> openEditRouteFor(note, forceEdit) },
                                        onSelectionChromeStateChange = { selectionState ->
                                            historySelectionChrome = selectionState
                                        },
                                    )
                                }
                            }
                        }

                        entry<RememberScreen.Settings>(
                            metadata = mapOf(NAV_ENTRY_ROLE_METADATA_KEY to RememberNavTransitionRole.Settings),
                        ) {
                            CompositionLocalProvider(
                                LocalNavAnimatedVisibilityScope provides LocalNavAnimatedContentScope.current,
                            ) {
                                if (useDualPaneMode) {
                                    SettingsTwoPaneRoute(
                                        paneScaffoldDirective = paneScaffoldDirective,
                                        onOpenIntro = { pushSingleTop(RememberScreen.OnboardingTitle) },
                                        onOpenHelp = { pushSingleTop(RememberScreen.Help()) },
                                        onOpenDevOptions = { pushSingleTop(RememberScreen.DevOptions) },
                                        updateVm = updateVm,
                                        onUpdateCheckStarted = handleUpdateCheckStarted,
                                        onShareApp = shareApp,
                                        highlightSectionKey = settingsHighlightSection,
                                        onHighlightHandled = { settingsHighlightSection = null },
                                        helpVm = helpVm,
                                    )
                                } else {
                                    SettingsRoute(
                                        onOpenIntro = { pushSingleTop(RememberScreen.OnboardingTitle) },
                                        onOpenHelp = { pushSingleTop(RememberScreen.Help()) },
                                        onOpenDevOptions = { pushSingleTop(RememberScreen.DevOptions) },
                                        updateVm = updateVm,
                                        onUpdateCheckStarted = handleUpdateCheckStarted,
                                        highlightSectionKey = settingsHighlightSection,
                                        onHighlightHandled = { settingsHighlightSection = null },
                                    )
                                }
                            }
                        }

                        entry<RememberScreen.EditContent>(
                            metadata = mapOf(NAV_ENTRY_ROLE_METADATA_KEY to RememberNavTransitionRole.EditContent),
                        ) { key ->
                            val entryNoteId = key.id?.takeIf { it > 0L }
                            var resolvedKind by remember(key.id, key.type) {
                                mutableStateOf(
                                    key.type
                                        ?: if (entryNoteId == null) NoteKind.NOTE else null,
                                )
                            }
                            LaunchedEffect(entryNoteId, key.type) {
                                if (resolvedKind == null && entryNoteId != null) {
                                    resolvedKind = repository.get(entryNoteId)?.note?.kind ?: NoteKind.NOTE
                                }
                            }

                            // Replace the top back-stack key on Note <-> List conversion so Nav3
                            // disposes the previous editor's ViewModelStore (preventing a stale VM
                            // on round-trip conversion) and persists the converted id/kind across
                            // configuration changes.
                            fun replaceTopConvertedEditor(
                                convertedId: Long,
                                convertedKind: NoteKind,
                            ) {
                                val convertedScreen =
                                    RememberScreen.EditContent(
                                        id = convertedId,
                                        type = convertedKind,
                                        forceEdit = key.forceEdit,
                                    )
                                if (backStack.lastOrNull() == convertedScreen) return
                                backStack.removeAll { existing -> existing == convertedScreen }
                                val lastIndex = backStack.lastIndex
                                if (lastIndex >= 0 && backStack[lastIndex] == key) {
                                    backStack[lastIndex] = convertedScreen
                                } else {
                                    backStack.add(convertedScreen)
                                }
                            }
                            // Back and up are the same plain pop, including for an editor opened from
                            // outside the app: openEditRouteFor plants the Notes tab underneath such
                            // an editor, so there is always something to pop to.
                            val leaveEditor = { popBackStack() }
                            CompositionLocalProvider(
                                LocalSharedTransitionScope provides sharedTransitionScope,
                                LocalNavAnimatedVisibilityScope provides LocalNavAnimatedContentScope.current,
                            ) {
                                when (resolvedKind) {
                                    NoteKind.LIST ->
                                        EditListRoute(
                                            appScope = appScope,
                                            noteId = entryNoteId,
                                            forceEdit = key.forceEdit,
                                            initialSearchQuery = key.searchQuery?.takeIf { it.isNotBlank() },
                                            onConvertedToNote = { convertedId ->
                                                replaceTopConvertedEditor(convertedId, NoteKind.NOTE)
                                            },
                                            onBack = leaveEditor,
                                            onNavigateUp = leaveEditor,
                                        )
                                    NoteKind.NOTE ->
                                        EditNoteRoute(
                                            appScope = appScope,
                                            noteId = entryNoteId,
                                            prefillBody = key.prefill,
                                            forceEdit = key.forceEdit,
                                            initialSearchQuery = key.searchQuery?.takeIf { it.isNotBlank() },
                                            onConvertedToList = { convertedId ->
                                                replaceTopConvertedEditor(convertedId, NoteKind.LIST)
                                            },
                                            onBack = leaveEditor,
                                            onNavigateUp = leaveEditor,
                                        )
                                    null -> Box(modifier = Modifier.fillMaxSize())
                                }
                            }
                        }

                        entry<RememberScreen.GoogleTasksImport>(
                            metadata = mapOf(NAV_ENTRY_ROLE_METADATA_KEY to RememberNavTransitionRole.Other),
                        ) {
                            CompositionLocalProvider(
                                LocalSharedTransitionScope provides sharedTransitionScope,
                                LocalNavAnimatedVisibilityScope provides LocalNavAnimatedContentScope.current,
                            ) {
                                val importContext = LocalContext.current
                                val appSnackbarHostState = LocalSnackbarHostState.current
                                GoogleTasksImportRoute(
                                    onBack = { popBackStack() },
                                    initialJsonText = pendingImportJsonText,
                                    onInitialJsonTextConsumed = { pendingImportJsonText = null },
                                    // App-scoped, so the restore's follow-up warnings survive the screen closing.
                                    onBackupRestored = { result ->
                                        appScope.launch {
                                            showBackupRestoreOutcome(importContext, appSnackbarHostState, result)
                                        }
                                    },
                                )
                            }
                        }

                        entry<RememberScreen.Help>(
                            metadata = mapOf(NAV_ENTRY_ROLE_METADATA_KEY to RememberNavTransitionRole.Other),
                        ) { key ->
                            /**
                             * Open the Settings section a help deep link points at, dismissing the
                             * help screen on the way. Mirrors FilePipe's `goToSettingsFromHelp`.
                             */
                            val goToSettingsFromHelp: () -> Unit = {
                                val settingsIndex = backStack.indexOfLast { entry -> entry == RememberScreen.Settings }
                                if (settingsIndex >= 0) {
                                    while (backStack.size > settingsIndex + 1) {
                                        backStack.removeLastOrNull()
                                    }
                                } else {
                                    popBackStack()
                                    pushSingleTop(RememberScreen.Settings)
                                }
                            }
                            HelpScreen(
                                onBack = { popBackStack() },
                                onOpenAppSection = { sectionKey ->
                                    settingsHighlightSection = sectionKey
                                    goToSettingsFromHelp()
                                },
                                helpVm = helpVm,
                                initialFocusSectionId = key.focusSection,
                            )
                        }

                        entry<RememberScreen.DevOptions>(
                            metadata = mapOf(NAV_ENTRY_ROLE_METADATA_KEY to RememberNavTransitionRole.DevOptions),
                        ) {
                            CompositionLocalProvider(
                                LocalSharedTransitionScope provides sharedTransitionScope,
                                LocalNavAnimatedVisibilityScope provides LocalNavAnimatedContentScope.current,
                            ) {
                                DevOptionsRoute(onBack = { popBackStack() })
                            }
                        }
                    },
            )
        }

        // PARITY with FilePipe: the tab chrome (nav pill / rail, alert FAB, per-tab FAB, snackbar host)
        // lives OUTSIDE the NavDisplay and is gated on whether the current destination is a tab. It
        // therefore survives tab-to-tab navigation instead of being torn down and rebuilt with each
        // tab's destination, and it cannot display a tab the NavDisplay isn't showing.
        CompositionLocalProvider(
            LocalSharedTransitionScope provides sharedTransitionScope,
        ) {
            MainTabScaffold(
                repository = repository,
                currentTab = currentMainTab ?: MainTab.Notes,
                chromeVisible = onMainTab,
                useDualPaneMode = useDualPaneMode,
                onTabSelected = openMainTab,
                onCreateNote = {
                    if (useDualPaneMode && createNoteInPane != null) {
                        createNoteInPane?.invoke()
                    } else {
                        pushSingleTop(RememberScreen.EditContent(type = NoteKind.NOTE))
                    }
                },
                onCreateList = {
                    if (useDualPaneMode && createListInPane != null) {
                        createListInPane?.invoke()
                    } else {
                        pushSingleTop(RememberScreen.EditContent(type = NoteKind.LIST))
                    }
                },
                onImportGoogleTasks = { pushSingleTop(RememberScreen.GoogleTasksImport) },
                historySection = historySection,
                historyVisibleItemCount = historyVisibleItemCount,
                updateBarState = updateBarState,
                onUpdateClick = onUpdateClick,
                onDismissUpdateAvailable = onDismissUpdateAvailable,
                onInstallUpdate = onInstallUpdate,
                alertSummary = alertSummary,
                blockedReminderCount = blockedReminderCount,
                alertBarsExpanded = alertBarsExpanded,
                onAlertBarsExpandedChange = { expanded -> alertBarsExpanded = expanded },
                selectionChromeState =
                    if (useDualPaneMode) {
                        null
                    } else {
                        when (currentMainTab) {
                            MainTab.Notes -> notesSelectionChrome
                            MainTab.History -> historySelectionChrome
                            MainTab.Settings, null -> null
                        }
                    },
            ) { closeRevealRequest ->
                // Lets the editor's Behavior sheet open Help at a subsection; see LocalOpenHelp.
                // Pushed on top, so Back returns to the editor with its state intact.
                CompositionLocalProvider(
                    LocalOpenHelp provides { focusSection ->
                        pushSingleTop(RememberScreen.Help(focusSection))
                    },
                ) {
                    navDisplayContent(rememberUpdatedState(closeRevealRequest))
                }
            }
        }
    }
}

private fun AnimatedContentTransitionScope<Scene<NavKey>>.rememberNavTransition(
    isPop: Boolean,
    reducedMotion: Boolean,
    verticalMotion: Boolean,
    spatialSpec: FiniteAnimationSpec<IntOffset>,
    fadeInSpec: FiniteAnimationSpec<Float>,
    fadeOutSpec: FiniteAnimationSpec<Float>,
    devOptionsFadeSpec: FiniteAnimationSpec<Float>,
): ContentTransform {
    if (reducedMotion) {
        return EnterTransition.None togetherWith ExitTransition.None
    }
    val initialRole =
        initialState.entries
            .lastOrNull()
            ?.metadata
            ?.get(NAV_ENTRY_ROLE_METADATA_KEY) as? RememberNavTransitionRole
    val targetRole =
        targetState.entries
            .lastOrNull()
            ?.metadata
            ?.get(NAV_ENTRY_ROLE_METADATA_KEY) as? RememberNavTransitionRole

    if (initialRole == RememberNavTransitionRole.DevOptions || targetRole == RememberNavTransitionRole.DevOptions) {
        return fadeIn(animationSpec = devOptionsFadeSpec) togetherWith fadeOut(animationSpec = devOptionsFadeSpec)
    }
    if (initialRole == RememberNavTransitionRole.EditContent ||
        targetRole == RememberNavTransitionRole.EditContent ||
        initialRole == RememberNavTransitionRole.ExternalLaunch ||
        targetRole == RememberNavTransitionRole.ExternalLaunch
    ) {
        return fadeIn(animationSpec = fadeInSpec) togetherWith fadeOut(animationSpec = fadeOutSpec)
    }

    val initialOrdinal = initialRole?.let(mainTabRoleOrdinals::get)
    val targetOrdinal = targetRole?.let(mainTabRoleOrdinals::get)
    if (initialOrdinal != null && targetOrdinal != null) {
        return if (initialOrdinal == targetOrdinal) {
            fadeIn(animationSpec = fadeInSpec) togetherWith fadeOut(animationSpec = fadeOutSpec)
        } else if (targetOrdinal > initialOrdinal) {
            if (verticalMotion) {
                (slideInVertically(animationSpec = spatialSpec) { it } + fadeIn(animationSpec = fadeInSpec)) togetherWith
                    (slideOutVertically(animationSpec = spatialSpec) { -it / 3 } + fadeOut(animationSpec = fadeOutSpec))
            } else {
                (slideInHorizontally(animationSpec = spatialSpec) { it } + fadeIn(animationSpec = fadeInSpec)) togetherWith
                    (slideOutHorizontally(animationSpec = spatialSpec) { -it / 3 } + fadeOut(animationSpec = fadeOutSpec))
            }
        } else {
            if (verticalMotion) {
                (slideInVertically(animationSpec = spatialSpec) { -it } + fadeIn(animationSpec = fadeInSpec)) togetherWith
                    (slideOutVertically(animationSpec = spatialSpec) { it } + fadeOut(animationSpec = fadeOutSpec))
            } else {
                (slideInHorizontally(animationSpec = spatialSpec) { -it } + fadeIn(animationSpec = fadeInSpec)) togetherWith
                    (slideOutHorizontally(animationSpec = spatialSpec) { it } + fadeOut(animationSpec = fadeOutSpec))
            }
        }
    }

    // Re-rooting out of OnboardingPermissions shrinks the back stack (2 -> 1), which NavDisplay
    // routes through popTransitionSpec; treat forward exit into Notes as a push (right-to-left).
    // PARITY: matches FilePipe's OnboardingRuleWizard forward-exit rule in AppNavigation.kt.
    val effectiveIsPop =
        if (initialRole == RememberNavTransitionRole.OnboardingPermissions &&
            targetRole != RememberNavTransitionRole.OnboardingTitle
        ) {
            false
        } else {
            isPop
        }

    return if (effectiveIsPop) {
        (slideInHorizontally(animationSpec = spatialSpec) { -it } + fadeIn(animationSpec = fadeInSpec)) togetherWith
            (slideOutHorizontally(animationSpec = spatialSpec) { it } + fadeOut(animationSpec = fadeOutSpec))
    } else {
        (slideInHorizontally(animationSpec = spatialSpec) { it } + fadeIn(animationSpec = fadeInSpec)) togetherWith
            (slideOutHorizontally(animationSpec = spatialSpec) { -it / 3 } + fadeOut(animationSpec = fadeOutSpec))
    }
}

private const val REMINDER_NOTIFICATION_ALERT_WINDOW_MS = 7L * 24 * 60 * 60 * 1000

private fun updateStatePresentationKey(updateState: UpdateChromeState): String =
    when (updateState) {
        UpdateChromeState.Hidden -> "hidden"
        UpdateChromeState.Available -> "available"
        is UpdateChromeState.Downloading -> "downloading"
        UpdateChromeState.ReadyToInstall -> "ready"
    }
