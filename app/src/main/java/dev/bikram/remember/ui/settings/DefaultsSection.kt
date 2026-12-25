package dev.bikram.remember.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.bikram.remember.R
import dev.bikram.remember.data.DefaultNotePreferencesState
import dev.bikram.remember.data.DefaultNotePrefs
import dev.bikram.remember.data.Importance
import dev.bikram.remember.data.RecurrenceRule
import dev.bikram.remember.data.RecurrenceUnit
import dev.bikram.remember.data.labelRes
import dev.bikram.remember.domain.formatTimeOfDay
import dev.bikram.remember.ui.common.RememberMaterialRoundedSymbol
import dev.bikram.remember.ui.components.RememberDropdownMenuGroup
import dev.bikram.remember.ui.components.rememberDropdownMenuItemShapes
import dev.bikram.remember.ui.components.settings.GroupPosition
import dev.bikram.remember.ui.components.settings.GroupedListColumn
import dev.bikram.remember.ui.components.settings.GroupedListItem
import dev.bikram.remember.ui.edit.ReminderTimePickerDialog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import dev.bikram.remember.data.Visibility as NoteVisibility

/**
 * Defaults for newly created notes and lists.
 *
 * Remember-only domain section. FilePipe has no analogous "new item defaults" surface; do not
 * force-match a Defaults section into FilePipe settings.
 */
@Composable
internal fun DefaultsSection(
    defaultsState: DefaultNotePreferencesState,
    defaultNotePrefs: DefaultNotePrefs,
    scope: CoroutineScope,
) {
    var timePickerOpen by remember { mutableStateOf(false) }
    var visibilityExpanded by remember { mutableStateOf(false) }
    var importanceExpanded by remember { mutableStateOf(false) }

    GroupedListColumn {
        DefaultsDropdownRow(
            position = GroupPosition.FIRST,
            materialSymbolName = "visibility",
            title = stringResource(R.string.settings_defaults_visibility_title),
            subtitle = stringResource(R.string.settings_defaults_visibility_desc),
            selectedLabel = stringResource(defaultsState.defaultVisibility.labelRes()),
            expanded = visibilityExpanded,
            onExpandedChange = { expanded -> visibilityExpanded = expanded },
        ) {
            val visibilityOptions = NoteVisibility.entries
            val itemColors =
                MenuDefaults.selectableItemColors(
                    containerColor = Color.Transparent,
                    disabledContainerColor = Color.Transparent,
                )
            visibilityOptions.forEachIndexed { index, option ->
                SelectableDropdownMenuItem(
                    selected = defaultsState.defaultVisibility == option,
                    onClick = {
                        scope.launch { defaultNotePrefs.setDefaultVisibility(option) }
                        visibilityExpanded = false
                    },
                    text = {
                        Text(
                            text = stringResource(option.labelRes()),
                            maxLines = 1,
                            softWrap = false,
                        )
                    },
                    shapes = rememberDropdownMenuItemShapes(index = index, count = visibilityOptions.size),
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
        DefaultsDropdownRow(
            position = GroupPosition.MIDDLE,
            materialSymbolName = "priority_high",
            title = stringResource(R.string.settings_defaults_importance_title),
            subtitle = stringResource(R.string.settings_defaults_importance_desc),
            selectedLabel = stringResource(defaultsState.defaultImportance.labelRes()),
            expanded = importanceExpanded,
            onExpandedChange = { expanded -> importanceExpanded = expanded },
        ) {
            val importanceOptions = Importance.entries
            val itemColors =
                MenuDefaults.selectableItemColors(
                    containerColor = Color.Transparent,
                    disabledContainerColor = Color.Transparent,
                )
            importanceOptions.forEachIndexed { index, option ->
                SelectableDropdownMenuItem(
                    selected = defaultsState.defaultImportance == option,
                    onClick = {
                        scope.launch { defaultNotePrefs.setDefaultImportance(option) }
                        importanceExpanded = false
                    },
                    text = {
                        Text(
                            text = stringResource(option.labelRes()),
                            maxLines = 1,
                            softWrap = false,
                        )
                    },
                    shapes = rememberDropdownMenuItemShapes(index = index, count = importanceOptions.size),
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
        DefaultsReminderTimeRow(
            position = GroupPosition.MIDDLE,
            minutesOfDay = defaultsState.defaultReminderMinutesOfDay,
            onOpenPicker = { timePickerOpen = true },
        )
        DefaultsRecurrenceRow(
            position = GroupPosition.LAST,
            recurrence = defaultsState.defaultRecurrence,
            onSelect = { rule ->
                scope.launch { defaultNotePrefs.setDefaultRecurrence(rule) }
            },
        )
    }

    if (timePickerOpen) {
        val initialMinutes = defaultsState.defaultReminderMinutesOfDay
        ReminderTimePickerDialog(
            initialHour = DefaultNotePrefs.hourFromMinutesOfDay(initialMinutes),
            initialMinute = DefaultNotePrefs.minuteFromMinutesOfDay(initialMinutes),
            onDismiss = { timePickerOpen = false },
            onConfirm = { hour, minute ->
                timePickerOpen = false
                scope.launch {
                    defaultNotePrefs.setDefaultReminderMinutesOfDay(
                        DefaultNotePrefs.minutesOfDay(hour, minute),
                    )
                }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DefaultsDropdownRow(
    position: GroupPosition,
    materialSymbolName: String,
    title: String,
    subtitle: String,
    selectedLabel: String,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    GroupedListItem(
        position = position,
        onClick = { onExpandedChange(true) },
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .settingsRowPadding(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RememberMaterialRoundedSymbol(
                name = materialSymbolName,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                weight = FontWeight.Medium,
            )
            Spacer(Modifier.width(16.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            SettingsRowDropdownButton(
                label = selectedLabel,
                expanded = expanded,
                onExpandedChange = onExpandedChange,
            ) {
                RememberDropdownMenuGroup(shapes = MenuDefaults.groupShape(index = 0, count = 1)) {
                    content()
                }
            }
        }
    }
}

@Composable
private fun DefaultsReminderTimeRow(
    position: GroupPosition,
    minutesOfDay: Int,
    onOpenPicker: () -> Unit,
) {
    val context = LocalContext.current
    val summary =
        formatTimeOfDay(
            context,
            DefaultNotePrefs.hourFromMinutesOfDay(minutesOfDay),
            DefaultNotePrefs.minuteFromMinutesOfDay(minutesOfDay),
        )
    GroupedListItem(
        position = position,
        onClick = onOpenPicker,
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
                    stringResource(R.string.settings_defaults_reminder_time_title),
                    style = MaterialTheme.typography.bodyLarge,
                )
                Text(
                    stringResource(R.string.settings_defaults_reminder_time_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            SettingsRowTonalButton(onClick = onOpenPicker) {
                Text(summary, maxLines = 1, softWrap = false)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DefaultsRecurrenceRow(
    position: GroupPosition,
    recurrence: RecurrenceRule?,
    onSelect: (RecurrenceRule) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedPreset = DefaultRecurrencePreset.fromRule(recurrence)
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
                name = "event_repeat",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                weight = FontWeight.Medium,
            )
            Spacer(Modifier.width(16.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    stringResource(R.string.settings_defaults_recurrence_title),
                    style = MaterialTheme.typography.bodyLarge,
                )
                Text(
                    stringResource(R.string.settings_defaults_recurrence_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            SettingsRowDropdownButton(
                label = stringResource(selectedPreset.labelRes),
                expanded = expanded,
                onExpandedChange = { isOpen -> expanded = isOpen },
            ) {
                val presets = DefaultRecurrencePreset.entries
                val itemColors =
                    MenuDefaults.selectableItemColors(
                        containerColor = Color.Transparent,
                        disabledContainerColor = Color.Transparent,
                    )
                RememberDropdownMenuGroup(shapes = MenuDefaults.groupShape(index = 0, count = 1)) {
                    presets.forEachIndexed { index, preset ->
                        SelectableDropdownMenuItem(
                            selected = selectedPreset == preset,
                            onClick = {
                                onSelect(preset.toRule())
                                expanded = false
                            },
                            text = {
                                Text(
                                    text = stringResource(preset.labelRes),
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            },
                            shapes = rememberDropdownMenuItemShapes(index = index, count = presets.size),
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

/**
 * There is deliberately no "None" option: the default never switches repeat on, it only decides
 * which unit the repeat controls open on, so "no unit" would have nothing to mean.
 */
private enum class DefaultRecurrencePreset(
    val labelRes: Int,
) {
    DAILY(R.string.settings_defaults_recurrence_daily),
    WEEKLY(R.string.settings_defaults_recurrence_weekly),
    MONTHLY(R.string.settings_defaults_recurrence_monthly),
    YEARLY(R.string.settings_defaults_recurrence_yearly),
    ;

    fun toRule(): RecurrenceRule =
        when (this) {
            DAILY -> RecurrenceRule(unit = RecurrenceUnit.DAY, interval = 1)
            WEEKLY -> RecurrenceRule(unit = RecurrenceUnit.WEEK, interval = 1)
            MONTHLY -> RecurrenceRule(unit = RecurrenceUnit.MONTH, interval = 1)
            YEARLY -> RecurrenceRule(unit = RecurrenceUnit.YEAR, interval = 1)
        }

    companion object {
        fun fromRule(rule: RecurrenceRule?): DefaultRecurrencePreset =
            when (rule?.sanitized()?.unit) {
                RecurrenceUnit.WEEK -> WEEKLY
                RecurrenceUnit.MONTH -> MONTHLY
                RecurrenceUnit.YEAR -> YEARLY
                else -> DAILY
            }
    }
}
