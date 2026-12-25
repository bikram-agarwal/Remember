@file:Suppress("ConfigurationScreenWidthHeight")

package dev.bikram.remember.ui.settings

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlarmManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.biometric.BiometricManager
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.EntryPointAccessors
import dev.bikram.remember.BuildConfig
import dev.bikram.remember.R
import dev.bikram.remember.backup.RememberBackupWork
import dev.bikram.remember.data.BackupIo
import dev.bikram.remember.data.BackupPreferencesState
import dev.bikram.remember.data.DefaultNotePreferencesState
import dev.bikram.remember.data.InteractionState
import dev.bikram.remember.data.LockPrefs
import dev.bikram.remember.data.QuickCaptureState
import dev.bikram.remember.data.ReminderPreferencesState
import dev.bikram.remember.data.UpdateCheckSchedule
import dev.bikram.remember.data.UpdatePreferencesState
import dev.bikram.remember.data.ViewOptions
import dev.bikram.remember.di.SettingsDependenciesEntryPoint
import dev.bikram.remember.diagnostics.DiagnosticLog
import dev.bikram.remember.ui.common.AppBottomSheetDragHandle
import dev.bikram.remember.ui.common.RememberMaterialRoundedSymbol
import dev.bikram.remember.ui.common.isLandscape
import dev.bikram.remember.ui.components.RememberAlertDialog
import dev.bikram.remember.ui.components.RememberFilledTonalIconButton
import dev.bikram.remember.ui.components.RememberTextButton
import dev.bikram.remember.ui.components.rememberDialogProperties
import dev.bikram.remember.ui.components.rememberResponsiveActionButtonSize
import dev.bikram.remember.ui.components.rememberResponsiveActionIconSize
import dev.bikram.remember.ui.components.settings.GroupPosition
import dev.bikram.remember.ui.components.settings.GroupedListColumn
import dev.bikram.remember.ui.components.settings.GroupedListItem
import dev.bikram.remember.ui.components.showBackupRestoreOutcome
import dev.bikram.remember.ui.edit.DEFAULT_NOTE_HEADER_SYMBOL
import dev.bikram.remember.ui.feedback.appClickable
import dev.bikram.remember.ui.modifiers.PillBottomBarHeight
import dev.bikram.remember.ui.modifiers.PillBottomScrimExtra
import dev.bikram.remember.ui.modifiers.applyToScrollableList
import dev.bikram.remember.ui.modifiers.rememberContentOverflowScrollEnabled
import dev.bikram.remember.ui.modifiers.rememberProgressiveBlurStyle
import dev.bikram.remember.ui.nav.DEV_OPTIONS_SHARED_BOUNDS_KEY
import dev.bikram.remember.ui.nav.LocalNavAnimatedVisibilityScope
import dev.bikram.remember.ui.nav.LocalSharedTransitionScope
import dev.bikram.remember.ui.theme.ApplyDialogWindowLiquidGlassBlur
import dev.bikram.remember.ui.theme.LocalLiquidGlass
import dev.bikram.remember.ui.theme.LocalLiquidGlassWindowBackdrop
import dev.bikram.remember.ui.theme.LocalNotesUiState
import dev.bikram.remember.ui.theme.LocalThemeState
import dev.bikram.remember.ui.theme.liquidGlassSheetTint
import dev.bikram.remember.ui.theme.liquidGlassWindowContainerColor
import dev.bikram.remember.ui.theme.reducedMotionAwareSpec
import dev.bikram.remember.ui.theme.rememberCrossWindowLiquidGlass
import dev.bikram.remember.update.PlayInAppUpdateBannerUiState
import dev.bikram.remember.update.RememberUpdateInfo
import dev.bikram.remember.update.RememberUpdateState
import dev.bikram.remember.webcompanion.WebCompanionPrefsState
import dev.bikram.remember.webcompanion.WebCompanionRuntimeState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

private enum class BackupFolderTarget {
    Local,
    Cloud,
}

private data class PendingRestore(
    val uri: Uri,
    val mediaSummary: BackupIo.RestoreMediaSummary,
    val tempFileToDelete: File? = null,
)

private enum class EncryptedBackupAction {
    ImportMerge,
    RestoreReplace,
}

private data class PendingEncryptedBackup(
    val uri: Uri,
    val action: EncryptedBackupAction,
)

private const val SETTINGS_SECTION_EXPAND_SETTLE_DELAY_MS = 900L

enum class SettingsSectionKey(
    val routeKey: String,
    val iconName: String,
    @param:StringRes val titleRes: Int,
    /**
     * Historic [routeKey] values. [routeKey] is a *stored identifier*: it is persisted in the
     * collapsed-sections preference and accepted from deep links. Renaming one would orphan that
     * stored state, so move the old value here rather than deleting it and everything keeps
     * resolving.
     *
     * This has nothing to do with [titleRes]. The displayed heading is never persisted or compared,
     * so section labels in `strings.xml` can be reworded freely with no effect anywhere else.
     */
    val legacyRouteKeys: List<String> = emptyList(),
) {
    Appearance("appearance", "palette", R.string.settings_section_appearance),

    // Remember-only. FilePipe has no note cards, so this section is not part of the shared settings list.
    NotesUi("notes_ui", DEFAULT_NOTE_HEADER_SYMBOL, R.string.settings_section_notes_ui),
    Defaults("defaults", "tune", R.string.settings_defaults_section),
    Notifications("notifications", "notifications", R.string.settings_notifications_section),

    Interaction(
        "interaction",
        "touch_app",
        R.string.settings_interaction_section,
        legacyRouteKeys = listOf("haptics", "swipe", "swipe_actions"),
    ),
    Security("security", "security", R.string.settings_section_security),

    // Remember-only. Opens Remember in a browser on another device over the local network (the web companion).
    // Was "web_companion" before the section was renamed, so a stored or deep-linked old key still resolves.
    DevicePairing(
        "device_pairing",
        "devices",
        R.string.settings_section_device_pairing,
        legacyRouteKeys = listOf("web_companion"),
    ),
    Backup("backup", "save", R.string.settings_backup_section),
    Updates("updates", "system_update", R.string.settings_updates_section),
    About("about", "info", R.string.settings_section_about),
    DevOptions("dev_options", "developer_board", R.string.dev_options_title),
}

/**
 * Resolves a stored or deep-linked route key - current or historic - to its section's current
 * [SettingsSectionKey.routeKey]. Returns null when the key matches no section.
 */
fun canonicalSettingsSectionRouteKey(storedKey: String): String? =
    SettingsSectionKey.entries
        .firstOrNull { section -> section.routeKey == storedKey || storedKey in section.legacyRouteKeys }
        ?.routeKey

// The two-pane section list. On offline it keeps Updates for the ObtainX row, which the single-list
// page shows as a standalone card instead (showsUpdatesSection / showsStandaloneObtainXCard).
val settingsPaneSections: List<SettingsSectionKey>
    get() =
        SettingsSectionKey.entries.filter { sectionKey ->
            sectionKey != SettingsSectionKey.DevOptions &&
                (sectionKey != SettingsSectionKey.DevicePairing || BuildConfig.WEB_COMPANION_ENABLED) &&
                (sectionKey != SettingsSectionKey.Updates || showsUpdatesSection(singleList = false))
        }

/**
 * About gets 24dp of extra room only where it directly follows a section on the single-list page.
 * After a standalone item (the dev options entry, offline's ObtainX card) the list's normal spacing
 * is enough.
 */
private fun aboutSectionTopPadding(
    singleList: Boolean,
    devModeEnabled: Boolean,
): Dp = if (singleList && !devModeEnabled && !showsStandaloneObtainXCard(singleList)) 24.dp else 0.dp

/**
 * Route keys of the sections the page emits with a collapse control. About has none, and Updates is
 * left out wherever it isn't emitted, so "all sections collapsed" can still become true.
 */
private fun expandableSettingsSectionKeys(singleList: Boolean): Set<String> =
    settingsPaneSections
        .filter { sectionKey ->
            sectionKey != SettingsSectionKey.About &&
                (sectionKey != SettingsSectionKey.Updates || showsUpdatesSection(singleList))
        }.map { sectionKey -> sectionKey.routeKey }
        .toSet()

// Resolved from the enum rather than a hand-maintained `when`, so a routeKey has exactly one home.
// settingsPaneSections already excludes DevOptions, which is precisely the set this used to accept.
fun settingsSectionKeyForHighlight(highlightSectionKey: String?): SettingsSectionKey? {
    val routeKey = highlightSectionKey?.substringBefore(".") ?: return null
    return settingsPaneSections.firstOrNull { section ->
        section.routeKey == routeKey || routeKey in section.legacyRouteKeys
    }
}

private object SettingsScreenSessionState {
    // Process-lifetime only, on purpose (same as FilePipe): a cold start always opens Settings with every
    // section collapsed. null = nothing opened or closed yet this process.
    var collapsedSectionKeys: Set<String>? = null
    var listFirstVisibleItemIndex: Int = 0
    var listFirstVisibleItemScrollOffset: Int = 0
}

/** Instrumented store-screenshot runs use this to open Settings with a chosen set of sections collapsed. */
internal fun seedSettingsCollapsedSectionKeysForScreenshots(collapsedRouteKeys: Set<String>) {
    SettingsScreenSessionState.collapsedSectionKeys = collapsedRouteKeys
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@SuppressLint("UnusedMaterial3ScaffoldPaddingParameter")
@Composable
fun SettingsRoute(
    onOpenIntro: () -> Unit = {},
    onOpenHelp: () -> Unit = {},
    onOpenDevOptions: () -> Unit = {},
    updateVm: RememberUpdateViewModel = hiltViewModel(),
    onUpdateCheckStarted: () -> Unit = {},
    selectedSectionKey: SettingsSectionKey? = null,
    showTopActions: Boolean = true,
    showSectionHeaders: Boolean = true,
    showAboutHeader: Boolean = true,
    showAboutHeaderTitle: Boolean = true,
    highlightSectionKey: String? = null,
    onHighlightHandled: () -> Unit = {},
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val windowInfo = LocalWindowInfo.current
    val resources = LocalResources.current
    val settingsDependencies =
        remember(context) {
            EntryPointAccessors.fromApplication(
                context.applicationContext,
                SettingsDependenciesEntryPoint::class.java,
            )
        }
    val devModePrefs = settingsDependencies.devModePrefs()
    val lockPrefs = settingsDependencies.lockPrefs()
    val interactionPrefs = settingsDependencies.interactionPrefs()
    val quickCapturePrefs = settingsDependencies.quickCapturePrefs()
    val reminderPrefs = settingsDependencies.reminderPrefs()
    val defaultNotePrefs = settingsDependencies.defaultNotePrefs()
    val backupPrefs = settingsDependencies.backupPrefs()
    val backupKeyStore = settingsDependencies.backupKeyStore()
    val backupIo = settingsDependencies.backupIo()
    val themePrefs = settingsDependencies.themePrefs()
    val notesUiPrefs = settingsDependencies.notesUiPrefs()
    val updatePrefs = settingsDependencies.updatePrefs()
    val playInAppUpdateProgressController = settingsDependencies.playInAppUpdateProgressController()
    val rememberUpdateState: RememberUpdateState = settingsDependencies.rememberUpdateState()
    val updateCheckWorkScheduler = settingsDependencies.updateCheckWorkScheduler()
    val appReviewLauncher = settingsDependencies.appReviewLauncher()
    val devicePairingPrefs = settingsDependencies.webCompanionPrefs()
    val devicePairingController = settingsDependencies.webCompanionController()
    val scope = rememberCoroutineScope()

    val devModeEnabled by devModePrefs.isEnabled.collectAsStateWithLifecycle(initialValue = false)
    val lockState by lockPrefs.state.collectAsStateWithLifecycle(
        initialValue = LockPrefs.State(),
    )
    val themeState = LocalThemeState.current
    val notesUiState = LocalNotesUiState.current
    val interactionState by interactionPrefs.state.collectAsStateWithLifecycle(
        initialValue = InteractionState(),
    )
    val quickCaptureState by quickCapturePrefs.state.collectAsStateWithLifecycle(
        initialValue = QuickCaptureState(),
    )
    val reminderState by reminderPrefs.state.collectAsStateWithLifecycle(
        initialValue = ReminderPreferencesState(),
    )
    val defaultNoteState by defaultNotePrefs.state.collectAsStateWithLifecycle(
        initialValue = DefaultNotePreferencesState(),
    )

    val biometricAvailable =
        remember(context) {
            BiometricManager
                .from(context)
                .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) ==
                BiometricManager.BIOMETRIC_SUCCESS
        }
    val deviceCredentialAvailable =
        remember(context) {
            BiometricManager
                .from(context)
                .canAuthenticate(BiometricManager.Authenticators.DEVICE_CREDENTIAL) ==
                BiometricManager.BIOMETRIC_SUCCESS
        }

    val snackbarHostState = remember { SnackbarHostState() }
    val backupState by backupPrefs.state.collectAsStateWithLifecycle(
        initialValue = BackupPreferencesState(),
    )
    val devicePairingPrefsState by devicePairingPrefs.state.collectAsStateWithLifecycle(
        initialValue = WebCompanionPrefsState(),
    )
    val devicePairingRuntimeState by devicePairingController.state.collectAsStateWithLifecycle(
        initialValue = WebCompanionRuntimeState(),
    )
    val updateState by updatePrefs.state.collectAsStateWithLifecycle(
        initialValue = UpdatePreferencesState(),
    )
    val globalUpdateInfo by rememberUpdateState.updateInfo.collectAsStateWithLifecycle(initialValue = null)
    val realPlayBannerState by playInAppUpdateProgressController.bannerUiState.collectAsStateWithLifecycle()
    val devReleaseMockPlayBannerState by rememberUpdateState.devReleasePlayBannerMockUiState.collectAsStateWithLifecycle()
    val playBannerState =
        if (devReleaseMockPlayBannerState != PlayInAppUpdateBannerUiState.Hidden) {
            devReleaseMockPlayBannerState
        } else {
            realPlayBannerState
        }
    val configuration = LocalConfiguration.current
    val isLandscape = isLandscape()
    val heightFraction = if (isLandscape) 0.95f else 0.85f
    val maxUpdateSheetHeight = (configuration.screenHeightDp * heightFraction).dp

    var pendingRestore by remember { mutableStateOf<PendingRestore?>(null) }
    var pendingEncryptedBackup by remember { mutableStateOf<PendingEncryptedBackup?>(null) }
    var encryptedBackupPromptBusy by remember { mutableStateOf(false) }
    var encryptedBackupPromptError by remember { mutableStateOf<String?>(null) }
    val showUpdateSheet by updateVm.showUpdateSheet.collectAsStateWithLifecycle()
    val isCheckingUpdate by updateVm.isCheckingUpdate.collectAsStateWithLifecycle()
    val updateCheckFinishedWithoutResult by updateVm.updateCheckFinishedWithoutResult.collectAsStateWithLifecycle()
    val updateCheckFailed by updateVm.updateCheckFailed.collectAsStateWithLifecycle()
    val downloadProgress by updateVm.downloadProgress.collectAsStateWithLifecycle()
    val updateInfo by updateVm.updateInfo.collectAsStateWithLifecycle()
    val updateSheetChangelog by updateVm.updateSheetChangelog.collectAsStateWithLifecycle()
    val openSheetRequested by updateVm.openSheetRequested.collectAsStateWithLifecycle()

    val playInAppUpdateLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.StartIntentSenderForResult(),
        ) { result ->
            if (result.resultCode == Activity.RESULT_OK) {
                playInAppUpdateProgressController.onFlexibleUpdateFlowStarted()
            } else {
                Toast
                    .makeText(
                        context,
                        resources.getString(R.string.settings_play_in_app_update_canceled),
                        Toast.LENGTH_SHORT,
                    ).show()
            }
        }

    LaunchedEffect(globalUpdateInfo) {
        updateVm.adoptGlobalUpdateIfNone(globalUpdateInfo)
    }

    var pendingBackupFolderTarget by rememberSaveable { mutableStateOf<BackupFolderTarget?>(null) }
    val folderLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenDocumentTree(),
        ) { uri: Uri? ->
            val target = pendingBackupFolderTarget
            pendingBackupFolderTarget = null
            if (uri != null) {
                val permissionGranted =
                    runCatching {
                        context.contentResolver.takePersistableUriPermission(
                            uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                        )
                        true
                    }.getOrDefault(false)

                if (!permissionGranted && uri.toString().startsWith("content://")) {
                    scope.launch {
                        snackbarHostState.showSnackbar(
                            message = resources.getString(R.string.settings_export_folder_permission_failed),
                            duration = SnackbarDuration.Short,
                        )
                    }
                    return@rememberLauncherForActivityResult
                }

                scope.launch {
                    when (target) {
                        BackupFolderTarget.Cloud -> backupPrefs.setCloudExportFolderUri(uri.toString())
                        BackupFolderTarget.Local -> backupPrefs.setExportFolderUri(uri.toString())
                        null -> return@launch
                    }
                    RememberBackupWork.updateSchedule(context, backupPrefs.snapshot())
                }
            }
        }

    val importMergeLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenDocument(),
        ) { uri: Uri? ->
            if (uri != null) {
                scope.launch {
                    if (backupIo.isEncryptedBackup(uri)) {
                        encryptedBackupPromptError = null
                        pendingEncryptedBackup =
                            PendingEncryptedBackup(
                                uri = uri,
                                action = EncryptedBackupAction.ImportMerge,
                            )
                    } else {
                        val count = backupIo.importFrom(uri, preserveIdsForNotes = false)
                        val message = resources.getQuantityString(R.plurals.toast_imported_notes, count, count)
                        snackbarHostState.showSnackbar(
                            message = message,
                            duration = SnackbarDuration.Short,
                        )
                    }
                }
            }
        }
    val importReplaceLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenDocument(),
        ) { uri: Uri? ->
            if (uri != null) {
                scope.launch {
                    if (backupIo.isEncryptedBackup(uri)) {
                        encryptedBackupPromptError = null
                        pendingEncryptedBackup =
                            PendingEncryptedBackup(
                                uri = uri,
                                action = EncryptedBackupAction.RestoreReplace,
                            )
                    } else {
                        pendingRestore =
                            PendingRestore(
                                uri = uri,
                                mediaSummary = backupIo.inspectRestoreMedia(uri),
                            )
                    }
                }
            }
        }

    var notificationsGranted by rememberSaveable {
        mutableStateOf(NotificationManagerCompat.from(context).areNotificationsEnabled())
    }
    var pendingEnableUpdateNotificationsAfterPermission by rememberSaveable { mutableStateOf(false) }
    val singleList = selectedSectionKey == null
    val settingsExpandableSectionKeys = remember(singleList) { expandableSettingsSectionKeys(singleList) }
    var collapsedSettingsSectionKeys by remember {
        mutableStateOf<Set<String>?>(null)
    }
    // Kept in memory only, never on disk or in saved instance state: rotating or navigating away and
    // back is covered by the session object (written when this screen leaves composition), but a cold
    // start - including Android restoring the app after killing its process - has every section
    // collapsed, whatever was open last time.
    val currentCollapsedSectionKeys =
        collapsedSettingsSectionKeys
            ?: SettingsScreenSessionState.collapsedSectionKeys
                ?.filter { it in settingsExpandableSectionKeys }
                ?.toSet()
            ?: settingsExpandableSectionKeys

    fun updateCollapsedSettingsSectionKeys(sectionKeys: Set<String>) {
        collapsedSettingsSectionKeys = sectionKeys.filter { sectionKey -> sectionKey in settingsExpandableSectionKeys }.toSet()
        // Written here, not from onDispose/ON_STOP: those closures are created once and would capture
        // the first composition's value, saving the all-collapsed default instead of the user's state.
        SettingsScreenSessionState.collapsedSectionKeys = collapsedSettingsSectionKeys
    }
    val selectedSectionRouteKey = selectedSectionKey?.routeKey
    val visibleCollapsedSectionKeys =
        selectedSectionRouteKey?.let { sectionKey -> currentCollapsedSectionKeys - sectionKey }
            ?: currentCollapsedSectionKeys
    val includeSettingsSection: (SettingsSectionKey) -> Boolean =
        remember(selectedSectionKey) {
            { sectionKey -> selectedSectionKey == null || selectedSectionKey == sectionKey }
        }
    val allSettingsSectionsCollapsed =
        settingsExpandableSectionKeys.all { sectionKey ->
            sectionKey in currentCollapsedSectionKeys
        }
    val settingsListState =
        rememberLazyListState(
            initialFirstVisibleItemIndex = SettingsScreenSessionState.listFirstVisibleItemIndex,
            initialFirstVisibleItemScrollOffset = SettingsScreenSessionState.listFirstVisibleItemScrollOffset,
        )
    // The section a Help deep link last pointed at, and when its pulse ends. One at a time: a newer
    // link moves it. SettingsExpandableSection draws the outline, so every section can be a target.
    var sectionHighlightKey by rememberSaveable { mutableStateOf<String?>(null) }
    var sectionHighlightExpiresAtMillis by rememberSaveable { mutableLongStateOf(0L) }
    val notificationPermissionLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.RequestPermission(),
        ) {
            notificationsGranted = NotificationManagerCompat.from(context).areNotificationsEnabled()
            if (pendingEnableUpdateNotificationsAfterPermission) {
                pendingEnableUpdateNotificationsAfterPermission = false
                if (notificationsGranted && updateState.updateCheckSchedule != UpdateCheckSchedule.NEVER) {
                    scope.launch { updatePrefs.setNotifyOnNewUpdates(true) }
                }
            }
        }
    val alarmManager = remember { context.getSystemService(Context.ALARM_SERVICE) as AlarmManager }
    val powerManager = remember { context.getSystemService(Context.POWER_SERVICE) as PowerManager }
    val permissionLinked = remember { isPermissionLinked() }
    var canScheduleExactAlarms by remember {
        mutableStateOf(alarmManager.canScheduleExactAlarms())
    }
    var isIgnoringBatteryOptimizations by remember {
        mutableStateOf(powerManager.isIgnoringBatteryOptimizations(context.packageName))
    }

    androidx.compose.runtime.DisposableEffect(settingsListState) {
        onDispose {
            SettingsScreenSessionState.listFirstVisibleItemIndex = settingsListState.firstVisibleItemIndex
            SettingsScreenSessionState.listFirstVisibleItemScrollOffset = settingsListState.firstVisibleItemScrollOffset
        }
    }

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner, alarmManager, powerManager) {
        val observer =
            androidx.lifecycle.LifecycleEventObserver { _, event ->
                if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                    notificationsGranted = NotificationManagerCompat.from(context).areNotificationsEnabled()
                    canScheduleExactAlarms = alarmManager.canScheduleExactAlarms()
                    isIgnoringBatteryOptimizations = powerManager.isIgnoringBatteryOptimizations(context.packageName)
                }
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val settingsScrollEnabled =
        rememberContentOverflowScrollEnabled(
            listState = settingsListState,
            additionalScrollEnabled = true,
        )
    val blurStyle = rememberProgressiveBlurStyle(blurTop = false)
    val statusBarInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBarInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val pillInset = navBarInset + PillBottomBarHeight + PillBottomScrimExtra
    LaunchedEffect(showUpdateSheet) {
        if (showUpdateSheet && BuildConfig.CHECK_UPDATES) {
            updateVm.loadChangelog()
        }
    }

    val beginUpdateCheck: (Boolean) -> Unit = { redisplayAvailableAlert ->
        if (redisplayAvailableAlert) onUpdateCheckStarted()
        updateVm.openSheetAndCheck()
    }
    val downloadUpdate = { availableUpdate: RememberUpdateInfo ->
        if (BuildConfig.FLAVOR == "fdroid") {
            openFdroidPackagePage(context)
        } else {
            updateVm.downloadOrInstall(availableUpdate, context as? ComponentActivity, playInAppUpdateLauncher)
        }
    }
    LaunchedEffect(openSheetRequested) {
        if (!BuildConfig.CHECK_UPDATES) return@LaunchedEffect
        if (openSheetRequested) {
            updateVm.markOpenSheetHandled()
            updateVm.openSheetAndCheck()
        }
    }
    LaunchedEffect(playBannerState, showUpdateSheet) {
        if (!showUpdateSheet || !BuildConfig.USE_PLAY_IN_APP_UPDATES) return@LaunchedEffect
        when (playBannerState) {
            is PlayInAppUpdateBannerUiState.Downloading,
            PlayInAppUpdateBannerUiState.ReadyToInstall,
            -> {
                updateVm.closeSheetForPlayProgress()
            }
            PlayInAppUpdateBannerUiState.Hidden -> Unit
        }
    }
    val highlightSection = highlightSectionKey?.substringBefore(".")
    val highlightItem = highlightSectionKey?.substringAfter(".", "")?.takeIf { it.isNotEmpty() }
    // rememberSaveable, NOT remember: this request counter is acknowledged by a matching
    // rememberSaveable counter in the receiving section (see RemindersSection's
    // `rememberSettingsItemHighlightActive`). A monotonic-counter handshake only works if both
    // halves have the same lifetime. With a plain remember, the request side reset to 0 every time
    // Settings left the back stack while the ack side survived at 1 - so the second item-level deep
    // link raised request 1 again, the ack already read 1, and the highlight silently never fired.
    var activeHighlightItem by rememberSaveable { mutableStateOf<String?>(null) }
    var activeHighlightItemRequestId by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(highlightSectionKey) {
        val key = highlightSection ?: return@LaunchedEffect
        activeHighlightItem = null
        // Canonicalise so a deep link written against an older routeKey still expands its section.
        val sectionRouteKey = canonicalSettingsSectionRouteKey(key) ?: key
        val wasCollapsed = sectionRouteKey in currentCollapsedSectionKeys
        updateCollapsedSettingsSectionKeys(currentCollapsedSectionKeys - sectionRouteKey)
        // Wait for expandVertically to finish before scrolling or starting item-level highlights.
        if (wasCollapsed) delay(SETTINGS_SECTION_EXPAND_SETTLE_DELAY_MS)
        val index =
            settingsSectionScrollIndex(sectionRouteKey, includeSettingsSection) ?: run {
                onHighlightHandled()
                return@LaunchedEffect
            }
        settingsListState.animateScrollToItem(index)
        if (highlightItem == null) {
            sectionHighlightKey = sectionRouteKey
            sectionHighlightExpiresAtMillis = SystemClock.elapsedRealtime() + SETTINGS_SECTION_HIGHLIGHT_DURATION_MS
            onHighlightHandled()
        } else {
            activeHighlightItem = highlightItem
            activeHighlightItemRequestId += 1
            onHighlightHandled()
        }
    }
    LaunchedEffect(sectionHighlightKey, sectionHighlightExpiresAtMillis) {
        if (sectionHighlightKey == null) return@LaunchedEffect
        val remainingHighlightMillis = sectionHighlightExpiresAtMillis - SystemClock.elapsedRealtime()
        if (remainingHighlightMillis > 0) delay(remainingHighlightMillis)
        sectionHighlightKey = null
        sectionHighlightExpiresAtMillis = 0L
    }
    val activeSectionHighlightKey =
        sectionHighlightKey.takeIf { sectionHighlightExpiresAtMillis > SystemClock.elapsedRealtime() }

    if (showUpdateSheet && BuildConfig.CHECK_UPDATES) {
        val updateSheetState =
            rememberBottomSheetState(
                initialValue = SheetValue.Expanded,
                confirmValueChange = { true },
                enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
            )
        val currentOrientation = LocalConfiguration.current.orientation
        LaunchedEffect(currentOrientation) {
            updateSheetState.expand()
        }
        // Deliberately a raw ModalBottomSheet rather than the shared AppBottomSheet wrapper:
        // 1. AppBottomSheet always wraps its body in its own verticalScroll. The changelog needs
        //    orientation-specific scrolling - a single outer scroll in landscape (so a downward
        //    drag still bubbles up to dismiss the sheet) vs. an inner-scrolled changelog box in
        //    portrait. A nested inner scroll under AppBottomSheet's outer scroll swallows the
        //    drag-to-dismiss delta in landscape, which is exactly the "won't drag down" bug.
        // 2. It needs a height cap (maxUpdateSheetHeight) and to re-expand on rotation below.
        // The shared AppBottomSheetDragHandle is still reused so the handle stays consistent.
        val liquidGlass = LocalLiquidGlass.current
        val windowBackdrop = LocalLiquidGlassWindowBackdrop.current
        val useRealLiquidGlass = liquidGlass && windowBackdrop != null
        val sheetShape = BottomSheetDefaults.ExpandedShape
        val updateSheetModifier =
            if (useRealLiquidGlass) {
                Modifier.rememberCrossWindowLiquidGlass(
                    shape = sheetShape,
                    tintColor = liquidGlassSheetTint(MaterialTheme.colorScheme.surfaceContainerLow),
                    blurRadius = 16.dp,
                    refractionHeight = 18.dp,
                    refractionAmount = 28.dp,
                    windowBackdrop = windowBackdrop,
                    repositionTrigger = {
                        try {
                            updateSheetState.requireOffset()
                        } catch (_: IllegalStateException) {
                            // Sheet offset is not initialized until first layout pass.
                        }
                        Unit
                    },
                )
            } else {
                Modifier
            }
        ModalBottomSheet(
            onDismissRequest = { updateVm.dismissSheet() },
            sheetState = updateSheetState,
            shape = sheetShape,
            containerColor =
                when {
                    useRealLiquidGlass -> Color.Transparent
                    liquidGlass -> liquidGlassWindowContainerColor(MaterialTheme.colorScheme.surfaceContainerLow)
                    else -> BottomSheetDefaults.ContainerColor
                },
            contentColor = MaterialTheme.colorScheme.onSurface,
            tonalElevation = if (liquidGlass) 0.dp else BottomSheetDefaults.Elevation,
            dragHandle = if (useRealLiquidGlass) null else ({ AppBottomSheetDragHandle() }),
            contentWindowInsets =
                if (useRealLiquidGlass) {
                    { WindowInsets(0, 0, 0, 0) }
                } else {
                    { BottomSheetDefaults.modalWindowInsets }
                },
        ) {
            if (liquidGlass && !useRealLiquidGlass) {
                ApplyDialogWindowLiquidGlassBlur()
            }
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .then(updateSheetModifier)
                        .then(if (useRealLiquidGlass) Modifier.navigationBarsPadding() else Modifier),
            ) {
                if (useRealLiquidGlass) {
                    AppBottomSheetDragHandle()
                }
                UpdateCheckBottomSheetContent(
                    maxSheetHeight = maxUpdateSheetHeight,
                    isCheckingUpdate = isCheckingUpdate,
                    updateInfo = updateInfo,
                    updateCheckFinishedWithoutResult = updateCheckFinishedWithoutResult,
                    updateCheckFailed = updateCheckFailed,
                    downloadProgress = downloadProgress,
                    changelogState = updateSheetChangelog,
                    showGithubExtraUi = BuildConfig.FLAVOR == "github",
                    useFdroidUpdates = BuildConfig.FLAVOR == "fdroid",
                    usePlayInAppUpdates = BuildConfig.USE_PLAY_IN_APP_UPDATES,
                    onDownloadClick = downloadUpdate,
                    onSkipVersionClick = { updateInfo?.let { availableUpdate -> updateVm.skipVersion(availableUpdate) } },
                )
            }
        }
    }

    Scaffold(
        containerColor = Color.Transparent,
        snackbarHost = {
            SnackbarHost(
                snackbarHostState,
                modifier = Modifier.padding(bottom = 80.dp),
            )
        },
    ) { _ ->
        // Pane mode (selectedSectionKey set) has no floating pill over this list, so the
        // bottom blur band that exists to sit under the pill is dropped.
        val paneHosted = selectedSectionKey != null
        val blurMod =
            remember(blurStyle, paneHosted) {
                blurStyle
                    ?.applyToScrollableList(bottomAlphaMultiplier = if (paneHosted) 0f else 1f)
                    ?: Modifier
            }
        val topInset = statusBarInset + if (showTopActions) 68.dp else 24.dp
        val bottomPadding = pillInset + 24.dp
        val listContentPadding =
            remember(topInset, bottomPadding) {
                PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = topInset,
                    bottom = bottomPadding,
                )
            }
        Box(Modifier.fillMaxSize()) {
            LazyColumn(
                state = settingsListState,
                modifier =
                    Modifier
                        .fillMaxSize()
                        .then(blurMod),
                contentPadding = listContentPadding,
                verticalArrangement = Arrangement.spacedBy(20.dp),
                userScrollEnabled = settingsScrollEnabled,
            ) {
                if (includeSettingsSection(SettingsSectionKey.Appearance)) {
                    item(key = "appearance") {
                        SettingsExpandableSection(
                            sectionKey = SettingsSectionKey.Appearance.routeKey,
                            materialSymbolName = SettingsSectionKey.Appearance.iconName,
                            title = stringResource(SettingsSectionKey.Appearance.titleRes),
                            collapsedSectionKeys = visibleCollapsedSectionKeys,
                            onCollapsedSectionKeysChange = ::updateCollapsedSettingsSectionKeys,
                            showHeader = showSectionHeaders,
                            highlightedSectionKey = activeSectionHighlightKey,
                        ) {
                            AppearanceSection(
                                prefs = themePrefs,
                                state = themeState,
                                snackbarHostState = snackbarHostState,
                            )
                        }
                    }
                }

                if (includeSettingsSection(SettingsSectionKey.NotesUi)) {
                    item(key = "notes_ui") {
                        SettingsExpandableSection(
                            sectionKey = SettingsSectionKey.NotesUi.routeKey,
                            materialSymbolName = SettingsSectionKey.NotesUi.iconName,
                            title = stringResource(SettingsSectionKey.NotesUi.titleRes),
                            collapsedSectionKeys = visibleCollapsedSectionKeys,
                            onCollapsedSectionKeysChange = ::updateCollapsedSettingsSectionKeys,
                            showHeader = showSectionHeaders,
                            highlightedSectionKey = activeSectionHighlightKey,
                        ) {
                            NotesUiSection(
                                prefs = notesUiPrefs,
                                state = notesUiState,
                            )
                        }
                    }
                }

                if (includeSettingsSection(SettingsSectionKey.Defaults)) {
                    item(key = "defaults") {
                        SettingsExpandableSection(
                            sectionKey = SettingsSectionKey.Defaults.routeKey,
                            materialSymbolName = SettingsSectionKey.Defaults.iconName,
                            title = stringResource(SettingsSectionKey.Defaults.titleRes),
                            collapsedSectionKeys = visibleCollapsedSectionKeys,
                            onCollapsedSectionKeysChange = ::updateCollapsedSettingsSectionKeys,
                            showHeader = showSectionHeaders,
                            highlightedSectionKey = activeSectionHighlightKey,
                        ) {
                            DefaultsSection(
                                defaultsState = defaultNoteState,
                                defaultNotePrefs = defaultNotePrefs,
                                scope = scope,
                            )
                        }
                    }
                }

                if (includeSettingsSection(SettingsSectionKey.Notifications)) {
                    item(key = "notifications") {
                        SettingsExpandableSection(
                            sectionKey = SettingsSectionKey.Notifications.routeKey,
                            materialSymbolName = SettingsSectionKey.Notifications.iconName,
                            title = stringResource(SettingsSectionKey.Notifications.titleRes),
                            collapsedSectionKeys = visibleCollapsedSectionKeys,
                            onCollapsedSectionKeysChange = ::updateCollapsedSettingsSectionKeys,
                            showHeader = showSectionHeaders,
                            highlightedSectionKey = activeSectionHighlightKey,
                        ) {
                            RemindersSection(
                                reminderState = reminderState,
                                reminderPrefs = reminderPrefs,
                                quickCaptureState = quickCaptureState,
                                quickCapturePrefs = quickCapturePrefs,
                                notificationsGranted = notificationsGranted,
                                notificationPermissionLauncher = notificationPermissionLauncher,
                                permissionLinked = permissionLinked,
                                canScheduleExactAlarms = canScheduleExactAlarms,
                                isIgnoringBatteryOptimizations = isIgnoringBatteryOptimizations,
                                scope = scope,
                                highlightItemKey = activeHighlightItem,
                                highlightItemRequestId = activeHighlightItemRequestId,
                            )
                        }
                    }
                }

                if (includeSettingsSection(SettingsSectionKey.Interaction)) {
                    item(key = "interaction") {
                        SettingsExpandableSection(
                            sectionKey = SettingsSectionKey.Interaction.routeKey,
                            materialSymbolName = SettingsSectionKey.Interaction.iconName,
                            title = stringResource(SettingsSectionKey.Interaction.titleRes),
                            collapsedSectionKeys = visibleCollapsedSectionKeys,
                            onCollapsedSectionKeysChange = ::updateCollapsedSettingsSectionKeys,
                            showHeader = showSectionHeaders,
                            highlightedSectionKey = activeSectionHighlightKey,
                        ) {
                            GroupedListColumn {
                                GroupedListItem(position = GroupPosition.FIRST) {
                                    SwipeGestureSettingsPanel(
                                        currentMode = interactionState.swipeGestureMode,
                                        onModeChange = { mode ->
                                            scope.launch { interactionPrefs.setSwipeGestureMode(mode) }
                                        },
                                        startAction = interactionState.swipeStartToEnd,
                                        endAction = interactionState.swipeEndToStart,
                                        onStartActionChange = { action ->
                                            scope.launch { interactionPrefs.setSwipeStartToEnd(action) }
                                        },
                                        onEndActionChange = { action ->
                                            scope.launch { interactionPrefs.setSwipeEndToStart(action) }
                                        },
                                        startActions = interactionState.swipeStartToEndRevealActions,
                                        endActions = interactionState.swipeEndToStartRevealActions,
                                        onRevealActionsChange = { startActions, endActions ->
                                            scope.launch {
                                                interactionPrefs.setSwipeRevealActions(startActions, endActions)
                                            }
                                        },
                                    )
                                }
                                SettingsToggleRow(
                                    position = GroupPosition.LAST,
                                    materialSymbolName = "vibration",
                                    title = stringResource(R.string.settings_haptic_feedback),
                                    subtitle = stringResource(R.string.settings_haptic_feedback_desc),
                                    checked = interactionState.hapticFeedbackEnabled,
                                    onCheckedChange = { enabled ->
                                        scope.launch { interactionPrefs.setHapticFeedbackEnabled(enabled) }
                                    },
                                )
                            }
                        }
                    }
                }

                if (includeSettingsSection(SettingsSectionKey.Security)) {
                    item(key = "security") {
                        SettingsExpandableSection(
                            sectionKey = SettingsSectionKey.Security.routeKey,
                            materialSymbolName = SettingsSectionKey.Security.iconName,
                            title = stringResource(SettingsSectionKey.Security.titleRes),
                            collapsedSectionKeys = visibleCollapsedSectionKeys,
                            onCollapsedSectionKeysChange = ::updateCollapsedSettingsSectionKeys,
                            showHeader = showSectionHeaders,
                            highlightedSectionKey = activeSectionHighlightKey,
                        ) {
                            LockSection(
                                lockState = lockState,
                                lockPrefs = lockPrefs,
                                biometricAvailable = biometricAvailable,
                                deviceCredentialAvailable = deviceCredentialAvailable,
                                snackbarHostState = snackbarHostState,
                                scope = scope,
                            )
                        }
                    }
                }

                if (BuildConfig.WEB_COMPANION_ENABLED && includeSettingsSection(SettingsSectionKey.DevicePairing)) {
                    item(key = "device_pairing") {
                        SettingsExpandableSection(
                            sectionKey = SettingsSectionKey.DevicePairing.routeKey,
                            materialSymbolName = SettingsSectionKey.DevicePairing.iconName,
                            title = stringResource(SettingsSectionKey.DevicePairing.titleRes),
                            collapsedSectionKeys = visibleCollapsedSectionKeys,
                            onCollapsedSectionKeysChange = ::updateCollapsedSettingsSectionKeys,
                            showHeader = showSectionHeaders,
                            highlightedSectionKey = activeSectionHighlightKey,
                        ) {
                            DevicePairingSection(
                                prefsState = devicePairingPrefsState,
                                runtimeState = devicePairingRuntimeState,
                                webCompanionPrefs = devicePairingPrefs,
                                webCompanionController = devicePairingController,
                                snackbarHostState = snackbarHostState,
                                scope = scope,
                                lockState = lockState,
                                verifyLockPin = { pin -> lockPrefs.verify(pin) },
                            )
                        }
                    }
                }

                if (includeSettingsSection(SettingsSectionKey.Backup)) {
                    item(key = "backup") {
                        SettingsExpandableSection(
                            sectionKey = SettingsSectionKey.Backup.routeKey,
                            materialSymbolName = SettingsSectionKey.Backup.iconName,
                            title = stringResource(SettingsSectionKey.Backup.titleRes),
                            collapsedSectionKeys = visibleCollapsedSectionKeys,
                            onCollapsedSectionKeysChange = ::updateCollapsedSettingsSectionKeys,
                            showHeader = showSectionHeaders,
                            highlightedSectionKey = activeSectionHighlightKey,
                        ) {
                            BackupSection(
                                backupState = backupState,
                                backupPrefs = backupPrefs,
                                backupKeyStore = backupKeyStore,
                                backupIo = backupIo,
                                snackbarHostState = snackbarHostState,
                                scope = scope,
                                onPickLocalFolder = {
                                    pendingBackupFolderTarget = BackupFolderTarget.Local
                                    folderLauncher.launch(null)
                                },
                                onPickCloudFolder = {
                                    pendingBackupFolderTarget = BackupFolderTarget.Cloud
                                    folderLauncher.launch(null)
                                },
                                onLaunchImportMerge = {
                                    importMergeLauncher.launch(
                                        arrayOf("application/zip", "application/json", "application/octet-stream", "*/*"),
                                    )
                                },
                                onLaunchImportReplace = {
                                    importReplaceLauncher.launch(
                                        arrayOf("application/zip", "application/json", "application/octet-stream", "*/*"),
                                    )
                                },
                            )
                        }
                    }
                }

                if (showsUpdatesSection(singleList) && includeSettingsSection(SettingsSectionKey.Updates)) {
                    item(key = "updates") {
                        SettingsExpandableSection(
                            sectionKey = SettingsSectionKey.Updates.routeKey,
                            materialSymbolName = SettingsSectionKey.Updates.iconName,
                            title = stringResource(SettingsSectionKey.Updates.titleRes),
                            collapsedSectionKeys = visibleCollapsedSectionKeys,
                            onCollapsedSectionKeysChange = ::updateCollapsedSettingsSectionKeys,
                            showHeader = showSectionHeaders,
                            highlightedSectionKey = activeSectionHighlightKey,
                        ) {
                            GroupedListColumn {
                                if (BuildConfig.CHECK_UPDATES) {
                                    UpdateCheckScheduleDropdown(
                                        position = GroupPosition.FIRST,
                                        selected = updateState.updateCheckSchedule,
                                        onSelect = { schedule ->
                                            scope.launch {
                                                updatePrefs.setUpdateCheckSchedule(schedule)
                                                updateCheckWorkScheduler.syncFromPreferences()
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    if (BuildConfig.FLAVOR == "github") {
                                        UpdateSettingsToggleItem(
                                            position = GroupPosition.MIDDLE,
                                            title = stringResource(R.string.settings_save_update_apk_to_downloads),
                                            checked = updateState.saveUpdateApkToDownloads,
                                            onCheckedChange = { enabled ->
                                                scope.launch { updatePrefs.setSaveUpdateApkToDownloads(enabled) }
                                            },
                                        )
                                    }
                                    UpdateSettingsToggleItem(
                                        position = GroupPosition.MIDDLE,
                                        title = stringResource(R.string.settings_notify_new_updates),
                                        checked = updateState.notifyOnNewUpdates,
                                        onCheckedChange = { enabled ->
                                            when {
                                                !enabled -> {
                                                    pendingEnableUpdateNotificationsAfterPermission = false
                                                    scope.launch { updatePrefs.setNotifyOnNewUpdates(false) }
                                                }
                                                updateState.updateCheckSchedule == UpdateCheckSchedule.NEVER -> {
                                                    scope.launch {
                                                        snackbarHostState.showSnackbar(
                                                            resources.getString(R.string.settings_notify_updates_need_auto_check),
                                                        )
                                                    }
                                                }
                                                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                                    ContextCompat.checkSelfPermission(
                                                        context,
                                                        Manifest.permission.POST_NOTIFICATIONS,
                                                    ) != PackageManager.PERMISSION_GRANTED -> {
                                                    pendingEnableUpdateNotificationsAfterPermission = true
                                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                                }
                                                !NotificationManagerCompat.from(context).areNotificationsEnabled() -> {
                                                    scope.launch {
                                                        snackbarHostState.showSnackbar(
                                                            resources.getString(R.string.settings_notify_updates_enable_notifications),
                                                        )
                                                    }
                                                    context.startActivity(notificationsAppSettingsIntent(context))
                                                }
                                                else -> scope.launch { updatePrefs.setNotifyOnNewUpdates(true) }
                                            }
                                        },
                                    )
                                    CheckForUpdatesRow(
                                        position = checkForUpdatesRowPosition(),
                                        availableUpdate = updateInfo,
                                        onClick = { beginUpdateCheck(true) },
                                    )
                                }
                                TrackUpdatesViaObtainXItem()
                            }
                        }
                    }
                }

                if (showsStandaloneObtainXCard(singleList)) {
                    item(key = "track_updates_via_obtainx") {
                        StandaloneTrackUpdatesViaObtainXCard()
                    }
                }

                if (devModeEnabled && selectedSectionKey == null) {
                    item(key = "dev_options_entry") {
                        DevOptionsSettingsEntry(
                            onClick = onOpenDevOptions,
                        )
                    }
                }

                if (includeSettingsSection(SettingsSectionKey.About)) {
                    item(key = "about") {
                        AboutSection(
                            modifier = Modifier.padding(top = aboutSectionTopPadding(singleList, devModeEnabled)),
                            onOpenIntro = onOpenIntro,
                            devModeEnabled = devModeEnabled,
                            onDevModeActivated = {
                                scope.launch { devModePrefs.setEnabled(true) }
                                onOpenDevOptions()
                            },
                            onLaunchPlayReview = { onFlowFinished ->
                                val hostActivity = context as? ComponentActivity
                                if (hostActivity != null) {
                                    appReviewLauncher.tryLaunchInAppReview(hostActivity, onFlowFinished)
                                } else {
                                    onFlowFinished()
                                }
                            },
                            showHeader = showAboutHeader,
                            showHeaderTitle = showAboutHeaderTitle,
                        )
                    }
                }
            }
            if (showTopActions) {
                Row(
                    modifier =
                        Modifier
                            .align(Alignment.TopEnd)
                            .statusBarsPadding()
                            .padding(top = 8.dp, end = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val actionButtonSize = rememberResponsiveActionButtonSize()
                    val actionIconSize = rememberResponsiveActionIconSize()
                    val openHelpLabel = stringResource(R.string.settings_open_help_cd)
                    RememberFilledTonalIconButton(
                        onClick = onOpenHelp,
                        modifier =
                            Modifier
                                .size(actionButtonSize)
                                .semantics {
                                    contentDescription = openHelpLabel
                                },
                        tooltipLabel = openHelpLabel,
                    ) {
                        Text(
                            text = "?",
                            style =
                                MaterialTheme.typography.titleLarge.copy(
                                    fontWeight = FontWeight.Normal,
                                    fontSize = actionIconSize.value.sp,
                                    lineHeight = actionIconSize.value.sp,
                                ),
                        )
                    }
                    val expandCollapseAllLabel =
                        stringResource(
                            if (allSettingsSectionsCollapsed) {
                                R.string.settings_expand_all_sections_cd
                            } else {
                                R.string.settings_collapse_all_sections_cd
                            },
                        )
                    RememberFilledTonalIconButton(
                        onClick = {
                            updateCollapsedSettingsSectionKeys(
                                if (allSettingsSectionsCollapsed) {
                                    currentCollapsedSectionKeys - settingsExpandableSectionKeys
                                } else {
                                    currentCollapsedSectionKeys + settingsExpandableSectionKeys
                                },
                            )
                        },
                        modifier =
                            Modifier
                                .size(actionButtonSize)
                                .semantics {
                                    contentDescription = expandCollapseAllLabel
                                },
                        tooltipLabel = expandCollapseAllLabel,
                    ) {
                        RememberMaterialRoundedSymbol(
                            name = if (allSettingsSectionsCollapsed) "unfold_more" else "unfold_less",
                            size = actionIconSize,
                            weight = FontWeight.Medium,
                        )
                    }
                }
            }
        }
    }

    pendingEncryptedBackup?.let { encrypted ->
        BackupPasswordPromptDialog(
            isBusy = encryptedBackupPromptBusy,
            errorMessage = encryptedBackupPromptError,
            onDismiss = {
                if (!encryptedBackupPromptBusy) {
                    pendingEncryptedBackup = null
                    encryptedBackupPromptError = null
                }
            },
            onConfirm = { enteredPassword ->
                encryptedBackupPromptBusy = true
                encryptedBackupPromptError = null
                scope.launch {
                    val decryptedResult =
                        backupIo.decryptBackupToTempZip(
                            uri = encrypted.uri,
                            password = enteredPassword.toCharArray(),
                        )
                    decryptedResult.fold(
                        onSuccess = { decryptedFile ->
                            encryptedBackupPromptBusy = false
                            pendingEncryptedBackup = null
                            when (encrypted.action) {
                                EncryptedBackupAction.ImportMerge -> {
                                    val count =
                                        try {
                                            backupIo.importFrom(
                                                uri = Uri.fromFile(decryptedFile),
                                                preserveIdsForNotes = false,
                                            )
                                        } finally {
                                            decryptedFile.delete()
                                        }
                                    val message =
                                        resources.getQuantityString(R.plurals.toast_imported_notes, count, count)
                                    snackbarHostState.showSnackbar(
                                        message = message,
                                        duration = SnackbarDuration.Short,
                                    )
                                }
                                EncryptedBackupAction.RestoreReplace -> {
                                    val decryptedUri = Uri.fromFile(decryptedFile)
                                    var inspectionCompleted = false
                                    val summary =
                                        try {
                                            backupIo.inspectRestoreMedia(decryptedUri).also {
                                                inspectionCompleted = true
                                            }
                                        } finally {
                                            if (!inspectionCompleted) {
                                                decryptedFile.delete()
                                            }
                                        }
                                    pendingRestore =
                                        PendingRestore(
                                            uri = decryptedUri,
                                            mediaSummary = summary,
                                            tempFileToDelete = decryptedFile,
                                        )
                                }
                            }
                        },
                        onFailure = {
                            encryptedBackupPromptBusy = false
                            encryptedBackupPromptError =
                                resources.getString(R.string.backup_encryption_decrypt_failed)
                        },
                    )
                }
            },
        )
    }

    pendingRestore?.let { restore ->
        val restoreStarted = remember(restore.tempFileToDelete) { AtomicBoolean(false) }
        DisposableEffect(restore.tempFileToDelete) {
            onDispose {
                if (!restoreStarted.get()) {
                    restore.tempFileToDelete?.delete()
                }
            }
        }
        RememberAlertDialog(
            onDismissRequest = {
                restore.tempFileToDelete?.delete()
                pendingRestore = null
            },
            properties = rememberDialogProperties(),
            title = { Text(stringResource(R.string.settings_restore_confirm_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.settings_restore_confirm_body))
                    if (restore.mediaSummary.hasMissingMedia) {
                        Text(
                            text = stringResource(R.string.settings_restore_media_missing_warning),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            },
            confirmButton = {
                RememberTextButton(
                    onClick = {
                        restoreStarted.set(true)
                        pendingRestore = null
                        scope.launch {
                            try {
                                showBackupRestoreOutcome(
                                    context,
                                    snackbarHostState,
                                    backupIo.restoreFullReplace(restore.uri),
                                )
                            } finally {
                                restore.tempFileToDelete?.delete()
                            }
                        }
                    },
                ) {
                    // Restore replaces existing data, so keep this low-emphasis + error-colored.
                    Text(
                        text = stringResource(R.string.settings_restore_go_ahead),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                RememberTextButton(
                    onClick = {
                        restore.tempFileToDelete?.delete()
                        pendingRestore = null
                    },
                ) {
                    Text(
                        text = stringResource(R.string.common_cancel),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
        )
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun DevOptionsSettingsEntry(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sharedScope = LocalSharedTransitionScope.current
    val navScope = LocalNavAnimatedVisibilityScope.current
    val sharedBoundsSpec = reducedMotionAwareSpec(MaterialTheme.motionScheme.defaultSpatialSpec<Rect>())
    val sharedBoundsTransform = BoundsTransform { _, _ -> sharedBoundsSpec }
    val sharedModifier =
        if (sharedScope != null && navScope != null) {
            with(sharedScope) {
                Modifier.sharedBounds(
                    sharedContentState = rememberSharedContentState(key = DEV_OPTIONS_SHARED_BOUNDS_KEY),
                    animatedVisibilityScope = navScope,
                    boundsTransform = sharedBoundsTransform,
                )
            }
        } else {
            Modifier
        }
    Row(
        modifier =
            modifier
                .then(sharedModifier)
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .appClickable(onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier =
                Modifier
                    .size(36.dp)
                    .clip(MaterialTheme.shapes.extraExtraLarge)
                    .background(
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.48f),
                    ),
            contentAlignment = Alignment.Center,
        ) {
            RememberMaterialRoundedSymbol(
                name = "developer_board",
                size = 21.dp,
                tint = MaterialTheme.colorScheme.primary,
                weight = FontWeight.Medium,
            )
        }
        Text(
            text = stringResource(R.string.dev_options_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        SettingsArrowOutwardBadge()
    }
}

/** Trailing badge for settings rows that leave the settings list (Developer options, ObtainX). */
@Composable
internal fun SettingsArrowOutwardBadge(modifier: Modifier = Modifier) {
    Box(
        modifier =
            modifier
                .size(32.dp)
                .clip(MaterialTheme.shapes.extraExtraLarge)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        RememberMaterialRoundedSymbol(
            name = "arrow_outward",
            size = 20.dp,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            weight = FontWeight.Medium,
        )
    }
}

private fun notificationsAppSettingsIntent(context: Context): Intent =
    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    }

private fun openFdroidPackagePage(context: Context) {
    val fdroidIntent =
        Intent(Intent.ACTION_VIEW, "fdroid.app:${context.packageName}".toUri()).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    try {
        context.startActivity(fdroidIntent)
    } catch (_: ActivityNotFoundException) {
        val webIntent =
            Intent(
                Intent.ACTION_VIEW,
                "https://f-droid.org/packages/${context.packageName}/".toUri(),
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        context.startActivity(webIntent)
    }
}

/**
 * Index of a section's item within the settings list, derived from declaration order and the
 * sections actually emitted.
 *
 * This was a hardcoded `routeKey -> index` map, which silently pointed at the wrong section whenever
 * the list changed: removing the Haptics section left every index below it off by one, and in
 * two-pane mode - where [includeSettingsSection] emits only the selected section - all of them were
 * wrong. Deriving it means adding, removing or hiding a section cannot leave it stale.
 *
 * About and DevOptions are emitted after a non-section item, so they are not scroll targets, which
 * matches the old map having no entry for them.
 */
private fun settingsSectionScrollIndex(
    storedRouteKey: String,
    isIncluded: (SettingsSectionKey) -> Boolean,
): Int? {
    val canonicalRouteKey = canonicalSettingsSectionRouteKey(storedRouteKey) ?: return null
    val target =
        SettingsSectionKey.entries.firstOrNull { section -> section.routeKey == canonicalRouteKey }
            ?: return null
    if (target == SettingsSectionKey.About || target == SettingsSectionKey.DevOptions) return null
    if (!isIncluded(target)) return null
    return SettingsSectionKey.entries
        .takeWhile { section -> section != target }
        .count { section -> isIncluded(section) }
}
