package dev.bikram.remember.quickcapture

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.bikram.remember.R
import dev.bikram.remember.data.Importance
import dev.bikram.remember.data.NoteReminder
import dev.bikram.remember.data.labelRes
import dev.bikram.remember.domain.formatTimeOfDay
import dev.bikram.remember.ui.common.RememberMaterialRoundedSymbol
import dev.bikram.remember.ui.components.RememberDropdownMenuPopup
import dev.bikram.remember.ui.components.RememberFilterChip
import dev.bikram.remember.ui.components.RememberSlidingSelectableDropdownMenuGroup
import dev.bikram.remember.ui.feedback.appClickable
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun QuickCaptureMetadataRow(
    context: Context,
    reminders: List<NoteReminder>,
    tags: List<String>,
    importance: Importance,
    importanceMenuExpanded: Boolean,
    onOpenReminderPicker: () -> Unit,
    onClearReminders: () -> Unit,
    onOpenTagPicker: () -> Unit,
    onImportanceMenuExpandedChange: (Boolean) -> Unit,
    onImportanceChange: (Importance) -> Unit,
) {
    val hasReminders = reminders.isNotEmpty()
    val clearReminderCd = stringResource(R.string.share_capture_clear_reminder_cd)
    val reminderLabel =
        if (hasReminders) {
            remember(reminders, context) { formatReminderChipSummary(context, reminders) }
        } else {
            stringResource(R.string.options_reminder)
        }

    val tagLabel =
        when (tags.size) {
            0 -> stringResource(R.string.options_tags)
            1 -> stringResource(R.string.filter_dropdown_tags_one, tags.first())
            else -> stringResource(R.string.filter_dropdown_tags_count, tags.size)
        }

    val nonDefaultImportance = importance != Importance.DEFAULT
    val importanceLabel = stringResource(importance.labelRes())

    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        RememberFilterChip(
            selected = hasReminders,
            onClick = onOpenReminderPicker,
            leadingIcon = {
                RememberMaterialRoundedSymbol(
                    name = "alarm",
                    size = 18.dp,
                    weight = FontWeight.Medium,
                )
            },
            trailingIcon =
                if (hasReminders) {
                    {
                        Box(
                            modifier =
                                Modifier
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .semantics { contentDescription = clearReminderCd }
                                    .appClickable(onClick = onClearReminders),
                            contentAlignment = Alignment.Center,
                        ) {
                            RememberMaterialRoundedSymbol(
                                name = "close",
                                size = 15.dp,
                                weight = FontWeight.Medium,
                            )
                        }
                    }
                } else {
                    null
                },
            label = { Text(reminderLabel) },
        )

        RememberFilterChip(
            selected = tags.isNotEmpty(),
            onClick = onOpenTagPicker,
            leadingIcon = {
                RememberMaterialRoundedSymbol(
                    name = "label",
                    size = 18.dp,
                    weight = FontWeight.Medium,
                )
            },
            label = { Text(tagLabel) },
        )

        Box {
            RememberFilterChip(
                selected = nonDefaultImportance,
                onClick = { onImportanceMenuExpandedChange(true) },
                leadingIcon = {
                    RememberMaterialRoundedSymbol(
                        name = "flag",
                        size = 18.dp,
                        weight = FontWeight.Medium,
                    )
                },
                trailingIcon = {
                    RememberMaterialRoundedSymbol(
                        name = "arrow_drop_down",
                        size = 18.dp,
                        weight = FontWeight.Medium,
                    )
                },
                label = { Text(importanceLabel) },
            )

            RememberDropdownMenuPopup(
                expanded = importanceMenuExpanded,
                onDismissRequest = { onImportanceMenuExpandedChange(false) },
            ) {
                val levelOptions =
                    Importance.entries.map { level ->
                        level to stringResource(level.labelRes())
                    }
                RememberSlidingSelectableDropdownMenuGroup(
                    options = levelOptions,
                    selectedValue = importance,
                    onSelect = { level ->
                        onImportanceChange(level)
                        onImportanceMenuExpandedChange(false)
                    },
                )
            }
        }
    }
}

internal fun formatReminderChipSummary(
    context: Context,
    reminders: List<NoteReminder>,
): String {
    val soonest = reminders.minByOrNull { reminder -> reminder.reminderAt } ?: return ""
    val zone = ZoneId.systemDefault()
    val target = ZonedDateTime.ofInstant(Instant.ofEpochMilli(soonest.reminderAt), zone)
    val today = ZonedDateTime.now(zone).toLocalDate()
    val timeText = formatTimeOfDay(context, soonest.reminderAt)
    val baseSummary =
        when (target.toLocalDate()) {
            today -> timeText
            else -> {
                val dayText = DateTimeFormatter.ofPattern("MMM d", Locale.getDefault()).format(target)
                "$dayText, $timeText"
            }
        }
    return if (reminders.size > 1) "$baseSummary (+${reminders.size - 1})" else baseSummary
}
