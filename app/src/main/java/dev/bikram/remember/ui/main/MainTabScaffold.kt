package dev.bikram.remember.ui.main

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.FloatingActionButtonMenu
import androidx.compose.material3.FloatingActionButtonMenuItem
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.WideNavigationRail
import androidx.compose.material3.WideNavigationRailDefaults
import androidx.compose.material3.WideNavigationRailItem
import androidx.compose.material3.WideNavigationRailValue
import androidx.compose.material3.adaptive.navigationsuite.ExperimentalMaterial3AdaptiveNavigationSuiteApi
import androidx.compose.material3.rememberWideNavigationRailState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.graphics.shapes.Morph
import com.kyant.backdrop.backdrops.layerBackdrop
import dev.bikram.remember.R
import dev.bikram.remember.data.NoteRepository
import dev.bikram.remember.notifications.appNotificationSettingsIntent
import dev.bikram.remember.ui.common.LocalAllowCompactControls
import dev.bikram.remember.ui.common.RememberMaterialRoundedSymbol
import dev.bikram.remember.ui.common.RememberPredictiveBackHandler
import dev.bikram.remember.ui.common.isLandscape
import dev.bikram.remember.ui.common.isSmallLandscape
import dev.bikram.remember.ui.common.rememberShareAppAction
import dev.bikram.remember.ui.components.AlertChromeSummary
import dev.bikram.remember.ui.components.AlertFloatingActionButtonMenu
import dev.bikram.remember.ui.components.RememberConfirmDialog
import dev.bikram.remember.ui.components.RememberFloatingActionButton
import dev.bikram.remember.ui.components.RememberIconButton
import dev.bikram.remember.ui.components.SelectionActionItem
import dev.bikram.remember.ui.components.SelectionChromeState
import dev.bikram.remember.ui.components.UpdateChromeState
import dev.bikram.remember.ui.edit.DEFAULT_LIST_HEADER_SYMBOL
import dev.bikram.remember.ui.edit.DEFAULT_NOTE_HEADER_SYMBOL
import dev.bikram.remember.ui.feedback.appClickable
import dev.bikram.remember.ui.history.HistorySection
import dev.bikram.remember.ui.nav.LocalNavAnimatedVisibilityScope
import dev.bikram.remember.ui.nav.LocalSharedTransitionScope
import dev.bikram.remember.ui.theme.GradientBackground
import dev.bikram.remember.ui.theme.LiquidGlassBackdropHost
import dev.bikram.remember.ui.theme.LocalGradientBackgroundColors
import dev.bikram.remember.ui.theme.LocalIsDark
import dev.bikram.remember.ui.theme.LocalLiquidGlass
import dev.bikram.remember.ui.theme.LocalLiquidGlassBackdrop
import dev.bikram.remember.ui.theme.LocalUseGradient
import dev.bikram.remember.ui.theme.MorphPolygonShape
import dev.bikram.remember.ui.theme.defaultLiquidGlassTint
import dev.bikram.remember.ui.theme.reducedMotionAwareSpec
import dev.bikram.remember.ui.theme.rememberLiquidGlass
import dev.bikram.remember.ui.theme.rememberScreenLiquidGlassBackdrop
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

enum class MainTab(
    @param:androidx.annotation.StringRes val labelRes: Int,
    val symbolName: String,
) {
    Notes(R.string.main_tab_notes, "notes"),
    History(R.string.main_tab_history, "history"),
    Settings(R.string.main_tab_settings, "settings"),
}

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
    ExperimentalMaterial3AdaptiveNavigationSuiteApi::class,
    ExperimentalSharedTransitionApi::class,
)
@Composable
fun MainTabScaffold(
    repository: NoteRepository,
    currentTab: MainTab,
    chromeVisible: Boolean = true,
    useDualPaneMode: Boolean = false,
    onTabSelected: (MainTab) -> Unit,
    onCreateNote: () -> Unit,
    onCreateList: () -> Unit,
    onImportGoogleTasks: () -> Unit,
    historySection: HistorySection,
    historyVisibleItemCount: Int,
    updateBarState: UpdateChromeState,
    onUpdateClick: () -> Unit,
    onDismissUpdateAvailable: () -> Unit,
    onInstallUpdate: () -> Unit,
    alertSummary: AlertChromeSummary,
    blockedReminderCount: Int,
    alertBarsExpanded: Boolean,
    onAlertBarsExpandedChange: (Boolean) -> Unit,
    selectionChromeState: SelectionChromeState? = null,
    content: @Composable (closeRevealRequest: Int) -> Unit,
) {
    var fabExpanded by rememberSaveable { mutableStateOf(false) }
    var clearTrashOpen by rememberSaveable { mutableStateOf(false) }
    var moveArchiveToTrashOpen by rememberSaveable { mutableStateOf(false) }
    var closeNotesRevealRequest by rememberSaveable { mutableIntStateOf(0) }
    val context = LocalContext.current
    val shareApp = rememberShareAppAction()
    // [chromeVisible] is the whole story. This scaffold sits OUTSIDE the NavDisplay (PARITY with
    // FilePipe, which gates its chrome on `showBottomBar`), so the caller derives visibility from
    // whether the current destination is a main tab. There is no enclosing nav AnimatedVisibility
    // scope to cross-check against any more - it used to be consulted when the scaffold lived inside
    // the single `main` destination.
    val effectiveChromeVisible = chromeVisible
    val sharedTransitionScope = LocalSharedTransitionScope.current
    val chromeOverlayModifier =
        if (sharedTransitionScope != null) {
            with(sharedTransitionScope) {
                Modifier.renderInSharedTransitionScopeOverlay(zIndexInOverlay = 10f)
            }
        } else {
            Modifier
        }
    val notificationPermissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        }
    val enableReminderNotifications = {
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            context.startActivity(appNotificationSettingsIntent(context))
        }
    }

    val scope = rememberCoroutineScope()
    val isLandscape = isLandscape()
    val isSmallLandscape = isSmallLandscape()
    val activeSelectionChrome = selectionChromeState?.takeIf { it.barActions.isNotEmpty() }
    val inSelectionChromeMode = activeSelectionChrome != null
    val hasSelectionFab = activeSelectionChrome?.fabActions?.isNotEmpty() == true
    val showTrailingFab = !inSelectionChromeMode || hasSelectionFab
    val fabUsesMenu = if (inSelectionChromeMode) hasSelectionFab else currentTab == MainTab.Notes

    LaunchedEffect(effectiveChromeVisible, currentTab, inSelectionChromeMode) {
        fabExpanded = false
    }
    val useAdaptiveNavigationRail = useDualPaneMode
    val liquidGlass = LocalLiquidGlass.current
    val tabBackdrop = rememberScreenLiquidGlassBackdrop()
    val mainContent: @Composable () -> Unit = {
        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .then(if (liquidGlass) Modifier.layerBackdrop(tabBackdrop) else Modifier),
            ) {
                content(closeNotesRevealRequest)
            }

            // Registered after tab content so pressing Back collapses an expanded FAB menu or
            // alert bar before the screen's own BackHandler clears multi-selection.
            RememberPredictiveBackHandler(enabled = effectiveChromeVisible && fabExpanded && fabUsesMenu) {
                fabExpanded = false
            }
            RememberPredictiveBackHandler(
                enabled = effectiveChromeVisible && alertBarsExpanded && !(fabExpanded && fabUsesMenu),
            ) {
                onAlertBarsExpandedChange(false)
            }

            AnimatedVisibility(
                visible = effectiveChromeVisible && ((fabExpanded && fabUsesMenu) || alertBarsExpanded),
                enter = fadeIn(reducedMotionAwareSpec(MaterialTheme.motionScheme.fastEffectsSpec())),
                exit = fadeOut(reducedMotionAwareSpec(MaterialTheme.motionScheme.fastEffectsSpec())),
                modifier = Modifier.fillMaxSize(),
            ) {
                val scrimColor =
                    if (fabExpanded && fabUsesMenu) {
                        MaterialTheme.colorScheme.scrim.copy(alpha = 0.16f)
                    } else {
                        Color.Transparent
                    }
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .background(scrimColor)
                            .appClickable(
                                onClick = {
                                    fabExpanded = false
                                    onAlertBarsExpandedChange(false)
                                },
                            ),
                )
            }

            if (effectiveChromeVisible) {
                CompositionLocalProvider(
                    LocalLiquidGlassBackdrop provides tabBackdrop,
                ) {
                    if (useAdaptiveNavigationRail) {
                        if (alertSummary.count > 0) {
                            BoxWithConstraints(modifier = Modifier.matchParentSize()) {
                                val railBarsMaxWidth = maxWidth * 0.4f - 30.dp
                                Box(
                                    modifier =
                                        Modifier
                                            .align(Alignment.BottomStart)
                                            .then(chromeOverlayModifier)
                                            .navigationBarsPadding()
                                            .padding(
                                                start = 20.dp,
                                                bottom = if (isSmallLandscape) 10.dp else 20.dp,
                                            ),
                                ) {
                                    AlertFloatingActionButtonMenu(
                                        expanded = alertBarsExpanded,
                                        onExpandedChange = { expanded ->
                                            fabExpanded = false
                                            onAlertBarsExpandedChange(expanded)
                                        },
                                        summary = alertSummary,
                                        updateState = updateBarState,
                                        blockedReminderCount = blockedReminderCount,
                                        onEnableReminderNotifications = enableReminderNotifications,
                                        onUpdateClick = onUpdateClick,
                                        onDismissUpdateAvailable = onDismissUpdateAvailable,
                                        onInstallUpdate = onInstallUpdate,
                                        barsMaxWidth = railBarsMaxWidth,
                                    )
                                }
                            }
                        }
                    } else {
                        // Single-pane chrome keeps full-size controls even on a short landscape window:
                        // it is one row of buttons over the content, so it can afford the height, and
                        // shrinking them made the same FABs a different size per orientation. The rail
                        // branch above deliberately stays compact - it shares its window with a pane of
                        // list content.
                        val statusBarInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
                        val chromeHorizontalPadding = if (inSelectionChromeMode) 16.dp else 24.dp
                        val motionScheme = MaterialTheme.motionScheme
                        val barFadeInSpec = reducedMotionAwareSpec(motionScheme.defaultEffectsSpec<Float>())
                        val barScaleInSpec = reducedMotionAwareSpec(motionScheme.defaultSpatialSpec<Float>())
                        val barFadeOutSpec = reducedMotionAwareSpec(motionScheme.fastEffectsSpec<Float>())
                        val barScaleOutSpec = reducedMotionAwareSpec(motionScheme.fastSpatialSpec<Float>())
                        val barSizeSpec = reducedMotionAwareSpec(motionScheme.defaultSpatialSpec<IntSize>())
                        var lastSelectionBarActions by remember { mutableStateOf(emptyList<SelectionActionItem>()) }
                        if (activeSelectionChrome != null) {
                            lastSelectionBarActions = activeSelectionChrome.barActions
                        }
                        CompositionLocalProvider(LocalAllowCompactControls provides false) {
                            CenteredPillWithSideFab(
                                modifier =
                                    Modifier
                                        .align(Alignment.BottomCenter)
                                        .then(chromeOverlayModifier)
                                        .fillMaxWidth()
                                        .windowInsetsPadding(WindowInsets.navigationBars)
                                        .padding(
                                            bottom = if (isLandscape) 6.dp else 12.dp,
                                            start = chromeHorizontalPadding,
                                            end = chromeHorizontalPadding,
                                        ),
                                fabGap = if (inSelectionChromeMode) 12.dp else 16.dp,
                                fabCoreSize = 56.dp,
                                fabWrapperInset = if (fabUsesMenu) NotesFabMenuButtonInset else 0.dp,
                                topClearance = statusBarInset + 16.dp,
                                centerCombinedRow = inSelectionChromeMode,
                                pill = {
                                    AnimatedContent(
                                        targetState = inSelectionChromeMode,
                                        transitionSpec = {
                                            (
                                                (
                                                    fadeIn(barFadeInSpec) +
                                                        scaleIn(
                                                            initialScale = 0.94f,
                                                            animationSpec = barScaleInSpec,
                                                        )
                                                ) togetherWith (
                                                    fadeOut(barFadeOutSpec) +
                                                        scaleOut(
                                                            targetScale = 0.94f,
                                                            animationSpec = barScaleOutSpec,
                                                        )
                                                )
                                            ).using(
                                                // Keep clip = false so AnimatedContent's default SizeTransform(clip = true)
                                                // doesn't clip the pill's drop shadow until the spring finishes settling.
                                                SizeTransform(
                                                    clip = false,
                                                    sizeAnimationSpec = { _, _ -> barSizeSpec },
                                                ),
                                            )
                                        },
                                        label = "bottom_bar_selection_swap",
                                    ) { showingSelectionBar ->
                                        if (showingSelectionBar) {
                                            RememberBulkActionBar(
                                                actions = activeSelectionChrome?.barActions ?: lastSelectionBarActions,
                                                onActionClick = { action ->
                                                    if (activeSelectionChrome != null) {
                                                        closeNotesRevealRequest++
                                                        fabExpanded = false
                                                        action.onClick()
                                                    }
                                                },
                                            )
                                        } else {
                                            RememberFloatingNavPill(
                                                currentTab = currentTab,
                                                onTabClick = { selected ->
                                                    closeNotesRevealRequest++
                                                    onTabSelected(selected)
                                                    fabExpanded = false
                                                },
                                            )
                                        }
                                    }
                                },
                                leadingFab =
                                    if (inSelectionChromeMode || alertSummary.count == 0) {
                                        null
                                    } else {
                                        {
                                            AlertFloatingActionButtonMenu(
                                                expanded = alertBarsExpanded,
                                                onExpandedChange = { expanded ->
                                                    fabExpanded = false
                                                    onAlertBarsExpandedChange(expanded)
                                                },
                                                summary = alertSummary,
                                                updateState = updateBarState,
                                                blockedReminderCount = blockedReminderCount,
                                                onEnableReminderNotifications = enableReminderNotifications,
                                                onUpdateClick = onUpdateClick,
                                                onDismissUpdateAvailable = onDismissUpdateAvailable,
                                                onInstallUpdate = onInstallUpdate,
                                                centerBarsInWindow = true,
                                            )
                                        }
                                    },
                                fab =
                                    if (!showTrailingFab) {
                                        null
                                    } else {
                                        {
                                            MainFabSlot(
                                                tab = currentTab,
                                                fabExpanded = fabExpanded,
                                                selectionFabActions = activeSelectionChrome?.fabActions.orEmpty(),
                                                onToggleFabMenu = {
                                                    closeNotesRevealRequest++
                                                    onAlertBarsExpandedChange(false)
                                                    fabExpanded = !fabExpanded
                                                },
                                                onSelectionActionClick = { action ->
                                                    closeNotesRevealRequest++
                                                    fabExpanded = false
                                                    action.onClick()
                                                },
                                                historySection = historySection,
                                                historyVisibleItemCount = historyVisibleItemCount,
                                                onClearTrashRequest = { clearTrashOpen = true },
                                                onMoveArchiveToTrashRequest = { moveArchiveToTrashOpen = true },
                                                onShareApp = shareApp,
                                                onPickImport = {
                                                    closeNotesRevealRequest++
                                                    fabExpanded = false
                                                    onImportGoogleTasks()
                                                },
                                                onPickList = {
                                                    closeNotesRevealRequest++
                                                    fabExpanded = false
                                                    onCreateList()
                                                },
                                                onPickNote = {
                                                    closeNotesRevealRequest++
                                                    fabExpanded = false
                                                    onCreateNote()
                                                },
                                            )
                                        }
                                    },
                            )
                        }
                    }
                }
            }

            androidx.compose.material3.SnackbarHost(
                hostState = dev.bikram.remember.ui.theme.LocalSnackbarHostState.current,
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(bottom = 80.dp),
            )
        }
    }

    if (effectiveChromeVisible && useAdaptiveNavigationRail) {
        Row(
            modifier =
                Modifier
                    .fillMaxSize()
                    // Landscape 3-button nav sits on a side edge, not the bottom, so the rail and
                    // both panes have to clear it. Insetting here (rather than inside the rail) keeps
                    // the theme background bleeding under the bar.
                    .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal)),
        ) {
            if (liquidGlass) {
                RememberLiquidGlassNavRail(
                    currentTab = currentTab,
                    onTabClick = { selectedTab ->
                        closeNotesRevealRequest++
                        onTabSelected(selectedTab)
                        fabExpanded = false
                    },
                )
            } else {
                val railState = rememberWideNavigationRailState()
                val railExpanded = railState.targetValue == WideNavigationRailValue.Expanded
                val railToggleLabel =
                    stringResource(
                        if (railExpanded) R.string.main_nav_rail_collapse_cd else R.string.main_nav_rail_expand_cd,
                    )
                WideNavigationRail(
                    state = railState,
                    colors =
                        WideNavigationRailDefaults.colors(
                            containerColor = Color.Transparent,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        ),
                    // Vertical only: with full systemBars the rail also absorbed the opposite edge's
                    // horizontal inset, widening itself and pushing the list pane off-centre.
                    windowInsets = WindowInsets.systemBars.only(WindowInsetsSides.Vertical),
                    modifier = Modifier.widthIn(max = 172.dp),
                    header = {
                        RememberIconButton(
                            onClick = { scope.launch { railState.toggle() } },
                            tooltipLabel = railToggleLabel,
                            modifier =
                                Modifier
                                    .padding(start = 24.dp)
                                    .semantics { contentDescription = railToggleLabel },
                        ) {
                            RememberMaterialRoundedSymbol(
                                name = if (railExpanded) "menu_open" else "menu",
                                weight = FontWeight.Medium,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                ) {
                    MainTab.entries.forEach { tabItem ->
                        WideNavigationRailItem(
                            railExpanded = railExpanded,
                            selected = currentTab == tabItem,
                            onClick = {
                                closeNotesRevealRequest++
                                onTabSelected(tabItem)
                                fabExpanded = false
                            },
                            icon = {
                                RememberMaterialRoundedSymbol(
                                    name = tabItem.symbolName,
                                    weight = FontWeight.Medium,
                                    filled = currentTab == tabItem,
                                )
                            },
                            label = {
                                Text(
                                    text = stringResource(tabItem.labelRes),
                                    style = MaterialTheme.typography.labelLargeEmphasized,
                                    fontWeight = FontWeight.Bold,
                                )
                            },
                        )
                    }
                }
            }
            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                mainContent()
            }
        }
    } else {
        // Single pane needs the same side-bar clearance as the rail branch above: in landscape the
        // 3-button nav bar sits on a side edge, and nothing else here insets content horizontally.
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal)),
        ) {
            mainContent()
        }
    }

    if (clearTrashOpen) {
        RememberConfirmDialog(
            title = stringResource(R.string.main_empty_trash_title),
            text = stringResource(R.string.main_empty_trash_subtitle),
            confirmLabel = stringResource(R.string.common_empty),
            onConfirm = {
                clearTrashOpen = false
                scope.launch { repository.emptyTrash() }
            },
            onDismiss = { clearTrashOpen = false },
            destructive = true,
        )
    }

    if (moveArchiveToTrashOpen) {
        RememberConfirmDialog(
            title = stringResource(R.string.main_move_archive_to_trash_title),
            text = stringResource(R.string.main_move_archive_to_trash_subtitle),
            confirmLabel = stringResource(R.string.edit_bottom_bar_trash),
            onConfirm = {
                moveArchiveToTrashOpen = false
                scope.launch { repository.moveAllArchivedToTrash() }
            },
            onDismiss = { moveArchiveToTrashOpen = false },
            destructive = true,
        )
    }
}

@Composable
private fun RememberLiquidGlassNavRail(
    currentTab: MainTab,
    onTabClick: (MainTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val useGradient = LocalUseGradient.current
    val gradientColors = LocalGradientBackgroundColors.current
    val railBackdrop = rememberScreenLiquidGlassBackdrop()
    Box(modifier = modifier.fillMaxHeight()) {
        Box(
            modifier =
                Modifier
                    .matchParentSize()
                    .layerBackdrop(railBackdrop),
        ) {
            GradientBackground(
                colors = gradientColors,
                useGradient = useGradient,
            )
        }
        CompositionLocalProvider(LocalLiquidGlassBackdrop provides railBackdrop) {
            Box(
                modifier =
                    Modifier
                        .fillMaxHeight()
                        .windowInsetsPadding(
                            WindowInsets.systemBars
                                .only(WindowInsetsSides.Vertical)
                                .union(WindowInsets.displayCutout.only(WindowInsetsSides.Start)),
                        ).padding(start = 10.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                RememberLiquidGlassNavPill(
                    currentTab = currentTab,
                    onTabClick = onTabClick,
                    orientation = LiquidGlassNavOrientation.Vertical,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RememberFloatingNavPill(
    currentTab: MainTab,
    onTabClick: (MainTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (LocalLiquidGlass.current) {
        RememberLiquidGlassNavPill(
            currentTab = currentTab,
            onTabClick = onTabClick,
            modifier = modifier,
        )
        return
    }
    HorizontalFloatingToolbar(
        expanded = true,
        modifier = modifier,
        colors =
            FloatingToolbarDefaults.vibrantFloatingToolbarColors(
                toolbarContainerColor = MaterialTheme.colorScheme.primary,
                toolbarContentColor = MaterialTheme.colorScheme.onPrimary,
            ),
    ) {
        MainTab.entries.forEachIndexed { index, item ->
            FloatingNavTabItem(
                item = item,
                selected = currentTab == item,
                index = index,
                onTabClick = onTabClick,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RememberBulkActionBar(
    actions: List<SelectionActionItem>,
    onActionClick: (SelectionActionItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val liquidGlass = LocalLiquidGlass.current
    val barShape = FloatingToolbarDefaults.ContainerShape
    val maxWidth = if (actions.size >= 4) 292.dp else 248.dp
    val surfaceColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val barModifier =
        modifier
            .fillMaxWidth()
            .widthIn(max = maxWidth)
            .height(64.dp)

    val iconSlotHeight = actions.maxOfOrNull { it.iconSize } ?: 22.dp
    val rowContent: @Composable () -> Unit = {
        Row(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            actions.forEach { action ->
                val label = stringResource(action.labelRes)
                val description = stringResource(action.contentDescriptionRes)
                val baseContentColor =
                    if (action.destructive) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                val itemContentColor =
                    if (action.enabled) {
                        baseContentColor
                    } else {
                        baseContentColor.copy(alpha = 0.38f)
                    }
                Column(
                    modifier =
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .clickable(
                                enabled = action.enabled,
                                onClickLabel = description,
                                role = Role.Button,
                                onClick = { onActionClick(action) },
                            ).semantics { contentDescription = description },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box(
                        modifier = Modifier.height(iconSlotHeight),
                        contentAlignment = Alignment.Center,
                    ) {
                        RememberMaterialRoundedSymbol(
                            name = action.symbolName,
                            size = action.iconSize,
                            tint = itemContentColor,
                            weight = FontWeight.Medium,
                        )
                    }
                    Spacer(Modifier.height(1.dp))
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = itemContentColor,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Clip,
                    )
                }
            }
        }
    }

    if (liquidGlass) {
        LiquidGlassBackdropHost(
            shape = barShape,
            modifier = barModifier,
            tintColor = defaultLiquidGlassTint(surfaceColor),
            blurRadius = 4.5.dp,
            refractionHeight = 10.dp,
            refractionAmount = 10.dp,
        ) {
            rowContent()
        }
    } else {
        Surface(
            modifier = barModifier,
            shape = barShape,
            color = surfaceColor,
            tonalElevation = 3.dp,
            shadowElevation = 4.dp,
        ) {
            rowContent()
        }
    }
}

@Composable
private fun CenteredPillWithSideFab(
    pill: @Composable () -> Unit,
    fab: (@Composable () -> Unit)?,
    fabGap: Dp,
    // Must be the real rendered FAB diameter: a core that disagrees with the buttons is what used to
    // push each tab's FABs to a slightly different spot. Callers that let their FABs shrink on short
    // landscape windows have to pass the shrunken size here too.
    fabCoreSize: Dp,
    modifier: Modifier = Modifier,
    leadingFab: (@Composable () -> Unit)? = null,
    // Padding the trailing FAB's own wrapper leaves between its visible button and its placeable's
    // right/bottom edges. Cancelling it is what lets a wrapped FAB and a bare one land identically.
    fabWrapperInset: Dp = 0.dp,
    // Minimum headroom below the top of the host window (e.g. status bar) that an expanded FAB
    // menu should stay under; only affects tall menus on short landscape windows.
    topClearance: Dp = 0.dp,
    // When true (multi-select mode), centers the combined [pill (+ gap + fab)] row without
    // reserving an empty leading slot, letting a 4-item bar claim full width on narrow phones.
    centerCombinedRow: Boolean = false,
) {
    androidx.compose.ui.layout.Layout(
        modifier = modifier,
        content = {
            Box { pill() }
            if (fab != null) {
                Box { fab() }
            }
            if (leadingFab != null) {
                Box { leadingFab() }
            }
        },
    ) { measurables, constraints ->
        val loose =
            constraints.copy(
                minWidth = 0,
                minHeight = 0,
                maxWidth = androidx.compose.ui.unit.Constraints.Infinity,
            )
        val gapPx = fabGap.roundToPx()
        val fabCorePx = fabCoreSize.roundToPx()
        val fabWrapperInsetPx = fabWrapperInset.roundToPx()
        val topClearancePx = topClearance.roundToPx()
        val hasFab = fab != null
        val fabMeasurable = if (hasFab) measurables[1] else null
        val leadingFabMeasurable =
            when {
                leadingFab == null -> null
                hasFab -> measurables.getOrNull(2)
                else -> measurables.getOrNull(1)
            }
        val pillConstraints =
            if (centerCombinedRow && constraints.hasBoundedWidth) {
                val reservedForFabPx = if (hasFab) gapPx + fabCorePx else 0
                loose.copy(maxWidth = (constraints.maxWidth - reservedForFabPx).coerceAtLeast(0))
            } else {
                loose
            }
        val pillPlaceable = measurables[0].measure(pillConstraints)
        val fabPlaceable =
            fabMeasurable?.measure(
                loose.copy(maxHeight = androidx.compose.ui.unit.Constraints.Infinity),
            )
        val leadingFabPlaceable =
            leadingFabMeasurable?.measure(
                loose.copy(maxHeight = androidx.compose.ui.unit.Constraints.Infinity),
            )

        val width =
            if (constraints.hasBoundedWidth) {
                constraints.maxWidth
            } else {
                pillPlaceable.width + (if (hasFab) gapPx + (fabPlaceable?.width ?: 0) else 0)
            }
        // In nav mode, an identical slot on both sides keeps the pill centred and the two FABs
        // equidistant from it. In selection mode (centerCombinedRow = true), the pill and optional
        // trailing FAB are centred together so a 4-item bar fits cleanly at full scale on 360dp phones.
        val sideRoomPx = gapPx + fabCorePx
        val rowNaturalWidth =
            if (centerCombinedRow) {
                pillPlaceable.width + (if (hasFab) sideRoomPx else 0)
            } else {
                pillPlaceable.width + sideRoomPx * 2
            }
        val chromeScale =
            if (rowNaturalWidth > width && rowNaturalWidth > 0) {
                width.toFloat() / rowNaturalWidth.toFloat()
            } else {
                1f
            }
        val scaledPillWidth = (pillPlaceable.width * chromeScale).roundToInt()
        val scaledPillHeight = (pillPlaceable.height * chromeScale).roundToInt()
        val scaledFabCore = (fabCorePx * chromeScale).roundToInt()
        val scaledGap = (gapPx * chromeScale).roundToInt()
        val stripHeight = maxOf(scaledPillHeight, if (hasFab) scaledFabCore else 0)
        val maxFabHeightPx =
            if (constraints.hasBoundedHeight) {
                (constraints.maxHeight - topClearancePx).coerceAtLeast(scaledFabCore)
            } else {
                Int.MAX_VALUE
            }

        layout(width, stripHeight) {
            val pillX =
                if (centerCombinedRow) {
                    val combinedWidth = scaledPillWidth + (if (hasFab) scaledGap + scaledFabCore else 0)
                    ((width - combinedWidth) / 2).coerceAtLeast(0)
                } else {
                    (width - scaledPillWidth) / 2
                }
            val pillY = (stripHeight - scaledPillHeight) / 2
            pillPlaceable.placeWithLayer(pillX, pillY) {
                scaleX = chromeScale
                scaleY = chromeScale
                transformOrigin = TransformOrigin(0f, 0f)
            }

            fabPlaceable?.let { trailingPlaceable ->
                val fabScale =
                    if (trailingPlaceable.height * chromeScale > maxFabHeightPx && trailingPlaceable.height > 0) {
                        (maxFabHeightPx.toFloat() / trailingPlaceable.height.toFloat()).coerceAtMost(chromeScale)
                    } else {
                        chromeScale
                    }
                val scaledFabWidth = (trailingPlaceable.width * fabScale).roundToInt()
                val scaledFabHeight = (trailingPlaceable.height * fabScale).roundToInt()
                val scaledFabWrapperInset = (fabWrapperInsetPx * fabScale).roundToInt()
                // Anchored by the visible button's bottom-right corner, so the button lands on the pill's
                // centre line scaledGap away, and an expanded menu grows up and to the left from there.
                val fabCoreRight = (pillX + scaledPillWidth + scaledGap + scaledFabCore).coerceAtMost(width)
                val fabCoreBottom = (stripHeight + scaledFabCore) / 2
                val fabX = (fabCoreRight - scaledFabWidth + scaledFabWrapperInset).coerceAtLeast(0)
                val fabY = fabCoreBottom + scaledFabWrapperInset - scaledFabHeight
                trailingPlaceable.placeWithLayer(fabX, fabY) {
                    scaleX = fabScale
                    scaleY = fabScale
                    transformOrigin = TransformOrigin(0f, 0f)
                }
            }

            leadingFabPlaceable?.let { leadingPlaceable ->
                val scaledLeadingFabWidth = (leadingPlaceable.width * chromeScale).roundToInt()
                val scaledLeadingFabHeight = (leadingPlaceable.height * chromeScale).roundToInt()
                // The alert FAB's placeable is always just its button - the unfurled bars are placed
                // in a zero-size layer - so mirroring the trailing gap and centring on the strip puts
                // it the same distance from the pill, on the same centre line.
                val leadingX = (pillX - scaledGap - scaledLeadingFabWidth).coerceAtLeast(0)
                val leadingY = (stripHeight - scaledLeadingFabHeight) / 2
                leadingPlaceable.placeWithLayer(leadingX, leadingY) {
                    scaleX = chromeScale
                    scaleY = chromeScale
                    transformOrigin = TransformOrigin(0f, 0f)
                }
            }
        }
    }
}

@Composable
private fun FloatingNavTabItem(
    item: MainTab,
    selected: Boolean,
    index: Int,
    onTabClick: (MainTab) -> Unit,
) {
    val labelWidth by animateDpAsState(
        targetValue = if (selected) 72.dp else 0.dp,
        animationSpec =
            reducedMotionAwareSpec(
                spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessLow,
                ),
            ),
        label = "nav_label_$index",
    )
    val labelString = stringResource(item.labelRes)
    RememberIconButton(
        onClick = { onTabClick(item) },
        modifier =
            Modifier
                .height(48.dp)
                .width(48.dp + labelWidth)
                .semantics { contentDescription = labelString },
        colors =
            if (selected) {
                IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    contentColor = MaterialTheme.colorScheme.primary,
                )
            } else {
                IconButtonDefaults.iconButtonColors(
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                )
            },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = if (selected) 6.dp else 0.dp),
        ) {
            RememberMaterialRoundedSymbol(
                name = item.symbolName,
                size = 24.dp,
                tint = LocalContentColor.current,
                weight = FontWeight.Medium,
                filled = selected,
            )
            if (labelWidth > 4.dp) {
                Spacer(Modifier.width(6.dp))
                Text(
                    text = labelString,
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MainFabSlot(
    tab: MainTab,
    fabExpanded: Boolean,
    onToggleFabMenu: () -> Unit,
    onSelectionActionClick: (SelectionActionItem) -> Unit,
    historySection: HistorySection,
    historyVisibleItemCount: Int,
    onClearTrashRequest: () -> Unit,
    onMoveArchiveToTrashRequest: () -> Unit,
    onShareApp: () -> Unit,
    onPickImport: () -> Unit,
    onPickList: () -> Unit,
    onPickNote: () -> Unit,
    selectionFabActions: List<SelectionActionItem> = emptyList(),
) {
    // Follows the FAB size rather than the window on its own: this slot's buttons stay full size in
    // the single-pane chrome strip, so their glyphs have to as well.
    val useCompactControls = isSmallLandscape() && LocalAllowCompactControls.current

    when (tab) {
        MainTab.Notes -> {
            // PARITY with FilePipe: both apps replace the bottom nav pill in-place with a labeled
            // bulk action bar during multi-select. Remember additionally keeps a 3-item secondary
            // FAB speed dial on Notes because Notes has 7 bulk actions vs FilePipe's 3-4.
            // Keep one FloatingActionButtonMenu mounted across normal <-> multi-select so the FAB
            // color and icon transition smoothly in place without remounting.
            val createItems =
                listOf(
                    SpeedDialMenuItem(
                        key = "create_import",
                        symbolName = "download",
                        label = stringResource(R.string.main_speed_dial_import),
                        onClick = onPickImport,
                    ),
                    SpeedDialMenuItem(
                        key = "create_list",
                        symbolName = DEFAULT_LIST_HEADER_SYMBOL,
                        label = stringResource(R.string.main_speed_dial_checklist),
                        onClick = onPickList,
                    ),
                    SpeedDialMenuItem(
                        key = "create_note",
                        symbolName = DEFAULT_NOTE_HEADER_SYMBOL,
                        label = stringResource(R.string.main_speed_dial_note),
                        onClick = onPickNote,
                    ),
                )
            val selectionItems =
                selectionFabActions.map { action ->
                    SpeedDialMenuItem(
                        key = action.key,
                        symbolName = action.symbolName,
                        label = stringResource(action.labelRes),
                        contentDescription = stringResource(action.contentDescriptionRes),
                        enabled = action.enabled,
                        destructive = action.destructive,
                        onClick = { onSelectionActionClick(action) },
                    )
                }
            val inSelectionMode = selectionItems.isNotEmpty()
            SpeedDialFabMenu(
                expanded = fabExpanded,
                onToggle = onToggleFabMenu,
                items = if (inSelectionMode) selectionItems else createItems,
                selectionMode = inSelectionMode,
            )
        }
        MainTab.History -> {
            val selectionItems =
                selectionFabActions.map { action ->
                    SpeedDialMenuItem(
                        key = action.key,
                        symbolName = action.symbolName,
                        label = stringResource(action.labelRes),
                        contentDescription = stringResource(action.contentDescriptionRes),
                        enabled = action.enabled,
                        destructive = action.destructive,
                        onClick = { onSelectionActionClick(action) },
                    )
                }
            if (selectionItems.isNotEmpty()) {
                SpeedDialFabMenu(
                    expanded = fabExpanded,
                    onToggle = onToggleFabMenu,
                    items = selectionItems,
                    selectionMode = true,
                )
            } else {
                val isArchive = historySection == HistorySection.ARCHIVE
                val symbolName = if (isArchive) "delete_sweep" else "delete_forever"
                val description =
                    if (isArchive) {
                        stringResource(R.string.common_move_to_trash)
                    } else {
                        stringResource(R.string.edit_bottom_bar_delete_forever)
                    }
                val iconSize =
                    if (useCompactControls || !isArchive) {
                        22.dp
                    } else {
                        24.dp
                    }
                // Kept mounted (just disabled) even on short landscape windows, so the chrome has the
                // same two FABs on every tab instead of the slot emptying out when the list is empty.
                SimpleHistoryOrSettingsFab(
                    symbolName = symbolName,
                    description = description,
                    enabled = historyVisibleItemCount > 0,
                    iconSize = iconSize,
                    onClick = {
                        if (isArchive) {
                            onMoveArchiveToTrashRequest()
                        } else {
                            onClearTrashRequest()
                        }
                    },
                )
            }
        }
        MainTab.Settings ->
            SimpleHistoryOrSettingsFab(
                symbolName = "share",
                description = stringResource(R.string.main_menu_share_app),
                enabled = true,
                iconSize = if (useCompactControls) 22.dp else 26.dp,
                onClick = onShareApp,
            )
    }
}

/**
 * Padding M3's `FloatingActionButtonMenu` leaves outside its visible button: it applies
 * `padding(horizontal = FabMenuPaddingHorizontal)` to itself and places the button
 * `FabMenuButtonPaddingBottom` above its own bottom edge. Both are 16.dp, and both are inside
 * [SpeedDialFabMenu]'s measured size, so [CenteredPillWithSideFab] must cancel them to line the
 * button up with the nav pill the way the bare FABs on the other tabs already do.
 */
private val NotesFabMenuButtonInset = 16.dp

private data class SpeedDialMenuItem(
    val key: String,
    val symbolName: String,
    val label: String,
    val contentDescription: String = label,
    val enabled: Boolean = true,
    val destructive: Boolean = false,
    val onClick: () -> Unit,
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun NotesCreateFabMenu(
    expanded: Boolean,
    onToggle: () -> Unit,
    onPickImport: () -> Unit,
    onPickList: () -> Unit,
    onPickNote: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SpeedDialFabMenu(
        expanded = expanded,
        onToggle = onToggle,
        items =
            listOf(
                SpeedDialMenuItem(
                    key = "create_import",
                    symbolName = "download",
                    label = stringResource(R.string.main_speed_dial_import),
                    onClick = onPickImport,
                ),
                SpeedDialMenuItem(
                    key = "create_list",
                    symbolName = DEFAULT_LIST_HEADER_SYMBOL,
                    label = stringResource(R.string.main_speed_dial_checklist),
                    onClick = onPickList,
                ),
                SpeedDialMenuItem(
                    key = "create_note",
                    symbolName = DEFAULT_NOTE_HEADER_SYMBOL,
                    label = stringResource(R.string.main_speed_dial_note),
                    onClick = onPickNote,
                ),
            ),
        selectionMode = false,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SpeedDialFabMenu(
    expanded: Boolean,
    onToggle: () -> Unit,
    items: List<SpeedDialMenuItem>,
    selectionMode: Boolean,
    modifier: Modifier = Modifier,
) {
    val closedDescription =
        stringResource(
            if (selectionMode) R.string.main_fab_selection_actions else R.string.main_fab_create,
        )
    val closeDescription = stringResource(R.string.main_fab_close)
    val description = if (expanded) closeDescription else closedDescription
    val motionScheme = MaterialTheme.motionScheme
    val colorScheme = MaterialTheme.colorScheme
    val containerColor by animateColorAsState(
        targetValue =
            when {
                selectionMode && expanded -> colorScheme.secondary
                selectionMode -> colorScheme.secondaryContainer
                expanded -> colorScheme.primary
                else -> colorScheme.primaryContainer
            },
        animationSpec = reducedMotionAwareSpec(motionScheme.defaultEffectsSpec()),
        label = "speed_dial_fab_container_color",
    )
    val iconColor by animateColorAsState(
        targetValue =
            when {
                selectionMode && expanded -> colorScheme.onSecondary
                selectionMode -> colorScheme.onSecondaryContainer
                expanded -> colorScheme.onPrimary
                else -> colorScheme.onPrimaryContainer
            },
        animationSpec = reducedMotionAwareSpec(motionScheme.defaultEffectsSpec()),
        label = "speed_dial_fab_icon_color",
    )
    val spatialSpec = reducedMotionAwareSpec(motionScheme.defaultSpatialSpec<Float>())
    val fabProgress by animateFloatAsState(
        targetValue = if (expanded) 1f else 0f,
        animationSpec = spatialSpec,
        label = "speed_dial_fab_progress",
    )
    val fabMorph = remember { Morph(MaterialShapes.Cookie9Sided, MaterialShapes.Sunny) }
    val fabShape = remember(fabMorph, fabProgress) { MorphPolygonShape(fabMorph, fabProgress) }
    val createIconRotation by animateFloatAsState(
        targetValue = if (!selectionMode && expanded) 135f else 0f,
        animationSpec = reducedMotionAwareSpec(motionScheme.defaultSpatialSpec()),
        label = "speed_dial_fab_icon_rotation",
    )
    // FloatingActionButtonMenuItemColumn clips strictly to its own bounds, so item shadows
    // need inner margin inside the column to avoid rectangular edge clipping; offsetting the
    // menu by the same horizontal margin keeps both the FAB and pills flush at their original x.
    val shadowHorizontalMargin = 12.dp
    Box(
        modifier = modifier.semantics { contentDescription = description },
        contentAlignment = Alignment.BottomEnd,
    ) {
        FloatingActionButtonMenu(
            expanded = expanded,
            modifier = Modifier.offset(x = shadowHorizontalMargin),
            button = {
                // Compact only where the host chrome is compact: this menu is used both in the
                // single-pane strip (full size) and in the two-pane list pane (compact).
                val useCompactControls = isSmallLandscape() && LocalAllowCompactControls.current
                val liquidGlass = LocalLiquidGlass.current
                val isDark = LocalIsDark.current
                val fabElevationModifier =
                    if (liquidGlass) {
                        Modifier.clip(fabShape)
                    } else {
                        Modifier
                            .shadow(
                                elevation =
                                    animateDpAsState(
                                        targetValue = if (expanded) 2.dp else 4.dp,
                                        animationSpec = reducedMotionAwareSpec(motionScheme.defaultSpatialSpec()),
                                        label = "speed_dial_fab_elevation",
                                    ).value,
                                shape = fabShape,
                                clip = false,
                            ).clip(fabShape)
                    }
                val fabGlassAlpha =
                    if (expanded) {
                        if (isDark) 0.46f else 0.50f
                    } else {
                        if (isDark) 0.22f else 0.24f
                    }
                LiquidGlassBackdropHost(
                    shape = fabShape,
                    modifier = Modifier.padding(end = shadowHorizontalMargin),
                    tintColor = containerColor.copy(alpha = fabGlassAlpha),
                    blurRadius = 4.5.dp,
                    refractionHeight = 9.dp,
                    refractionAmount = 8.dp,
                ) {
                    RememberFloatingActionButton(
                        onClick = onToggle,
                        shape = fabShape,
                        containerColor = if (liquidGlass) Color.Transparent else containerColor,
                        elevation =
                            if (liquidGlass) {
                                FloatingActionButtonDefaults.elevation(0.dp, 0.dp, 0.dp, 0.dp)
                            } else {
                                FloatingActionButtonDefaults.elevation()
                            },
                        tooltipLabel = description,
                        modifier =
                            fabElevationModifier
                                .semantics { contentDescription = description },
                    ) {
                        val iconState =
                            when {
                                !selectionMode -> "create"
                                expanded -> "msa_close"
                                else -> "msa_open"
                            }
                        val iconSize = if (useCompactControls) 22.dp else 26.dp
                        val iconFadeInSpec = reducedMotionAwareSpec(motionScheme.defaultEffectsSpec<Float>())
                        val iconScaleInSpec = reducedMotionAwareSpec(motionScheme.defaultSpatialSpec<Float>())
                        val iconFadeOutSpec = reducedMotionAwareSpec(motionScheme.fastEffectsSpec<Float>())
                        val iconScaleOutSpec = reducedMotionAwareSpec(motionScheme.fastSpatialSpec<Float>())
                        AnimatedContent(
                            targetState = iconState,
                            transitionSpec = {
                                (
                                    fadeIn(iconFadeInSpec) +
                                        scaleIn(
                                            initialScale = 0.7f,
                                            animationSpec = iconScaleInSpec,
                                        )
                                ) togetherWith (
                                    fadeOut(iconFadeOutSpec) +
                                        scaleOut(
                                            targetScale = 0.7f,
                                            animationSpec = iconScaleOutSpec,
                                        )
                                )
                            },
                            label = "speed_dial_fab_icon",
                        ) { stateKey ->
                            when (stateKey) {
                                "create" ->
                                    RememberMaterialRoundedSymbol(
                                        name = "add",
                                        size = iconSize,
                                        tint = iconColor,
                                        weight = FontWeight.Medium,
                                        modifier = Modifier.graphicsLayer { rotationZ = createIconRotation },
                                    )
                                "msa_close" ->
                                    RememberMaterialRoundedSymbol(
                                        name = "close",
                                        size = iconSize,
                                        tint = iconColor,
                                        weight = FontWeight.Medium,
                                    )
                                else ->
                                    RememberMaterialRoundedSymbol(
                                        name = "more_vert",
                                        size = iconSize,
                                        tint = iconColor,
                                        weight = FontWeight.Medium,
                                    )
                            }
                        }
                    }
                }
            },
            horizontalAlignment = Alignment.End,
        ) {
            val liquidGlass = LocalLiquidGlass.current
            val itemShadowElevation by animateDpAsState(
                targetValue = if (expanded) 6.dp else 0.dp,
                animationSpec = reducedMotionAwareSpec(motionScheme.defaultEffectsSpec()),
                label = "speed_dial_menu_item_elevation",
            )
            val itemShadowShape = MaterialTheme.shapes.full
            val menuItemShadowModifier =
                if (liquidGlass) {
                    Modifier
                } else {
                    Modifier.shadow(elevation = itemShadowElevation, shape = itemShadowShape, clip = false)
                }

            // FloatingActionButtonMenuItem must remain a direct child of FloatingActionButtonMenu
            // so MenuItemAnimationNode's parentData drives native M3E staggered open/close motion.
            // Latching each item hidden once its close animation crosses <= 4px prevents M3's
            // spatial width spring from flashing a glass sliver on slight rebound at the right edge.
            items.forEachIndexed { index, item ->
                key(item.key) {
                    var itemCollapsed by remember { mutableStateOf(!expanded) }
                    LaunchedEffect(expanded) {
                        if (expanded) {
                            itemCollapsed = false
                        }
                    }
                    val itemBaseColor =
                        if (item.destructive) {
                            colorScheme.errorContainer
                        } else {
                            colorScheme.surfaceContainerHighest
                        }
                    val itemContainerColor = if (liquidGlass) Color.Transparent else itemBaseColor
                    val rawContentColor =
                        if (item.destructive) {
                            colorScheme.onErrorContainer
                        } else {
                            colorScheme.onSurface
                        }
                    val itemContentColor =
                        if (item.enabled) {
                            rawContentColor
                        } else {
                            rawContentColor.copy(alpha = 0.38f)
                        }
                    val itemGlassTint = defaultLiquidGlassTint(itemBaseColor)
                    val topPadding = if (index == 0) 8.dp else 0.dp
                    val bottomPadding = if (index == items.lastIndex) 12.dp else 0.dp
                    FloatingActionButtonMenuItem(
                        onClick = {
                            if (item.enabled) {
                                item.onClick()
                            }
                        },
                        modifier =
                            Modifier
                                .padding(
                                    start = shadowHorizontalMargin,
                                    top = topPadding,
                                    end = shadowHorizontalMargin,
                                    bottom = bottomPadding,
                                ).onSizeChanged { measuredSize ->
                                    if (!expanded && measuredSize.width <= 4) {
                                        itemCollapsed = true
                                    }
                                }.then(
                                    if (liquidGlass) {
                                        Modifier.rememberLiquidGlass(
                                            shape = itemShadowShape,
                                            tintColor = itemGlassTint,
                                            blurRadius = 4.5.dp,
                                            refractionHeight = 9.dp,
                                            refractionAmount = 10.dp,
                                            enabled = !itemCollapsed,
                                        )
                                    } else {
                                        menuItemShadowModifier
                                    },
                                ).semantics { contentDescription = item.contentDescription },
                        containerColor = itemContainerColor,
                        contentColor = itemContentColor,
                        icon = {
                            RememberMaterialRoundedSymbol(
                                name = item.symbolName,
                                size = 22.dp,
                                tint = itemContentColor,
                                weight = FontWeight.Medium,
                            )
                        },
                        text = {
                            Text(
                                text = item.label,
                                style = MaterialTheme.typography.labelLargeEmphasized,
                                fontWeight = FontWeight.SemiBold,
                                color = itemContentColor,
                                maxLines = 1,
                            )
                        },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SimpleHistoryOrSettingsFab(
    symbolName: String,
    description: String,
    enabled: Boolean,
    iconSize: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit,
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
    LiquidGlassBackdropHost(
        shape = fabShape,
        tintColor = containerColor.copy(alpha = if (isDark) 0.22f else 0.24f),
        blurRadius = 4.5.dp,
        refractionHeight = 9.dp,
        refractionAmount = 8.dp,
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
