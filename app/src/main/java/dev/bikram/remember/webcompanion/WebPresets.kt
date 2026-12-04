package dev.bikram.remember.webcompanion

import android.content.Context
import dev.bikram.remember.data.SnoozeType
import dev.bikram.remember.reminders.SnoozePreset
import dev.bikram.remember.reminders.computeReminderDurationPresets
import dev.bikram.remember.reminders.computeSnoozePresets
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/**
 * The phone's quick times, for the browser's snooze menu and reminder picker. The phone has one "Preset type" setting
 * for both: [TYPE_TIMING] offers named times ("Soon", "Tomorrow morning", ...) and [TYPE_DURATION] lengths of time
 * ("30 mins", "6 hours", ...). The phone works them out, because they adapt to the time of day and to its own rules; the
 * page only draws what it is given, each as the moment it stands for.
 */
@Serializable
data class WebPresetsDto(
    /** [TYPE_TIMING] or [TYPE_DURATION]. */
    val type: String,
    val presets: List<WebPresetDto>,
) {
    companion object {
        const val TYPE_TIMING = "TIMING"
        const val TYPE_DURATION = "DURATION"
    }
}

@Serializable
data class WebPresetDto(
    val title: String,
    /** "in ~15 min", "tonight", or blank. */
    val subtitle: String,
    /** The moment this preset means right now, in epoch milliseconds. */
    val at: Long,
    /** The phone's icon for it (a Material Symbols name). */
    val icon: String,
    /** The phone draws a rule above this one (it starts the "tomorrow" group). */
    val dividerBefore: Boolean = false,
)

/** The presets the phone would offer at [nowMillis], for its current [type] setting. */
internal fun buildWebPresets(
    context: Context,
    type: SnoozeType,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
): WebPresetsDto {
    val now = ZonedDateTime.ofInstant(Instant.ofEpochMilli(nowMillis), zone)
    // The phone formats each preset's clock time for its own screen; the page formats times itself, so this one is unused.
    val unusedFormatter = DateTimeFormatter.ISO_LOCAL_TIME
    val duration = type == SnoozeType.ABSOLUTE
    val presets: List<SnoozePreset> =
        if (duration) {
            computeReminderDurationPresets(context, now, unusedFormatter)
        } else {
            computeSnoozePresets(context, now, unusedFormatter)
        }
    return WebPresetsDto(
        type = if (duration) WebPresetsDto.TYPE_DURATION else WebPresetsDto.TYPE_TIMING,
        presets =
            presets.map { preset ->
                WebPresetDto(
                    title = preset.title,
                    subtitle = preset.subtitle,
                    at = preset.targetMillis,
                    icon = preset.symbolName,
                    dividerBefore = preset.dividerBefore,
                )
            },
    )
}
