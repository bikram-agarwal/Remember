package dev.bikram.remember.ui.settings

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.result.ActivityResultLauncher
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import dev.bikram.remember.BuildConfig
import dev.bikram.remember.R
import dev.bikram.remember.data.CriticalRingDuration
import dev.bikram.remember.data.QuickCapturePrefs
import dev.bikram.remember.data.QuickCaptureState
import dev.bikram.remember.data.ReminderPreferencesState
import dev.bikram.remember.data.ReminderPrefs
import dev.bikram.remember.data.SnoozeType
import dev.bikram.remember.notifications.fullScreenIntentSettingsIntent
import dev.bikram.remember.ui.common.RememberMaterialRoundedSymbol
import dev.bikram.remember.ui.components.RememberDropdownMenuGroup
import dev.bikram.remember.ui.components.rememberDropdownMenuItemShapes
import dev.bikram.remember.ui.components.settings.GroupPosition
import dev.bikram.remember.ui.components.settings.GroupedListColumn
import dev.bikram.remember.ui.components.settings.GroupedListItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Reminders / notifications section. Bundles five interlocking concerns:
 *   - System notification permission (POST_NOTIFICATIONS on Android 13+, app-settings
 *     intent on older releases or once granted).
 *   - Reliable-reminders capability: combined exact-alarm permission + battery-
 *     optimisation exemption when the platform offers them as one toggle, otherwise
 *     surfaced as two separate rows.
 *   - Restore notifications: re-posts dismissed reminder notifications until
 *     the note is marked done.
 *   - Preset type (Timing named times vs Duration lengths on the
 *     reminder sheet chips and the snooze sheet).
 *   - Reminder summary notification (the persistent multi-reminder summary).
 *   - Quick-capture persistent notification.
 *   - Critical alert style: how long each Critical alert rings, or a single High chime.
 *
 * Pulled out of [SettingsRoute] in audit 3.1.
 */
@Composable
internal fun RemindersSection(
    reminderState: ReminderPreferencesState,
    reminderPrefs: ReminderPrefs,
    quickCaptureState: QuickCaptureState,
    quickCapturePrefs: QuickCapturePrefs,
    notificationsGranted: Boolean,
    notificationPermissionLauncher: ActivityResultLauncher<String>,
    permissionLinked: Boolean,
    canScheduleExactAlarms: Boolean,
    canUseFullScreenIntent: Boolean,
    isIgnoringBatteryOptimizations: Boolean,
    scope: CoroutineScope,
    highlightItemKey: String? = null,
    highlightItemRequestId: Int = 0,
) {
    val context = LocalContext.current
    val keepUntilDoneHighlightActive =
        rememberSettingsItemHighlightActive(
            itemKey = "keep_until_done",
            highlightItemKey = highlightItemKey,
            highlightItemRequestId = highlightItemRequestId,
        )
    val keepUntilDoneHighlightAlpha = rememberSectionHighlightPulseAlpha(keepUntilDoneHighlightActive)
    val snoozeTypeHighlightActive =
        rememberSettingsItemHighlightActive(
            itemKey = "snooze_type",
            highlightItemKey = highlightItemKey,
            highlightItemRequestId = highlightItemRequestId,
        )
    val snoozeTypeHighlightAlpha = rememberSectionHighlightPulseAlpha(snoozeTypeHighlightActive)
    GroupedListColumn {
        GroupedListItem(
            position = GroupPosition.FIRST,
            onClick = {
                if (!notificationsGranted) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
                        context.startActivity(notificationsAppSettingsIntent(context))
                    }
                } else {
                    context.startActivity(notificationsAppSettingsIntent(context))
                }
            },
        ) {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .settingsRowPadding(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RememberMaterialRoundedSymbol(
                    name = "notifications",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    weight = FontWeight.Medium,
                )
                Spacer(Modifier.width(16.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        stringResource(R.string.settings_notifications),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Text(
                        stringResource(R.string.settings_notifications_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(16.dp))
                SettingsRowSwitch(
                    checked = notificationsGranted,
                    onCheckedChange = { wantEnabled ->
                        when {
                            wantEnabled &&
                                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.POST_NOTIFICATIONS,
                                ) != PackageManager.PERMISSION_GRANTED ->
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            wantEnabled && !NotificationManagerCompat.from(context).areNotificationsEnabled() ->
                                context.startActivity(notificationsAppSettingsIntent(context))
                            !wantEnabled ->
                                context.startActivity(notificationsAppSettingsIntent(context))
                            else -> { }
                        }
                    },
                    thumbContent =
                        if (notificationsGranted) {
                            {
                                RememberMaterialRoundedSymbol(
                                    name = "check",
                                    size = SwitchDefaults.IconSize,
                                    weight = FontWeight.Bold,
                                )
                            }
                        } else {
                            null
                        },
                )
            }
        }
        if (permissionLinked) {
            SettingsToggleRow(
                position = GroupPosition.MIDDLE,
                materialSymbolName = "timer",
                title = stringResource(R.string.settings_reliable_reminders),
                subtitle = stringResource(R.string.settings_reliable_reminders_desc),
                checked = canScheduleExactAlarms && isIgnoringBatteryOptimizations,
                onCheckedChange = { wantEnabled ->
                    val intent =
                        if (wantEnabled && !canScheduleExactAlarms) {
                            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                                data = "package:${context.packageName}".toUri()
                            }
                        } else if (wantEnabled && !isIgnoringBatteryOptimizations) {
                            batteryOptimizationIntent(context)
                        } else {
                            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                        }
                    context.startActivity(intent)
                },
            )
        } else {
            SettingsToggleRow(
                position = GroupPosition.MIDDLE,
                materialSymbolName = "timer",
                title = stringResource(R.string.settings_reliable_reminders),
                subtitle = stringResource(R.string.settings_reliable_reminders_exact_desc),
                checked = canScheduleExactAlarms,
                onCheckedChange = {
                    val intent =
                        Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                            data = "package:${context.packageName}".toUri()
                        }
                    context.startActivity(intent)
                },
            )
            SettingsToggleRow(
                position = GroupPosition.MIDDLE,
                materialSymbolName = "battery_full",
                title = stringResource(R.string.settings_run_in_background),
                subtitle = stringResource(R.string.settings_run_in_background_desc),
                checked = isIgnoringBatteryOptimizations,
                onCheckedChange = { wantEnabled ->
                    val intent =
                        if (wantEnabled && !isIgnoringBatteryOptimizations) {
                            batteryOptimizationIntent(context)
                        } else {
                            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                        }
                    context.startActivity(intent)
                },
            )
        }
        SettingsToggleRow(
            position = GroupPosition.MIDDLE,
            materialSymbolName = "notification_important",
            title = stringResource(R.string.settings_restore_notifications),
            subtitle = stringResource(R.string.settings_restore_notifications_desc),
            checked = reminderState.keepReminderNotificationsUntilDone,
            onCheckedChange = { enabled ->
                scope.launch {
                    reminderPrefs.setKeepReminderNotificationsUntilDone(enabled)
                }
            },
            modifier =
                Modifier
                    .zIndex(if (keepUntilDoneHighlightActive) 1f else 0f)
                    .pulsingSectionHighlightOutline(
                        active = keepUntilDoneHighlightActive,
                        outlineColor =
                            MaterialTheme.colorScheme.primary.copy(alpha = keepUntilDoneHighlightAlpha),
                        expandDp = 4.dp,
                        cornerRadiusDp = 12.dp,
                    ),
        )
        SettingsToggleRow(
            position = GroupPosition.MIDDLE,
            materialSymbolName = "format_list_bulleted",
            title = stringResource(R.string.settings_reminder_summary_notification),
            subtitle = stringResource(R.string.settings_reminder_summary_notification_desc),
            checked = reminderState.reminderSummaryNotificationEnabled,
            onCheckedChange = { enabled ->
                scope.launch {
                    reminderPrefs.setReminderSummaryNotificationEnabled(enabled)
                }
            },
        )
        SettingsToggleRow(
            position = GroupPosition.MIDDLE,
            materialSymbolName = "bolt",
            title = stringResource(R.string.settings_quick_capture_title),
            subtitle = stringResource(R.string.settings_quick_capture_subtitle),
            checked = quickCaptureState.enabled,
            onCheckedChange = { enabled ->
                scope.launch { quickCapturePrefs.setEnabled(enabled) }
            },
        )
        CriticalRingDurationRow(
            position = GroupPosition.MIDDLE,
            duration = reminderState.criticalRingDuration,
            onSelect = { selected ->
                scope.launch { reminderPrefs.setCriticalRingDuration(selected) }
            },
        )
        if (BuildConfig.FULL_SCREEN_CRITICAL_ALARM_ENABLED) {
            SettingsToggleRow(
                position = GroupPosition.MIDDLE,
                materialSymbolName = "notifications_active",
                title = stringResource(R.string.settings_critical_full_screen_alarm_title),
                subtitle =
                    stringResource(
                        if (canUseFullScreenIntent) {
                            R.string.settings_critical_full_screen_alarm_desc
                        } else {
                            R.string.settings_critical_full_screen_alarm_permission_desc
                        },
                    ),
                checked = reminderState.criticalFullScreenAlarmEnabled && canUseFullScreenIntent,
                onCheckedChange = { wantEnabled ->
                    scope.launch { reminderPrefs.setCriticalFullScreenAlarmEnabled(wantEnabled) }
                    if (wantEnabled && !canUseFullScreenIntent) {
                        context.startActivity(fullScreenIntentSettingsIntent(context))
                    }
                },
            )
        }
        SnoozeTypeRow(
            position = GroupPosition.LAST,
            snoozeType = reminderState.snoozeType,
            onSelect = { selected ->
                scope.launch { reminderPrefs.setSnoozeType(selected) }
            },
            modifier =
                Modifier
                    .zIndex(if (snoozeTypeHighlightActive) 1f else 0f)
                    .pulsingSectionHighlightOutline(
                        active = snoozeTypeHighlightActive,
                        outlineColor =
                            MaterialTheme.colorScheme.primary.copy(alpha = snoozeTypeHighlightAlpha),
                        expandDp = 4.dp,
                        cornerRadiusDp = 12.dp,
                    ),
        )
    }
}

/**
 * Item-level deep-link highlight for a single settings row.
 *
 * The request id is a monotonic counter owned by [SettingsRoute]; acknowledging it in
 * `rememberSaveable` state is what lets the same row be deep-linked twice in a row. Both halves of
 * that handshake must survive configuration change and back-stack removal together, otherwise the
 * second deep link raises a request id the acknowledger has already seen and nothing pulses.
 */
@Composable
private fun rememberSettingsItemHighlightActive(
    itemKey: String,
    highlightItemKey: String?,
    highlightItemRequestId: Int,
): Boolean {
    var highlighted by rememberSaveable { mutableStateOf(false) }
    var highlightExpiresAtMillis by rememberSaveable { mutableLongStateOf(0L) }
    var handledHighlightRequestId by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(highlightItemKey, highlightItemRequestId) {
        if (highlightItemKey == itemKey && highlightItemRequestId != handledHighlightRequestId) {
            handledHighlightRequestId = highlightItemRequestId
            highlighted = true
            highlightExpiresAtMillis =
                SystemClock.elapsedRealtime() + SETTINGS_SECTION_HIGHLIGHT_DURATION_MS
        } else if (highlightItemKey != itemKey) {
            highlighted = false
            highlightExpiresAtMillis = 0L
        }
    }
    LaunchedEffect(highlighted, highlightExpiresAtMillis) {
        if (!highlighted) return@LaunchedEffect
        val remainingHighlightMillis = highlightExpiresAtMillis - SystemClock.elapsedRealtime()
        if (remainingHighlightMillis > 0) delay(remainingHighlightMillis)
        highlighted = false
        highlightExpiresAtMillis = 0L
    }
    return highlighted && highlightExpiresAtMillis > SystemClock.elapsedRealtime()
}

@Composable
private fun SnoozeTypeRow(
    position: GroupPosition,
    snoozeType: SnoozeType,
    onSelect: (SnoozeType) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val selectedLabelRes =
        when (snoozeType) {
            SnoozeType.RELATIVE -> R.string.settings_preset_type_timing
            SnoozeType.ABSOLUTE -> R.string.settings_preset_type_duration
        }
    GroupedListItem(
        position = position,
        onClick = { expanded = true },
        modifier = modifier,
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .settingsRowPadding(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RememberMaterialRoundedSymbol(
                name = "acute",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                weight = FontWeight.Medium,
            )
            Spacer(Modifier.width(16.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(R.string.settings_preset_type_title),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    SettingsInfoDropdown(
                        tipText = stringResource(R.string.settings_preset_type_tooltip),
                        contentDescription = stringResource(R.string.settings_preset_type_info_cd),
                        bulletItems =
                            listOf(
                                stringResource(R.string.settings_preset_type_tooltip_timing),
                                stringResource(R.string.settings_preset_type_tooltip_duration),
                            ),
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            SettingsRowDropdownButton(
                label = stringResource(selectedLabelRes),
                expanded = expanded,
                onExpandedChange = { isOpen -> expanded = isOpen },
            ) {
                val snoozeTypes = SnoozeType.entries
                val itemColors =
                    MenuDefaults.selectableItemColors(
                        containerColor = Color.Transparent,
                        disabledContainerColor = Color.Transparent,
                    )
                RememberDropdownMenuGroup(shapes = MenuDefaults.groupShape(index = 0, count = 1)) {
                    snoozeTypes.forEachIndexed { index, option ->
                        val optionLabelRes =
                            when (option) {
                                SnoozeType.RELATIVE -> R.string.settings_preset_type_timing
                                SnoozeType.ABSOLUTE -> R.string.settings_preset_type_duration
                            }
                        SelectableDropdownMenuItem(
                            selected = option == snoozeType,
                            onClick = {
                                onSelect(option)
                                expanded = false
                            },
                            text = {
                                Text(
                                    text = stringResource(optionLabelRes),
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            },
                            shapes = rememberDropdownMenuItemShapes(index = index, count = snoozeTypes.size),
                            colors = itemColors,
                            leadingIcon = { Spacer(Modifier.size(20.dp)) },
                            selectedLeadingIcon = {
                                RememberMaterialRoundedSymbol(
                                    name = "check",
                                    size = 20.dp,
                                    weight = FontWeight.Medium,
                                )
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CriticalRingDurationRow(
    position: GroupPosition,
    duration: CriticalRingDuration,
    onSelect: (CriticalRingDuration) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    GroupedListItem(
        position = position,
        onClick = { expanded = true },
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .settingsRowPadding(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RememberMaterialRoundedSymbol(
                name = "alarm",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                weight = FontWeight.Medium,
            )
            Spacer(Modifier.width(16.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    stringResource(R.string.settings_critical_reminder_type_title),
                    style = MaterialTheme.typography.bodyLarge,
                )
                Text(
                    stringResource(R.string.settings_critical_reminder_type_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(8.dp))
            // The button shows the short label so it stays narrow next to the title and
            // subtitle; the menu spells each option out.
            SettingsRowDropdownButton(
                label = stringResource(duration.buttonLabelRes()),
                expanded = expanded,
                onExpandedChange = { isOpen -> expanded = isOpen },
            ) {
                val durations = CriticalRingDuration.entries
                val itemColors =
                    MenuDefaults.selectableItemColors(
                        containerColor = Color.Transparent,
                        disabledContainerColor = Color.Transparent,
                    )
                RememberDropdownMenuGroup(shapes = MenuDefaults.groupShape(index = 0, count = 1)) {
                    durations.forEachIndexed { index, option ->
                        SelectableDropdownMenuItem(
                            selected = option == duration,
                            onClick = {
                                onSelect(option)
                                expanded = false
                            },
                            text = {
                                Text(
                                    text = stringResource(option.menuLabelRes()),
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            },
                            shapes = rememberDropdownMenuItemShapes(index = index, count = durations.size),
                            colors = itemColors,
                            leadingIcon = { Spacer(Modifier.size(20.dp)) },
                            selectedLeadingIcon = {
                                RememberMaterialRoundedSymbol(
                                    name = "check",
                                    size = 20.dp,
                                    weight = FontWeight.Medium,
                                )
                            },
                        )
                    }
                }
            }
        }
    }
}

@StringRes
private fun CriticalRingDuration.buttonLabelRes(): Int =
    when (this) {
        CriticalRingDuration.NO_RING -> R.string.settings_critical_reminder_type_chime_short
        CriticalRingDuration.THIRTY_SECONDS -> R.string.settings_critical_reminder_type_30_seconds_short
        CriticalRingDuration.ONE_MINUTE -> R.string.settings_critical_reminder_type_1_minute_short
        CriticalRingDuration.TWO_MINUTES -> R.string.settings_critical_reminder_type_2_minutes_short
        CriticalRingDuration.FIVE_MINUTES -> R.string.settings_critical_reminder_type_5_minutes_short
    }

@StringRes
private fun CriticalRingDuration.menuLabelRes(): Int =
    when (this) {
        CriticalRingDuration.NO_RING -> R.string.settings_critical_reminder_type_chime
        CriticalRingDuration.THIRTY_SECONDS -> R.string.settings_critical_reminder_type_30_seconds
        CriticalRingDuration.ONE_MINUTE -> R.string.settings_critical_reminder_type_1_minute
        CriticalRingDuration.TWO_MINUTES -> R.string.settings_critical_reminder_type_2_minutes
        CriticalRingDuration.FIVE_MINUTES -> R.string.settings_critical_reminder_type_5_minutes
    }

/**
 * Builds the intent that opens the system "app notifications" settings page for this
 * package. Used for both the row click (when notifications are already on, taps go
 * directly to system settings) and the switch (when the user wants to disable, we
 * route through system settings rather than revoking silently).
 */
private fun notificationsAppSettingsIntent(context: Context): Intent =
    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    }

@SuppressLint("BatteryLife")
private fun batteryOptimizationIntent(context: Context): Intent =
    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
        data = "package:${context.packageName}".toUri()
    }
