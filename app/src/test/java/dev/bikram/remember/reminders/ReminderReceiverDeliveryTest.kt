package dev.bikram.remember.reminders

import dev.bikram.remember.data.NoteEntity
import dev.bikram.remember.data.NoteKind
import dev.bikram.remember.data.NoteReminder
import org.junit.Assert.assertEquals
import org.junit.Test

class ReminderReceiverDeliveryTest {
    @Test
    fun due_current_reminder_is_deliverable() {
        val note = note(reminderAt = 10_000L)

        assertEquals(
            ReminderDeliveryDecision.DELIVER,
            evaluateReminderDelivery(note, reminderIndex = 0, now = 11_000L, scheduledAt = 10_000L),
        )
    }

    @Test
    fun slightly_early_alarm_within_tolerance_is_deliverable() {
        val note = note(reminderAt = 10_000L)

        // Matches Android AlarmManager delivering exact RTC_WAKEUP alarms ~263ms early.
        assertEquals(
            ReminderDeliveryDecision.DELIVER,
            evaluateReminderDelivery(note, reminderIndex = 0, now = 9_737L, scheduledAt = 10_000L),
        )
        assertEquals(
            ReminderDeliveryDecision.DELIVER,
            evaluateReminderDelivery(note, reminderIndex = 0, now = 10_000L - EARLY_DELIVERY_TOLERANCE_MILLIS, scheduledAt = null),
        )
    }

    @Test
    fun matching_alarm_far_in_future_is_rescheduled_instead_of_dropped() {
        val note = note(reminderAt = 120_000L)

        assertEquals(
            ReminderDeliveryDecision.RESCHEDULE,
            evaluateReminderDelivery(note, reminderIndex = 0, now = 60_000L, scheduledAt = 120_000L),
        )
    }

    @Test
    fun rescheduled_reminder_rejects_stale_alarm_even_within_tolerance() {
        val note = note(reminderAt = 11_000L)

        assertEquals(
            ReminderDeliveryDecision.SKIP,
            evaluateReminderDelivery(note, reminderIndex = 0, now = 10_000L, scheduledAt = 10_000L),
        )
    }

    @Test
    fun future_rescheduled_reminder_without_scheduled_extra_rejects_stale_alarm() {
        val note = note(reminderAt = 60_000L)

        assertEquals(
            ReminderDeliveryDecision.SKIP,
            evaluateReminderDelivery(note, reminderIndex = 0, now = 2_000L, scheduledAt = null),
        )
    }

    @Test
    fun cleared_archived_and_completed_reminders_are_not_deliverable() {
        val clearedNote = note(reminderAt = null)
        val archivedNote = note(reminderAt = 1_000L).copy(archived = true)
        val completedNote = note(reminderAt = 1_000L).copy(completedAt = 1_500L)

        assertEquals(
            ReminderDeliveryDecision.SKIP,
            evaluateReminderDelivery(clearedNote, reminderIndex = 0, now = 2_000L),
        )
        assertEquals(
            ReminderDeliveryDecision.SKIP,
            evaluateReminderDelivery(archivedNote, reminderIndex = 0, now = 2_000L, scheduledAt = 1_000L),
        )
        assertEquals(
            ReminderDeliveryDecision.SKIP,
            evaluateReminderDelivery(completedNote, reminderIndex = 0, now = 2_000L, scheduledAt = 1_000L),
        )
    }

    private fun note(reminderAt: Long?): NoteEntity =
        NoteEntity(
            id = 1L,
            kind = NoteKind.NOTE,
            title = "Reminder",
            body = "",
            colorIndex = 0,
            starred = false,
            trashed = false,
            createdAt = 0L,
            updatedAt = 0L,
            reminderAt = reminderAt,
            reminders = reminderAt?.let { time -> listOf(NoteReminder(reminderAt = time)) } ?: emptyList(),
        )
}
