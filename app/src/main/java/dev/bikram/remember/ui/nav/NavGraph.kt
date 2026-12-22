package dev.bikram.remember.ui.nav

import android.net.Uri
import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.layout.calculatePaneScaffoldDirective
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.unit.IntOffset
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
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

object Routes {
    const val ONBOARDING_TITLE = "onboardingTitle"
    const val ONBOARDING_PERMISSIONS = "onboardingPermissions"
    const val EXTERNAL_LAUNCH = "externalLaunch"

    /**
     * The three main tabs, each a **real registered destination** (see [mainTabComposable]).
     *
     * PARITY: matches FilePipe's `Screen.Rules` / `Screen.History` / `Screen.Settings`. Because these
     * are destinations, "go to a tab" is expressible as ordinary navigation - `popBackStack(route)`,
     * `navigate(route)` - instead of assigning tab state and then navigating to a shared host route.
     *
     * A previous revision hosted all three as `MainTab` state inside one `main` destination while
     * *also* keeping these constants around unregistered. That combination caused a real bug:
     * `popBackStack(Routes.SETTINGS, inclusive = false)` looked correct but could never match, so a
     * Help deep link switched the tab behind a Help screen that was never dismissed. Keep them
     * registered.
     */
    const val NOTES = "notes"
    const val HISTORY = "history"
    const val SETTINGS = "settings"
    const val EDIT_CONTENT = "editContent"
    const val EDIT_NOTE = "editNote"
    const val EDIT_LIST = "editList"
    const val GOOGLE_TASKS_IMPORT = "googleTasksImport"
    const val HELP = "help"
    const val DEV_OPTIONS = "devOptions"
    const val ARG_ID = "id"
    const val ARG_TYPE = "type"
    const val ARG_PREFILL = "prefill"
    const val ARG_FORCE_EDIT = "forceEdit"
    const val ARG_SEARCH_QUERY = "searchQuery"
    const val ARG_FOCUS_SECTION = "focusSection"
    const val TYPE_NOTE = "note"
    const val TYPE_LIST = "checklist"

    /**
     * Help, optionally opened at the subsection a HELP_FOCUS_* id names. Same shape as FilePipe's
     * `Screen.Faq.createRoute(focusSection)`.
     */
    fun help(focusSection: String = ""): String = "$HELP?$ARG_FOCUS_SECTION=$focusSection"

    fun editContent(
        id: Long?,
        type: NoteKind? = null,
        prefill: String = "",
        forceEdit: Boolean = false,
        searchQuery: String? = null,
    ): String {
        val t =
            type?.let { kind ->
                "&$ARG_TYPE=" +
                    when (kind) {
                        NoteKind.NOTE -> TYPE_NOTE
                        NoteKind.LIST -> TYPE_LIST
                    }
            } ?: ""
        val p = if (prefill.isNotEmpty()) "&$ARG_PREFILL=${Uri.encode(prefill)}" else ""
        val f = if (forceEdit) "&$ARG_FORCE_EDIT=true" else ""
        val q = searchQuery?.trim()?.takeIf { it.isNotEmpty() }?.let { "&$ARG_SEARCH_QUERY=${Uri.encode(it)}" } ?: ""
        return "$EDIT_CONTENT?${ARG_ID}=${id ?: -1L}$t$p$f$q"
    }

    fun editNote(
        id: Long?,
        prefill: String = "",
        forceEdit: Boolean = false,
        searchQuery: String? = null,
    ): String =
        editContent(
            id = id,
            type = NoteKind.NOTE,
            prefill = prefill,
            forceEdit = forceEdit,
            searchQuery = searchQuery,
        )

    fun editList(
        id: Long?,
        forceEdit: Boolean = false,
        searchQuery: String? = null,
    ): String =
        editContent(
            id = id,
            type = NoteKind.LIST,
            forceEdit = forceEdit,
            searchQuery = searchQuery,
        )

    fun noteKindFor(type: String?): NoteKind? =
        when (type) {
            TYPE_NOTE -> NoteKind.NOTE
            TYPE_LIST -> NoteKind.LIST
            else -> null
        }
}

/**
 * The destination that backs each main tab. Exhaustive `when` on purpose: a new [MainTab] will not
 * compile until it is given a route, so a tab can never silently lack a destination.
 */
private val MainTab.route: String
    get() =
        when (this) {
            MainTab.Notes -> Routes.NOTES
            MainTab.History -> Routes.HISTORY
            MainTab.Settings -> Routes.SETTINGS
        }

/** Tab order, keyed by route - drives the direction of the tab-switch slide. */
private val mainTabRouteOrdinals: Map<String, Int> =
    MainTab.entries.associate { tab -> tab.route to tab.ordinal }

/**
 * Destinations that cross-fade with a tab instead of sliding.
 *
 * The editors morph a note card into the editor with `sharedBounds`, so the tab has to cross-fade for
 * the morph to read; Dev options declares its own fade. For these the tab transition returns `null`,
 * deferring to the NavHost default so both halves of the transition agree.
 *
 * This short exception list is the whole reason Remember attaches tab transitions per destination
 * while FilePipe attaches them to the entire NavHost: FilePipe has no shared-element morph out of a
 * tab, so it can slide unconditionally.
 */
private fun crossFadesWithTab(route: String?): Boolean =
    route != null &&
        (
            route.startsWith(Routes.EDIT_CONTENT) ||
                route.startsWith(Routes.EDIT_NOTE) ||
                route.startsWith(Routes.EDIT_LIST) ||
                route == Routes.DEV_OPTIONS
        )

/**
 * Registers one main-tab destination with its transitions.
 *
 * PARITY: tab-to-tab is FilePipe's `primaryTabEnterTransition` / `primaryTabExitTransition` - the
 * directional slide keyed on tab order. Anything else slides horizontally, matching FilePipe's
 * NavHost-level default, except for [crossFadesWithTab].
 */
private fun NavGraphBuilder.mainTabComposable(
    route: String,
    reducedMotion: Boolean,
    verticalMotion: Boolean,
    spatialSpec: FiniteAnimationSpec<IntOffset>,
    fadeInSpec: FiniteAnimationSpec<Float>,
    fadeOutSpec: FiniteAnimationSpec<Float>,
    content: @Composable AnimatedContentScope.(NavBackStackEntry) -> Unit,
) = composable(
    route = route,
    enterTransition = { mainTabEnterTransition(reducedMotion, verticalMotion, spatialSpec, fadeInSpec, pop = false) },
    exitTransition = { mainTabExitTransition(reducedMotion, verticalMotion, spatialSpec, fadeOutSpec, pop = false) },
    popEnterTransition = { mainTabEnterTransition(reducedMotion, verticalMotion, spatialSpec, fadeInSpec, pop = true) },
    popExitTransition = { mainTabExitTransition(reducedMotion, verticalMotion, spatialSpec, fadeOutSpec, pop = true) },
    content = content,
)

private fun AnimatedContentTransitionScope<NavBackStackEntry>.mainTabEnterTransition(
    reducedMotion: Boolean,
    verticalMotion: Boolean,
    spatialSpec: FiniteAnimationSpec<IntOffset>,
    fadeInSpec: FiniteAnimationSpec<Float>,
    pop: Boolean,
): EnterTransition? {
    val initialRoute = initialState.destination.route
    val initialOrdinal = mainTabRouteOrdinals[initialRoute]
    val targetOrdinal = mainTabRouteOrdinals[targetState.destination.route]

    // Tab to tab: slide in from the edge we are travelling from, per tab order.
    if (initialOrdinal != null && targetOrdinal != null) {
        if (reducedMotion) return EnterTransition.None
        // The same tab on both sides means the back stack was rebuilt under us, not that the user
        // moved between tabs. There is no relative position to convey, so either slide direction
        // would be a lie about where the screen came from.
        if (initialOrdinal == targetOrdinal) return fadeIn(animationSpec = fadeInSpec)
        val offset: (Int) -> Int = if (targetOrdinal > initialOrdinal) { size -> size } else { size -> -size }
        return if (verticalMotion) {
            slideInVertically(animationSpec = spatialSpec, initialOffsetY = offset)
        } else {
            slideInHorizontally(animationSpec = spatialSpec, initialOffsetX = offset)
        } + fadeIn(animationSpec = fadeInSpec)
    }

    if (crossFadesWithTab(initialRoute)) return null
    if (reducedMotion) return EnterTransition.None
    // Entering a tab from any other screen (Help, Google Tasks import, onboarding): FilePipe's
    // NavHost-level default. A pop comes back in from the left, a forward navigation from the right.
    return slideInHorizontally(animationSpec = spatialSpec) { size -> if (pop) -size else size } +
        fadeIn(animationSpec = fadeInSpec)
}

private fun AnimatedContentTransitionScope<NavBackStackEntry>.mainTabExitTransition(
    reducedMotion: Boolean,
    verticalMotion: Boolean,
    spatialSpec: FiniteAnimationSpec<IntOffset>,
    fadeOutSpec: FiniteAnimationSpec<Float>,
    pop: Boolean,
): ExitTransition? {
    val targetRoute = targetState.destination.route
    val initialOrdinal = mainTabRouteOrdinals[initialState.destination.route]
    val targetOrdinal = mainTabRouteOrdinals[targetRoute]

    if (initialOrdinal != null && targetOrdinal != null) {
        if (reducedMotion) return ExitTransition.None
        if (initialOrdinal == targetOrdinal) return fadeOut(animationSpec = fadeOutSpec)
        val offset: (Int) -> Int =
            if (targetOrdinal > initialOrdinal) { size -> -size / 3 } else { size -> size }
        return if (verticalMotion) {
            slideOutVertically(animationSpec = spatialSpec, targetOffsetY = offset)
        } else {
            slideOutHorizontally(animationSpec = spatialSpec, targetOffsetX = offset)
        } + fadeOut(animationSpec = fadeOutSpec)
    }

    if (crossFadesWithTab(targetRoute)) return null
    if (reducedMotion) return ExitTransition.None
    return slideOutHorizontally(animationSpec = spatialSpec) { size -> if (pop) size else -size / 3 } +
        fadeOut(animationSpec = fadeOutSpec)
}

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
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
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
    // PARITY with FilePipe: the selected tab is derived from the back stack, not held as state.
    // There is exactly one source of truth, so the chrome can never show a tab the NavHost isn't
    // actually displaying (which is what let a Help deep link switch tabs behind a live Help screen).
    val currentMainTab =
        MainTab.entries.firstOrNull { tab ->
            currentDestination?.hierarchy?.any { it.route == tab.route } == true
        }
    val onMainTab = currentMainTab != null
    var alertBarsExpanded by rememberSaveable { mutableStateOf(false) }
    var lastPresentedAlertKey by rememberSaveable { mutableStateOf<String?>(null) }
    var createNoteInPane by remember { mutableStateOf<(() -> Unit)?>(null) }
    var createListInPane by remember { mutableStateOf<(() -> Unit)?>(null) }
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

    // Latched on the first composition that has a loaded onboarding state - the null branch above
    // returns before this point, so there is no default-value frame to guard against.
    //
    // It must be the launch-time value, never the live one: NavHost rebuilds its graph whenever
    // startDestination changes, and NavController.setGraph reacts to a graph with a different start
    // destination by clearing the whole back stack and re-navigating to the new start. Finishing
    // onboarding flips hasSeenIntro, so keying on it tore Notes down and re-entered it mid-flight,
    // which is why the home screen slid in from the left instead of from the right.
    //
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
                !introSeenAtLaunch -> Routes.ONBOARDING_TITLE
                initialExternalLaunch -> Routes.EXTERNAL_LAUNCH
                else -> Routes.NOTES
            }
        }

    /**
     * Select a main tab. Identical to FilePipe's bottom-nav / navigation-rail click handler.
     *
     * Pops to [Routes.NOTES] rather than to `graph.findStartDestination()`. Notes is always the root
     * of the back stack once tabs are reachable - both the onboarding hand-off and an external note
     * launch re-root onto it - but the graph's *nominal* start destination is whatever the app
     * launched into, which after either of those paths is no longer on the back stack at all. A
     * popUpTo that matches nothing silently pops nothing, so tab taps would stack up instead of
     * returning to the root.
     */
    val openMainTab: (MainTab) -> Unit = { selectedTab ->
        navController.navigate(selectedTab.route) {
            popUpTo(Routes.NOTES) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    /** Bring the Settings tab to the front for an external request. Mirrors FilePipe's `openSettingsRoot`. */
    val openSettingsRoot: () -> Unit = {
        if (navController.currentDestination?.route != Routes.SETTINGS) {
            val poppedToSettings = navController.popBackStack(Routes.SETTINGS, inclusive = false)
            if (!poppedToSettings) {
                navController.navigate(Routes.SETTINGS) {
                    popUpTo(Routes.NOTES) {
                        saveState = true
                    }
                    launchSingleTop = true
                }
            }
        }
    }

    // Collected only while this activity is RESUMED. The launch action is an app-scoped flow, so an
    // outgoing activity instance that is on its way out (an intent carrying FLAG_ACTIVITY_CLEAR_TASK
    // finishes the running instance, and it is destroyed only after the replacement has resumed) would
    // otherwise consume the action with its own doomed NavController, leaving the fresh instance with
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
                        is LaunchAction.NewNote -> navController.navigate(Routes.editNote(null, action.prefill))
                        LaunchAction.NewList -> navController.navigate(Routes.editList(null))
                        is LaunchAction.OpenNote -> {
                            val note = repository.get(action.id)
                            if (note == null) {
                                if (action.externalLaunch) {
                                    navController.navigate(Routes.NOTES) {
                                        popUpTo(navController.graph.id) {
                                            inclusive = true
                                        }
                                        launchSingleTop = true
                                    }
                                }
                                handled = true
                                return@collectLatest
                            }
                            navController.openEditRouteFor(note, forceEdit = action.forceEdit, externalLaunch = action.externalLaunch)
                        }
                        LaunchAction.ShowNotesHome -> {
                            if (navController.currentDestination?.route != Routes.NOTES) {
                                navController.navigate(Routes.NOTES) {
                                    popUpTo(navController.graph.id) {
                                        inclusive = true
                                    }
                                    launchSingleTop = true
                                }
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
                            navController.navigate(Routes.GOOGLE_TASKS_IMPORT) {
                                launchSingleTop = true
                            }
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
    androidx.compose.animation.SharedTransitionLayout {
        // Passed as a State, not an Int: NavHost keys its remembered graph on the builder lambda, so
        // capturing a value that changes on every tab tap would rebuild the whole graph mid-navigation.
        // A State has stable identity, and the .value read happens inside the tab content instead.
        // Navigation 2.10.0 added a built-in scale/shrink default (scaleOut(0.7f)) for the
        // predictive-back gesture preview when NavHost's predictivePop*Transition params aren't
        // set, replacing the previous behavior where popEnterTransition/popExitTransition
        // (mainTabEnterTransition/mainTabExitTransition below) doubled as that preview. Reuse the
        // exact same tab-slide logic here instead, so predictive back looks the same as it did
        // pre-2.10.0. Parity: FilePipe hit and fixed the same regression in AppNavigation.kt
        // (primaryTabEnterTransition/primaryTabExitTransition), confirming plain
        // navSpatialSpec/navFadeInSpec/navFadeOutSpec (spring-based, from MaterialTheme.motionScheme)
        // scrub fine with the gesture there - an earlier attempt here to blame the spring for a
        // missing-slide bug was wrong; the bug was simply a fadeIn()/fadeOut()-only override with
        // no slideIn/slideOut at all.
        val navHostContent: @Composable (State<Int>) -> Unit = { closeNotesRevealRequest ->
            NavHost(
                navController = navController,
                startDestination = lockedStartDestination,
                modifier = Modifier.fillMaxSize(),
                predictivePopEnterTransition = {
                    mainTabEnterTransition(reducedMotion, useDualPaneMode, navSpatialSpec, navFadeInSpec, pop = true)
                        ?: (if (reducedMotion) EnterTransition.None else fadeIn(animationSpec = navFadeInSpec))
                },
                predictivePopExitTransition = {
                    mainTabExitTransition(reducedMotion, useDualPaneMode, navSpatialSpec, navFadeOutSpec, pop = true)
                        ?: (if (reducedMotion) ExitTransition.None else fadeOut(animationSpec = navFadeOutSpec))
                },
            ) {
                composable(
                    route = Routes.ONBOARDING_TITLE,
                    enterTransition = {
                        if (initialState.destination.route == Routes.ONBOARDING_PERMISSIONS) {
                            if (reducedMotion) {
                                EnterTransition.None
                            } else {
                                slideInHorizontally(animationSpec = navSpatialSpec) { -it } +
                                    fadeIn(animationSpec = navFadeInSpec)
                            }
                        } else {
                            null
                        }
                    },
                    exitTransition = {
                        if (targetState.destination.route == Routes.ONBOARDING_PERMISSIONS) {
                            if (reducedMotion) {
                                ExitTransition.None
                            } else {
                                slideOutHorizontally(animationSpec = navSpatialSpec) { -it / 3 } +
                                    fadeOut(animationSpec = navFadeOutSpec)
                            }
                        } else {
                            null
                        }
                    },
                ) {
                    OnboardingTitleScreen(
                        onLetsBegin = {
                            navController.navigate(Routes.ONBOARDING_PERMISSIONS)
                        },
                    )
                }

                composable(
                    route = Routes.ONBOARDING_PERMISSIONS,
                    enterTransition = {
                        if (initialState.destination.route == Routes.ONBOARDING_TITLE) {
                            if (reducedMotion) {
                                EnterTransition.None
                            } else {
                                slideInHorizontally(animationSpec = navSpatialSpec) { it } +
                                    fadeIn(animationSpec = navFadeInSpec)
                            }
                        } else {
                            null
                        }
                    },
                    exitTransition = {
                        if (targetState.destination.route == Routes.ONBOARDING_TITLE ||
                            targetState.destination.route == Routes.NOTES
                        ) {
                            if (reducedMotion) {
                                ExitTransition.None
                            } else {
                                slideOutHorizontally(animationSpec = navSpatialSpec) { -it / 3 } +
                                    fadeOut(animationSpec = navFadeOutSpec)
                            }
                        } else {
                            null
                        }
                    },
                    popEnterTransition = {
                        if (initialState.destination.route == Routes.ONBOARDING_TITLE) {
                            if (reducedMotion) {
                                EnterTransition.None
                            } else {
                                slideInHorizontally(animationSpec = navSpatialSpec) { it } +
                                    fadeIn(animationSpec = navFadeInSpec)
                            }
                        } else {
                            null
                        }
                    },
                    popExitTransition = {
                        if (targetState.destination.route == Routes.ONBOARDING_TITLE) {
                            if (reducedMotion) {
                                ExitTransition.None
                            } else {
                                slideOutHorizontally(animationSpec = navSpatialSpec) { it } +
                                    fadeOut(animationSpec = navFadeOutSpec)
                            }
                        } else {
                            null
                        }
                    },
                ) {
                    OnboardingPermissionsScreen(
                        onContinue = {
                            onboardingScope.launch {
                                onboardingPrefs.markIntroSeen()
                                navController.navigate(Routes.NOTES) {
                                    popUpTo(navController.graph.id) {
                                        inclusive = true
                                    }
                                }
                            }
                        },
                    )
                }

                composable(Routes.EXTERNAL_LAUNCH) {
                    Box(modifier = Modifier.fillMaxSize())
                }

                mainTabComposable(
                    route = Routes.NOTES,
                    reducedMotion = reducedMotion,
                    verticalMotion = useDualPaneMode,
                    spatialSpec = navSpatialSpec,
                    fadeInSpec = navFadeInSpec,
                    fadeOutSpec = navFadeOutSpec,
                ) {
                    androidx.compose.runtime.CompositionLocalProvider(
                        LocalNavAnimatedVisibilityScope provides this@mainTabComposable,
                    ) {
                        if (useDualPaneMode) {
                            NotesTwoPaneRoute(
                                paneScaffoldDirective = paneScaffoldDirective,
                                interactionPrefs = interactionPrefs,
                                appScope = appScope,
                                closeRevealRequest = closeNotesRevealRequest.value,
                                onOpenIntro = { navController.navigate(Routes.ONBOARDING_TITLE) },
                                onImportGoogleTasks = { navController.navigate(Routes.GOOGLE_TASKS_IMPORT) },
                                onOpenNoteInSinglePane = { note, forceEdit, searchQuery ->
                                    navController.openEditRouteFor(note, forceEdit, searchQuery = searchQuery)
                                },
                                onCreateNoteInSinglePane = { navController.navigate(Routes.editNote(null)) },
                                onCreateListInSinglePane = { navController.navigate(Routes.editList(null)) },
                                onRegisterCreateNoteInPane = { callback -> createNoteInPane = callback },
                                onRegisterCreateListInPane = { callback -> createListInPane = callback },
                            )
                        } else {
                            HomeRoute(
                                interactionPrefs = interactionPrefs,
                                closeRevealRequest = closeNotesRevealRequest.value,
                                onOpenNote = { note, forceEdit, searchQuery ->
                                    navController.openEditRouteFor(note, forceEdit, searchQuery = searchQuery)
                                },
                                onCreateNote = { navController.navigate(Routes.editNote(null)) },
                                onCreateList = { navController.navigate(Routes.editList(null)) },
                            )
                        }
                    }
                }

                mainTabComposable(
                    route = Routes.HISTORY,
                    reducedMotion = reducedMotion,
                    verticalMotion = useDualPaneMode,
                    spatialSpec = navSpatialSpec,
                    fadeInSpec = navFadeInSpec,
                    fadeOutSpec = navFadeOutSpec,
                ) {
                    androidx.compose.runtime.CompositionLocalProvider(
                        LocalNavAnimatedVisibilityScope provides this@mainTabComposable,
                    ) {
                        if (useDualPaneMode) {
                            HistoryTwoPaneRoute(
                                paneScaffoldDirective = paneScaffoldDirective,
                                interactionPrefs = interactionPrefs,
                                appScope = appScope,
                                onOpenIntro = { navController.navigate(Routes.ONBOARDING_TITLE) },
                                section = historySection,
                                onSectionChange = { selectedSection -> historySection = selectedSection },
                                onVisibleItemCountChange = { visibleItemCount ->
                                    historyVisibleItemCount = visibleItemCount
                                },
                                onOpenNoteInSinglePane = { note, forceEdit ->
                                    navController.openEditRouteFor(note, forceEdit)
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
                                onOpenNote = { note, forceEdit -> navController.openEditRouteFor(note, forceEdit) },
                            )
                        }
                    }
                }

                mainTabComposable(
                    route = Routes.SETTINGS,
                    reducedMotion = reducedMotion,
                    verticalMotion = useDualPaneMode,
                    spatialSpec = navSpatialSpec,
                    fadeInSpec = navFadeInSpec,
                    fadeOutSpec = navFadeOutSpec,
                ) {
                    androidx.compose.runtime.CompositionLocalProvider(
                        LocalNavAnimatedVisibilityScope provides this@mainTabComposable,
                    ) {
                        if (useDualPaneMode) {
                            SettingsTwoPaneRoute(
                                paneScaffoldDirective = paneScaffoldDirective,
                                onOpenIntro = { navController.navigate(Routes.ONBOARDING_TITLE) },
                                onOpenHelp = { navController.navigate(Routes.help()) },
                                onOpenDevOptions = { navController.navigate(Routes.DEV_OPTIONS) },
                                updateVm = updateVm,
                                onUpdateCheckStarted = handleUpdateCheckStarted,
                                onShareApp = shareApp,
                                highlightSectionKey = settingsHighlightSection,
                                onHighlightHandled = { settingsHighlightSection = null },
                            )
                        } else {
                            SettingsRoute(
                                onOpenIntro = { navController.navigate(Routes.ONBOARDING_TITLE) },
                                onOpenHelp = { navController.navigate(Routes.help()) },
                                onOpenDevOptions = { navController.navigate(Routes.DEV_OPTIONS) },
                                updateVm = updateVm,
                                onUpdateCheckStarted = handleUpdateCheckStarted,
                                highlightSectionKey = settingsHighlightSection,
                                onHighlightHandled = { settingsHighlightSection = null },
                            )
                        }
                    }
                }

                composable(
                    route = "${Routes.EDIT_CONTENT}?${Routes.ARG_ID}={${Routes.ARG_ID}}&${Routes.ARG_TYPE}={${Routes.ARG_TYPE}}&${Routes.ARG_PREFILL}={${Routes.ARG_PREFILL}}&${Routes.ARG_FORCE_EDIT}={${Routes.ARG_FORCE_EDIT}}&${Routes.ARG_SEARCH_QUERY}={${Routes.ARG_SEARCH_QUERY}}",
                    arguments =
                        listOf(
                            navArgument(Routes.ARG_ID) {
                                type = NavType.LongType
                                defaultValue = -1L
                            },
                            navArgument(Routes.ARG_TYPE) {
                                type = NavType.StringType
                                defaultValue = ""
                            },
                            navArgument(Routes.ARG_PREFILL) {
                                type = NavType.StringType
                                defaultValue = ""
                            },
                            navArgument(Routes.ARG_FORCE_EDIT) {
                                type = NavType.BoolType
                                defaultValue = false
                            },
                            navArgument(Routes.ARG_SEARCH_QUERY) {
                                type = NavType.StringType
                                defaultValue = ""
                            },
                        ),
                ) { entry ->
                    val id = entry.arguments?.getLong(Routes.ARG_ID) ?: -1L
                    val requestedType = entry.arguments?.getString(Routes.ARG_TYPE).orEmpty()
                    val forceEdit = entry.arguments?.getBoolean(Routes.ARG_FORCE_EDIT) ?: false
                    val initialSearchQuery =
                        entry.arguments
                            ?.getString(Routes.ARG_SEARCH_QUERY)
                            ?.takeIf { it.isNotBlank() }
                    var resolvedKind by remember(id, requestedType) {
                        mutableStateOf(
                            Routes.noteKindFor(requestedType)
                                ?: if (id <= 0) NoteKind.NOTE else null,
                        )
                    }
                    LaunchedEffect(id, requestedType) {
                        if (resolvedKind == null && id > 0) {
                            resolvedKind = repository.get(id)?.note?.kind ?: NoteKind.NOTE
                        }
                    }
                    // Back and up are the same plain pop, including for an editor opened from outside
                    // the app: openEditRouteFor plants the Notes tab underneath such an editor, so
                    // there is always something to pop to.
                    val leaveEditor = {
                        navController.popBackStack()
                        Unit
                    }
                    androidx.compose.runtime.CompositionLocalProvider(
                        LocalSharedTransitionScope provides this@SharedTransitionLayout,
                        LocalNavAnimatedVisibilityScope provides this@composable,
                    ) {
                        when (resolvedKind) {
                            NoteKind.LIST ->
                                EditListRoute(
                                    appScope = appScope,
                                    noteId = id.takeIf { it > 0 },
                                    forceEdit = forceEdit,
                                    initialSearchQuery = initialSearchQuery,
                                    onConvertedToNote = { resolvedKind = NoteKind.NOTE },
                                    onBack = leaveEditor,
                                    onNavigateUp = leaveEditor,
                                )
                            NoteKind.NOTE ->
                                EditNoteRoute(
                                    appScope = appScope,
                                    noteId = id.takeIf { it > 0 },
                                    forceEdit = forceEdit,
                                    initialSearchQuery = initialSearchQuery,
                                    onConvertedToList = { resolvedKind = NoteKind.LIST },
                                    onBack = leaveEditor,
                                    onNavigateUp = leaveEditor,
                                )
                            null -> Box(modifier = Modifier.fillMaxSize())
                        }
                    }
                }

                composable(
                    route = "${Routes.EDIT_NOTE}?${Routes.ARG_ID}={${Routes.ARG_ID}}&${Routes.ARG_PREFILL}={${Routes.ARG_PREFILL}}&${Routes.ARG_FORCE_EDIT}={${Routes.ARG_FORCE_EDIT}}",
                    arguments =
                        listOf(
                            navArgument(Routes.ARG_ID) {
                                type = NavType.LongType
                                defaultValue = -1L
                            },
                            navArgument(Routes.ARG_PREFILL) {
                                type = NavType.StringType
                                defaultValue = ""
                            },
                            navArgument(Routes.ARG_FORCE_EDIT) {
                                type = NavType.BoolType
                                defaultValue = false
                            },
                        ),
                ) { entry ->
                    val id = entry.arguments?.getLong(Routes.ARG_ID) ?: -1L
                    val forceEdit = entry.arguments?.getBoolean(Routes.ARG_FORCE_EDIT) ?: false
                    // Back and up are the same plain pop, including for an editor opened from outside
                    // the app: openEditRouteFor plants the Notes tab underneath such an editor, so
                    // there is always something to pop to.
                    val leaveEditor = {
                        navController.popBackStack()
                        Unit
                    }
                    androidx.compose.runtime.CompositionLocalProvider(
                        LocalSharedTransitionScope provides this@SharedTransitionLayout,
                        LocalNavAnimatedVisibilityScope provides this@composable,
                    ) {
                        EditNoteRoute(
                            appScope = appScope,
                            noteId = id.takeIf { it > 0 },
                            forceEdit = forceEdit,
                            onConvertedToList = { convertedId ->
                                navController.navigate("${Routes.EDIT_LIST}?${Routes.ARG_ID}=$convertedId") {
                                    popUpTo(entry.destination.id) { inclusive = true }
                                }
                            },
                            onBack = leaveEditor,
                            onNavigateUp = leaveEditor,
                        )
                    }
                }

                composable(Routes.GOOGLE_TASKS_IMPORT) {
                    androidx.compose.runtime.CompositionLocalProvider(
                        LocalSharedTransitionScope provides this@SharedTransitionLayout,
                        LocalNavAnimatedVisibilityScope provides this@composable,
                    ) {
                        val importContext = androidx.compose.ui.platform.LocalContext.current
                        val appSnackbarHostState = dev.bikram.remember.ui.theme.LocalSnackbarHostState.current
                        GoogleTasksImportRoute(
                            onBack = { navController.popBackStack() },
                            initialJsonText = pendingImportJsonText,
                            onInitialJsonTextConsumed = { pendingImportJsonText = null },
                            // App-scoped, so the restore's follow-up warnings survive the screen closing.
                            onBackupRestored = { result ->
                                appScope.launch { showBackupRestoreOutcome(importContext, appSnackbarHostState, result) }
                            },
                        )
                    }
                }

                composable(
                    route = "${Routes.HELP}?${Routes.ARG_FOCUS_SECTION}={${Routes.ARG_FOCUS_SECTION}}",
                    arguments =
                        listOf(
                            navArgument(Routes.ARG_FOCUS_SECTION) {
                                type = NavType.StringType
                                defaultValue = ""
                            },
                        ),
                    enterTransition = {
                        if (reducedMotion) {
                            EnterTransition.None
                        } else {
                            slideInHorizontally(animationSpec = navSpatialSpec) { it } +
                                fadeIn(animationSpec = navFadeInSpec)
                        }
                    },
                    exitTransition = {
                        if (reducedMotion) {
                            ExitTransition.None
                        } else {
                            slideOutHorizontally(animationSpec = navSpatialSpec) { it } +
                                fadeOut(animationSpec = navFadeOutSpec)
                        }
                    },
                    popEnterTransition = {
                        if (reducedMotion) {
                            EnterTransition.None
                        } else {
                            slideInHorizontally(animationSpec = navSpatialSpec) { it } +
                                fadeIn(animationSpec = navFadeInSpec)
                        }
                    },
                    popExitTransition = {
                        if (reducedMotion) {
                            ExitTransition.None
                        } else {
                            slideOutHorizontally(animationSpec = navSpatialSpec) { it } +
                                fadeOut(animationSpec = navFadeOutSpec)
                        }
                    },
                ) { helpEntry ->
                    /**
                     * Open the Settings section a help deep link points at, dismissing the help
                     * screen on the way.
                     *
                     * Identical to FilePipe's `goToSettingsFromHelp`, now that Settings is a real
                     * destination in both apps. The fallback branch pops explicitly because the
                     * observable result must be that the target section is selected AND the help
                     * screen is gone - a bare `navigate` would leave help on the back stack under
                     * the Settings tab.
                     */
                    val goToSettingsFromHelp: () -> Unit = {
                        val poppedToExistingSettings =
                            navController.popBackStack(Routes.SETTINGS, inclusive = false)
                        if (!poppedToExistingSettings) {
                            navController.popBackStack()
                            navController.navigate(Routes.SETTINGS) { launchSingleTop = true }
                        }
                    }
                    HelpScreen(
                        onBack = { navController.popBackStack() },
                        onOpenAppSection = { sectionKey ->
                            settingsHighlightSection = sectionKey
                            goToSettingsFromHelp()
                        },
                        helpVm = helpVm,
                        initialFocusSectionId = helpEntry.arguments?.getString(Routes.ARG_FOCUS_SECTION).orEmpty(),
                    )
                }

                composable(
                    route = Routes.DEV_OPTIONS,
                    enterTransition = {
                        if (reducedMotion) {
                            EnterTransition.None
                        } else {
                            fadeIn(animationSpec = devOptionsFadeSpec)
                        }
                    },
                    exitTransition = {
                        if (reducedMotion) {
                            ExitTransition.None
                        } else {
                            fadeOut(animationSpec = devOptionsFadeSpec)
                        }
                    },
                    popEnterTransition = {
                        if (reducedMotion) {
                            EnterTransition.None
                        } else {
                            fadeIn(animationSpec = devOptionsFadeSpec)
                        }
                    },
                    popExitTransition = {
                        if (reducedMotion) {
                            ExitTransition.None
                        } else {
                            fadeOut(animationSpec = devOptionsFadeSpec)
                        }
                    },
                ) {
                    androidx.compose.runtime.CompositionLocalProvider(
                        LocalSharedTransitionScope provides this@SharedTransitionLayout,
                        LocalNavAnimatedVisibilityScope provides this@composable,
                    ) {
                        DevOptionsRoute(onBack = { navController.popBackStack() })
                    }
                }

                composable(
                    route = "${Routes.EDIT_LIST}?${Routes.ARG_ID}={${Routes.ARG_ID}}&${Routes.ARG_FORCE_EDIT}={${Routes.ARG_FORCE_EDIT}}",
                    arguments =
                        listOf(
                            navArgument(Routes.ARG_ID) {
                                type = NavType.LongType
                                defaultValue = -1L
                            },
                            navArgument(Routes.ARG_FORCE_EDIT) {
                                type = NavType.BoolType
                                defaultValue = false
                            },
                        ),
                ) { entry ->
                    val id = entry.arguments?.getLong(Routes.ARG_ID) ?: -1L
                    val forceEdit = entry.arguments?.getBoolean(Routes.ARG_FORCE_EDIT) ?: false
                    // Back and up are the same plain pop, including for an editor opened from outside
                    // the app: openEditRouteFor plants the Notes tab underneath such an editor, so
                    // there is always something to pop to.
                    val leaveEditor = {
                        navController.popBackStack()
                        Unit
                    }
                    androidx.compose.runtime.CompositionLocalProvider(
                        LocalSharedTransitionScope provides this@SharedTransitionLayout,
                        LocalNavAnimatedVisibilityScope provides this@composable,
                    ) {
                        EditListRoute(
                            appScope = appScope,
                            noteId = id.takeIf { it > 0 },
                            forceEdit = forceEdit,
                            onConvertedToNote = { convertedId ->
                                navController.navigate("${Routes.EDIT_NOTE}?${Routes.ARG_ID}=$convertedId") {
                                    popUpTo(entry.destination.id) { inclusive = true }
                                }
                            },
                            onBack = leaveEditor,
                            onNavigateUp = leaveEditor,
                        )
                    }
                }
            }
        }

        // PARITY with FilePipe: the tab chrome (nav pill / rail, alert FAB, per-tab FAB, snackbar host)
        // lives OUTSIDE the NavHost and is gated on whether the current destination is a tab. It
        // therefore survives tab-to-tab navigation instead of being torn down and rebuilt with each
        // tab's destination, and it cannot display a tab the NavHost isn't showing.
        androidx.compose.runtime.CompositionLocalProvider(
            LocalSharedTransitionScope provides this@SharedTransitionLayout,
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
                        navController.navigate(Routes.editNote(null))
                    }
                },
                onCreateList = {
                    if (useDualPaneMode && createListInPane != null) {
                        createListInPane?.invoke()
                    } else {
                        navController.navigate(Routes.editList(null))
                    }
                },
                onImportGoogleTasks = { navController.navigate(Routes.GOOGLE_TASKS_IMPORT) },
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
            ) { closeRevealRequest ->
                // Lets the editor's Behavior sheet open Help at a subsection; see LocalOpenHelp.
                // Pushed on top, so Back returns to the editor with its state intact.
                androidx.compose.runtime.CompositionLocalProvider(
                    LocalOpenHelp provides { focusSection -> navController.navigate(Routes.help(focusSection)) },
                ) {
                    navHostContent(rememberUpdatedState(closeRevealRequest))
                }
            }
        }
    }
}

/**
 * [externalLaunch] means the editor is being opened from outside the app (a reminder notification or
 * a widget) rather than from a list the user was already looking at. Such a launch replaces whatever
 * was on the back stack with the Notes tab and then opens the editor on top of it, so the editor sits
 * exactly where an in-app open would put it: leaving it is an ordinary pop that reveals the Notes tab
 * beneath, instead of a forward navigation that flashes the tab chrome over the note on its way out.
 */
private fun NavController.openEditRouteFor(
    note: NoteWithItems,
    forceEdit: Boolean = false,
    externalLaunch: Boolean = false,
    searchQuery: String? = null,
) {
    if (externalLaunch) {
        navigate(Routes.NOTES) {
            popUpTo(graph.id) {
                inclusive = true
            }
            launchSingleTop = true
        }
    }
    val route =
        when (note.note.kind) {
            NoteKind.NOTE -> Routes.editNote(note.note.id, forceEdit = forceEdit, searchQuery = searchQuery)
            NoteKind.LIST -> Routes.editList(note.note.id, forceEdit = forceEdit, searchQuery = searchQuery)
        }
    navigate(route) {
        launchSingleTop = true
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
