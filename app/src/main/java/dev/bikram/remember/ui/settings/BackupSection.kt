package dev.bikram.remember.ui.settings

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.bikram.remember.R
import dev.bikram.remember.backup.BackupKeyStore
import dev.bikram.remember.backup.RememberBackupWork
import dev.bikram.remember.data.BackupIo
import dev.bikram.remember.data.BackupPreferencesState
import dev.bikram.remember.data.BackupPrefs
import dev.bikram.remember.ui.common.RememberMaterialRoundedSymbol
import dev.bikram.remember.ui.common.ResponsiveActionLayout
import dev.bikram.remember.ui.common.responsiveActionLayout
import dev.bikram.remember.ui.components.RememberActionLabel
import dev.bikram.remember.ui.components.RememberAssistChip
import dev.bikram.remember.ui.components.RememberFilterChip
import dev.bikram.remember.ui.components.RememberOutlinedButton
import dev.bikram.remember.ui.components.rememberRememberFilterChipBorder
import dev.bikram.remember.ui.components.rememberRememberFilterChipColors
import dev.bikram.remember.ui.components.settings.GroupPosition
import dev.bikram.remember.ui.components.settings.GroupedListColumn
import dev.bikram.remember.ui.components.settings.GroupedListItem
import dev.bikram.remember.ui.feedback.appClickable
import dev.bikram.remember.ui.theme.LocalLiquidGlass
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Backup section: local and cloud folder pickers (long-click to clear), three
 * include/auto/schedule toggles that disable until at least one folder is selected,
 * an "import" / "export now" pair, and a "restore (replace)" pill.
 *
 * Pulled out of [SettingsRoute] in audit 3.1. The four launcher actions (local /
 * cloud folder pick, import-merge, import-replace) are exposed as plain callbacks so
 * this composable does not need to know about the underlying ActivityResult plumbing.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BackupSection(
    backupState: BackupPreferencesState,
    backupPrefs: BackupPrefs,
    backupKeyStore: BackupKeyStore,
    backupIo: BackupIo,
    snackbarHostState: SnackbarHostState,
    scope: CoroutineScope,
    onPickLocalFolder: () -> Unit,
    onPickCloudFolder: () -> Unit,
    onLaunchImportMerge: () -> Unit,
    onLaunchImportReplace: () -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current

    val internalStorageDisplayName = stringResource(R.string.filesystem_folder_picker_internal_storage)
    val chooseLocalFolderLabel = stringResource(R.string.settings_choose_local_backup_folder)
    val chooseCloudFolderLabel = stringResource(R.string.settings_choose_cloud_backup_file)
    val resolvedLocalFolderLabel by produceState(
        initialValue =
            backupState.exportFolderUri
                .takeIf { it.isNotBlank() }
                ?.let { internalStorageDisplayName } ?: chooseLocalFolderLabel,
        backupState.exportFolderUri,
        internalStorageDisplayName,
        chooseLocalFolderLabel,
    ) {
        val uriString = backupState.exportFolderUri
        value =
            if (uriString.isBlank()) {
                chooseLocalFolderLabel
            } else {
                withContext(Dispatchers.IO) {
                    exportFolderDisplayLabel(context, uriString, internalStorageDisplayName)
                }
            }
    }
    val resolvedCloudFolderLabel by produceState(
        initialValue =
            backupState.cloudExportFolderUri
                .takeIf { it.isNotBlank() }
                ?.let { internalStorageDisplayName } ?: chooseCloudFolderLabel,
        backupState.cloudExportFolderUri,
        internalStorageDisplayName,
        chooseCloudFolderLabel,
    ) {
        val uriString = backupState.cloudExportFolderUri
        value =
            if (uriString.isBlank()) {
                chooseCloudFolderLabel
            } else {
                withContext(Dispatchers.IO) {
                    exportFolderDisplayLabel(context, uriString, internalStorageDisplayName)
                }
            }
    }
    val localFolderLabel = resolvedLocalFolderLabel
    val cloudFolderLabel = resolvedCloudFolderLabel
    val hasLocalFolder = backupState.exportFolderUri.isNotBlank()
    val hasCloudFolder = backupState.cloudExportFolderUri.isNotBlank()
    val exportFolderReady = hasLocalFolder || hasCloudFolder
    val includeMediaSwitchEnabled = exportFolderReady || backupState.includeMediaInBackup
    val autoExportSwitchEnabled = exportFolderReady || backupState.autoExportOnChange
    val scheduledExportSwitchEnabled = exportFolderReady || backupState.scheduledExportEnabled
    val encryptBackupsSwitchEnabled = exportFolderReady || backupState.backupEncryptionEnabled

    var showSetupDialog by remember { mutableStateOf(false) }
    var setupBusy by remember { mutableStateOf(false) }
    var setupError by remember { mutableStateOf<String?>(null) }
    var pendingDisableDestinationCloud by remember { mutableStateOf<Boolean?>(null) }
    var showDisableAllDialog by remember { mutableStateOf(false) }
    var disableAllRequiresPassword by remember { mutableStateOf(true) }
    var disableAllBusy by remember { mutableStateOf(false) }
    var disableAllError by remember { mutableStateOf<String?>(null) }
    var showChangePasswordDialog by remember { mutableStateOf(false) }
    var changePasswordLocalKeyMissing by remember { mutableStateOf(false) }
    var changePasswordBusy by remember { mutableStateOf(false) }
    var changePasswordError by remember { mutableStateOf<String?>(null) }

    fun openDisableAllDialog() {
        scope.launch {
            disableAllRequiresPassword = backupKeyStore.hasStoredKey()
            disableAllError = null
            showDisableAllDialog = true
        }
    }

    fun openChangePasswordDialog() {
        scope.launch {
            val keyUsable = backupKeyStore.hasStoredKey()
            changePasswordLocalKeyMissing = !keyUsable
            changePasswordError = null
            showChangePasswordDialog = true
        }
    }

    GroupedListColumn {
        BackupFolderPickerItem(
            position = GroupPosition.FIRST,
            title = localFolderLabel,
            subtitle = stringResource(R.string.settings_local_backup_folder_hint),
            accessibilityLabel = stringResource(R.string.settings_choose_local_backup_folder),
            onClick = onPickLocalFolder,
            onLongClick = {
                if (backupState.exportFolderUri.isNotBlank()) {
                    scope.launch {
                        backupPrefs.setExportFolderUri("")
                        val turnedOffEncryption =
                            backupState.backupEncryptionEnabled &&
                                backupState.encryptLocalBackups &&
                                !backupState.encryptCloudBackups
                        if (turnedOffEncryption) {
                            backupKeyStore.clear()
                            backupPrefs.disableBackupEncryption()
                        } else if (backupState.encryptLocalBackups) {
                            backupPrefs.setEncryptLocalBackups(false)
                        }
                        RememberBackupWork.updateSchedule(context, backupPrefs.snapshot())
                        snackbarHostState.showSnackbar(
                            message =
                                resources.getString(
                                    if (turnedOffEncryption) {
                                        R.string.backup_encryption_folder_cleared_disabled_snackbar
                                    } else {
                                        R.string.settings_local_backup_folder_cleared
                                    },
                                ),
                            duration = SnackbarDuration.Short,
                        )
                    }
                }
            },
        )
        BackupFolderPickerItem(
            position = GroupPosition.MIDDLE,
            title = cloudFolderLabel,
            subtitle = stringResource(R.string.settings_cloud_backup_folder_hint),
            accessibilityLabel = stringResource(R.string.settings_choose_cloud_backup_file),
            onClick = onPickCloudFolder,
            onLongClick = {
                if (backupState.cloudExportFolderUri.isNotBlank()) {
                    scope.launch {
                        backupPrefs.setCloudExportFolderUri("")
                        val turnedOffEncryption =
                            backupState.backupEncryptionEnabled &&
                                backupState.encryptCloudBackups &&
                                !backupState.encryptLocalBackups
                        if (turnedOffEncryption) {
                            backupKeyStore.clear()
                            backupPrefs.disableBackupEncryption()
                        } else if (backupState.encryptCloudBackups) {
                            backupPrefs.setEncryptCloudBackups(false)
                        }
                        RememberBackupWork.updateSchedule(context, backupPrefs.snapshot())
                        snackbarHostState.showSnackbar(
                            message =
                                resources.getString(
                                    if (turnedOffEncryption) {
                                        R.string.backup_encryption_folder_cleared_disabled_snackbar
                                    } else {
                                        R.string.settings_cloud_backup_file_cleared
                                    },
                                ),
                            duration = SnackbarDuration.Short,
                        )
                    }
                }
            },
        )
        BackupFolderSettingsToggleItem(
            position = GroupPosition.MIDDLE,
            title = stringResource(R.string.settings_include_media_in_backup),
            subtitle = stringResource(R.string.settings_include_media_in_backup_hint),
            infoTooltipText = stringResource(R.string.settings_include_media_in_backup_tooltip),
            infoContentDescription = stringResource(R.string.settings_include_media_info_cd),
            checked = backupState.includeMediaInBackup,
            switchEnabled = includeMediaSwitchEnabled,
            onDisabledInteraction = {
                scope.launch {
                    snackbarHostState.showSnackbar(
                        message = resources.getString(R.string.settings_export_select_folder_first),
                        duration = SnackbarDuration.Short,
                    )
                }
            },
            onCheckedChange = { enabled ->
                scope.launch {
                    backupPrefs.setIncludeMediaInBackup(enabled)
                }
            },
        )
        BackupFolderSettingsToggleItem(
            position = GroupPosition.MIDDLE,
            title = stringResource(R.string.settings_compress_images),
            subtitle = stringResource(R.string.settings_compress_images_hint),
            infoTooltipText = stringResource(R.string.settings_compress_images_tooltip),
            infoContentDescription = stringResource(R.string.settings_compress_images_info_cd),
            checked = backupState.compressImages,
            switchEnabled = true,
            onDisabledInteraction = null,
            onCheckedChange = { enabled ->
                scope.launch {
                    backupPrefs.setCompressImages(enabled)
                }
            },
        )
        BackupFolderSettingsToggleItem(
            position = GroupPosition.MIDDLE,
            title = stringResource(R.string.settings_auto_export_on_change),
            subtitle = stringResource(R.string.settings_auto_export_on_change_hint),
            checked = backupState.autoExportOnChange,
            switchEnabled = autoExportSwitchEnabled,
            onDisabledInteraction = {
                scope.launch {
                    snackbarHostState.showSnackbar(
                        message = resources.getString(R.string.settings_export_select_folder_first),
                        duration = SnackbarDuration.Short,
                    )
                }
            },
            onCheckedChange = { enabled ->
                scope.launch {
                    backupPrefs.setAutoExportOnChange(enabled)
                    RememberBackupWork.updateSchedule(context, backupPrefs.snapshot())
                }
            },
        )
        BackupFolderSettingsToggleItem(
            position = GroupPosition.MIDDLE,
            title = stringResource(R.string.settings_scheduled_export),
            subtitle = stringResource(R.string.settings_scheduled_export_hint),
            checked = backupState.scheduledExportEnabled,
            switchEnabled = scheduledExportSwitchEnabled,
            onDisabledInteraction = {
                scope.launch {
                    snackbarHostState.showSnackbar(
                        message = resources.getString(R.string.settings_export_select_folder_first),
                        duration = SnackbarDuration.Short,
                    )
                }
            },
            onCheckedChange = { enabled ->
                scope.launch {
                    backupPrefs.setScheduledExportEnabled(enabled)
                    RememberBackupWork.updateSchedule(context, backupPrefs.snapshot())
                }
            },
        )
        GroupedListItem(
            position = GroupPosition.MIDDLE,
            onClick = {
                if (!encryptBackupsSwitchEnabled) {
                    scope.launch {
                        snackbarHostState.showSnackbar(
                            message = resources.getString(R.string.settings_export_select_folder_first),
                            duration = SnackbarDuration.Short,
                        )
                    }
                } else if (!backupState.backupEncryptionEnabled) {
                    setupError = null
                    showSetupDialog = true
                } else {
                    openDisableAllDialog()
                }
            },
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                BackupFolderSettingsToggleItem(
                    title = stringResource(R.string.settings_encrypt_backups),
                    subtitle =
                        if (backupState.backupEncryptionEnabled) {
                            stringResource(R.string.settings_encrypt_backups_active_hint)
                        } else {
                            stringResource(R.string.settings_encrypt_backups_hint)
                        },
                    infoTooltipText =
                        if (backupState.backupEncryptionEnabled) {
                            stringResource(R.string.settings_encrypt_backups_tooltip)
                        } else {
                            null
                        },
                    infoContentDescription =
                        if (backupState.backupEncryptionEnabled) {
                            stringResource(R.string.settings_encrypt_backups_info_cd)
                        } else {
                            null
                        },
                    checked = backupState.backupEncryptionEnabled,
                    switchEnabled = encryptBackupsSwitchEnabled,
                    onDisabledInteraction = {
                        scope.launch {
                            snackbarHostState.showSnackbar(
                                message = resources.getString(R.string.settings_export_select_folder_first),
                                duration = SnackbarDuration.Short,
                            )
                        }
                    },
                    onCheckedChange = { enabled ->
                        if (enabled) {
                            setupError = null
                            showSetupDialog = true
                        } else {
                            openDisableAllDialog()
                        }
                    },
                )
                if (backupState.backupEncryptionEnabled) {
                    BoxWithConstraints(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                    ) {
                        val compactChips = maxWidth < 330.dp
                        val chipTextStyle =
                            if (compactChips) {
                                MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp)
                            } else {
                                MaterialTheme.typography.labelMedium
                            }
                        val checkIconSize = if (compactChips) 14.dp else 16.dp
                        val toggleChipSpacing = if (compactChips) 6.dp else 16.dp
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            val cloudSelected = backupState.encryptCloudBackups && hasCloudFolder
                            val localSelected = backupState.encryptLocalBackups && hasLocalFolder
                            val cloudAvailable = hasCloudFolder || cloudSelected
                            val localAvailable = hasLocalFolder || localSelected
                            val liquidGlass = LocalLiquidGlass.current
                            val unavailableChipColors =
                                if (liquidGlass) {
                                    FilterChipDefaults.filterChipColors(
                                        containerColor =
                                            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.20f),
                                        labelColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                                        iconColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                                    )
                                } else {
                                    FilterChipDefaults.filterChipColors(
                                        labelColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                                        iconColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                                    )
                                }
                            val unavailableChipBorder =
                                rememberRememberFilterChipBorder(
                                    enabled = false,
                                    selected = false,
                                )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(toggleChipSpacing),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RememberFilterChip(
                                    selected = cloudSelected,
                                    colors =
                                        if (cloudAvailable) {
                                            rememberRememberFilterChipColors()
                                        } else {
                                            unavailableChipColors
                                        },
                                    border =
                                        if (cloudAvailable) {
                                            rememberRememberFilterChipBorder(enabled = true, selected = cloudSelected)
                                        } else {
                                            unavailableChipBorder
                                        },
                                    onClick = {
                                        if (!hasCloudFolder) {
                                            scope.launch {
                                                snackbarHostState.showSnackbar(
                                                    message =
                                                        resources.getString(
                                                            R.string.backup_encryption_select_cloud_folder_first,
                                                        ),
                                                    duration = SnackbarDuration.Short,
                                                )
                                            }
                                            return@RememberFilterChip
                                        }
                                        if (cloudSelected) {
                                            if (!localSelected) {
                                                openDisableAllDialog()
                                            } else {
                                                pendingDisableDestinationCloud = true
                                            }
                                        } else {
                                            scope.launch {
                                                backupPrefs.setEncryptCloudBackups(true)
                                                snackbarHostState.showSnackbar(
                                                    message =
                                                        resources.getString(
                                                            R.string.backup_encryption_cloud_enabled_snackbar,
                                                        ),
                                                    duration = SnackbarDuration.Short,
                                                )
                                            }
                                        }
                                    },
                                    leadingIcon =
                                        if (cloudSelected) {
                                            {
                                                RememberMaterialRoundedSymbol(
                                                    name = "check",
                                                    size = checkIconSize,
                                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                                )
                                            }
                                        } else {
                                            null
                                        },
                                    label = {
                                        Text(
                                            text = stringResource(R.string.backup_encryption_chip_cloud),
                                            style = chipTextStyle,
                                            maxLines = 1,
                                        )
                                    },
                                )
                                RememberFilterChip(
                                    selected = localSelected,
                                    colors =
                                        if (localAvailable) {
                                            rememberRememberFilterChipColors()
                                        } else {
                                            unavailableChipColors
                                        },
                                    border =
                                        if (localAvailable) {
                                            rememberRememberFilterChipBorder(enabled = true, selected = localSelected)
                                        } else {
                                            unavailableChipBorder
                                        },
                                    onClick = {
                                        if (!hasLocalFolder) {
                                            scope.launch {
                                                snackbarHostState.showSnackbar(
                                                    message =
                                                        resources.getString(
                                                            R.string.backup_encryption_select_local_folder_first,
                                                        ),
                                                    duration = SnackbarDuration.Short,
                                                )
                                            }
                                            return@RememberFilterChip
                                        }
                                        if (localSelected) {
                                            if (!cloudSelected) {
                                                openDisableAllDialog()
                                            } else {
                                                pendingDisableDestinationCloud = false
                                            }
                                        } else {
                                            scope.launch {
                                                backupPrefs.setEncryptLocalBackups(true)
                                                snackbarHostState.showSnackbar(
                                                    message =
                                                        resources.getString(
                                                            R.string.backup_encryption_local_enabled_snackbar,
                                                        ),
                                                    duration = SnackbarDuration.Short,
                                                )
                                            }
                                        }
                                    },
                                    leadingIcon =
                                        if (localSelected) {
                                            {
                                                RememberMaterialRoundedSymbol(
                                                    name = "check",
                                                    size = checkIconSize,
                                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                                )
                                            }
                                        } else {
                                            null
                                        },
                                    label = {
                                        Text(
                                            text = stringResource(R.string.backup_encryption_chip_local),
                                            style = chipTextStyle,
                                            maxLines = 1,
                                        )
                                    },
                                )
                            }
                            RememberAssistChip(
                                onClick = ::openChangePasswordDialog,
                                shape = ButtonDefaults.outlinedShape,
                                border =
                                    if (liquidGlass) {
                                        null
                                    } else {
                                        AssistChipDefaults.assistChipBorder(
                                            enabled = true,
                                            borderColor = MaterialTheme.colorScheme.primary,
                                        )
                                    },
                                label = {
                                    Text(
                                        text = stringResource(R.string.backup_encryption_chip_change_password),
                                        style = chipTextStyle,
                                        maxLines = 1,
                                    )
                                },
                            )
                        }
                    }
                }
            }
        }
        GroupedListItem(position = GroupPosition.LAST) {
            val backupHelpCd = stringResource(R.string.settings_backup_help_icon_cd)
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val stacked =
                        responsiveActionLayout(
                            availableWidth = maxWidth,
                            effectiveFontScale = LocalDensity.current.fontScale,
                            itemCount = 2,
                        ) == ResponsiveActionLayout.STACKED
                    if (stacked) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            RememberOutlinedButton(
                                onClick = onLaunchImportMerge,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                RememberActionLabel(stringResource(R.string.settings_import_rules))
                            }
                            RememberOutlinedButton(
                                onClick = {
                                    if (exportFolderReady) {
                                        scope.launch {
                                            val exportOutcome = backupIo.exportToConfiguredFolders()
                                            val message =
                                                exportOutcome.fold(
                                                    onSuccess = { fileNames ->
                                                        resources.getQuantityString(
                                                            R.plurals.toast_exported_to_destinations,
                                                            fileNames.size,
                                                            fileNames.size,
                                                        )
                                                    },
                                                    onFailure = {
                                                        resources.getString(R.string.toast_export_failed)
                                                    },
                                                )
                                            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                                        }
                                    } else {
                                        scope.launch {
                                            snackbarHostState.showSnackbar(
                                                message = resources.getString(R.string.settings_export_select_folder_first),
                                                duration = SnackbarDuration.Short,
                                            )
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                RememberActionLabel(stringResource(R.string.settings_export_now))
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RememberOutlinedButton(
                                onClick = onLaunchImportMerge,
                                modifier = Modifier.weight(1f),
                            ) {
                                RememberActionLabel(stringResource(R.string.settings_import_rules))
                            }
                            RememberOutlinedButton(
                                onClick = {
                                    if (exportFolderReady) {
                                        scope.launch {
                                            val exportOutcome = backupIo.exportToConfiguredFolders()
                                            val message =
                                                exportOutcome.fold(
                                                    onSuccess = { fileNames ->
                                                        resources.getQuantityString(
                                                            R.plurals.toast_exported_to_destinations,
                                                            fileNames.size,
                                                            fileNames.size,
                                                        )
                                                    },
                                                    onFailure = {
                                                        resources.getString(R.string.toast_export_failed)
                                                    },
                                                )
                                            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                                        }
                                    } else {
                                        scope.launch {
                                            snackbarHostState.showSnackbar(
                                                message = resources.getString(R.string.settings_export_select_folder_first),
                                                duration = SnackbarDuration.Short,
                                            )
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            ) {
                                RememberActionLabel(stringResource(R.string.settings_export_now))
                            }
                        }
                    }
                }
                val restoreShape = ButtonDefaults.outlinedShape
                val restoreOutline = MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
                val restoreLabelColor = MaterialTheme.colorScheme.error
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            // heightIn (not a fixed height) lets the button grow to fit the label
                            // on large-font devices instead of vertically clipping it.
                            .heightIn(min = 40.dp)
                            .clip(restoreShape)
                            .border(BorderStroke(1.dp, restoreOutline), restoreShape),
                ) {
                    // The label is the height driver; the click layer matches the final size.
                    RememberActionLabel(
                        text = stringResource(R.string.settings_restore_backup),
                        style = MaterialTheme.typography.labelLarge.copy(color = restoreLabelColor),
                        modifier =
                            Modifier
                                .align(Alignment.Center)
                                // Keep the centered label clear of the trailing 40.dp info icon.
                                .padding(horizontal = 40.dp, vertical = 6.dp),
                    )
                    Box(
                        modifier =
                            Modifier
                                .matchParentSize()
                                .appClickable(onClick = onLaunchImportReplace),
                    )
                    Box(
                        modifier =
                            Modifier
                                .align(Alignment.CenterEnd)
                                .fillMaxHeight()
                                .width(40.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        SettingsInfoDropdown(
                            title = stringResource(R.string.settings_backup_help_title),
                            tipText = stringResource(R.string.settings_backup_help_body),
                            contentDescription = backupHelpCd,
                            iconTint = restoreLabelColor.copy(alpha = 0.75f),
                        )
                    }
                }
            }
        }
    }

    if (showSetupDialog) {
        BackupEncryptionSetupDialog(
            hasCloudFolder = hasCloudFolder,
            hasLocalFolder = hasLocalFolder,
            isBusy = setupBusy,
            errorMessage = setupError,
            onDismiss = {
                if (!setupBusy) {
                    showSetupDialog = false
                    setupError = null
                }
            },
            onComplete = { encryptCloud, encryptLocal, password ->
                setupBusy = true
                setupError = null
                scope.launch {
                    val result = backupKeyStore.setupAndVerify(password.toCharArray())
                    if (result.isSuccess) {
                        backupPrefs.setBackupEncryption(
                            enabled = true,
                            encryptCloud = encryptCloud,
                            encryptLocal = encryptLocal,
                        )
                        setupBusy = false
                        showSetupDialog = false
                        snackbarHostState.showSnackbar(
                            message = resources.getString(R.string.backup_encryption_enabled_snackbar),
                            duration = SnackbarDuration.Short,
                        )
                    } else {
                        setupBusy = false
                        setupError = resources.getString(R.string.backup_encryption_setup_failed)
                    }
                }
            },
        )
    }

    pendingDisableDestinationCloud?.let { isCloud ->
        DisableDestinationEncryptionDialog(
            isCloud = isCloud,
            onDismiss = { pendingDisableDestinationCloud = null },
            onConfirm = {
                pendingDisableDestinationCloud = null
                scope.launch {
                    if (isCloud) {
                        backupPrefs.setEncryptCloudBackups(false)
                    } else {
                        backupPrefs.setEncryptLocalBackups(false)
                    }
                }
            },
        )
    }

    if (showDisableAllDialog) {
        DisableAllEncryptionDialog(
            requirePassword = disableAllRequiresPassword,
            isBusy = disableAllBusy,
            errorMessage = disableAllError,
            onDismiss = {
                if (!disableAllBusy) {
                    showDisableAllDialog = false
                    disableAllError = null
                }
            },
            onVerifyCurrentPassword = backupKeyStore::verifyCurrentPassword,
            onConfirm = { enteredPassword, alreadyVerified ->
                disableAllBusy = true
                disableAllError = null
                scope.launch {
                    val valid =
                        !disableAllRequiresPassword ||
                            alreadyVerified ||
                            backupKeyStore.verifyCurrentPassword(enteredPassword.toCharArray())
                    if (valid) {
                        backupKeyStore.clear()
                        backupPrefs.disableBackupEncryption()
                        disableAllBusy = false
                        showDisableAllDialog = false
                        snackbarHostState.showSnackbar(
                            message = resources.getString(R.string.backup_encryption_disabled_snackbar),
                            duration = SnackbarDuration.Short,
                        )
                    } else {
                        disableAllBusy = false
                        disableAllError = resources.getString(R.string.backup_encryption_wrong_password)
                    }
                }
            },
        )
    }

    if (showChangePasswordDialog) {
        ChangeBackupPasswordDialog(
            localKeyMissing = changePasswordLocalKeyMissing,
            isBusy = changePasswordBusy,
            errorMessage = changePasswordError,
            onDismiss = {
                if (!changePasswordBusy) {
                    showChangePasswordDialog = false
                    changePasswordError = null
                }
            },
            onVerifyCurrentPassword = backupKeyStore::verifyCurrentPassword,
            onConfirmNewPassword = { newPassword ->
                changePasswordBusy = true
                changePasswordError = null
                scope.launch {
                    val result = backupKeyStore.setupAndVerify(newPassword.toCharArray())
                    changePasswordBusy = false
                    if (result.isSuccess) {
                        showChangePasswordDialog = false
                        snackbarHostState.showSnackbar(
                            message = resources.getString(R.string.backup_encryption_password_updated_snackbar),
                            duration = SnackbarDuration.Short,
                        )
                    } else {
                        changePasswordError = resources.getString(R.string.backup_encryption_setup_failed)
                    }
                }
            },
        )
    }
}
