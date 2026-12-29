package dev.bikram.remember.reminders

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ReminderSchedulerTest {
    @Test
    fun reminder_alarm_request_codes_are_unique_per_reminder_index() {
        val noteId = 42L
        val legacyNoteId = ReminderScheduler.pendingRequestCodeForNote(noteId)
        val reminderIds =
            (0 until ReminderScheduler.MAX_REMINDERS_PER_NOTE)
                .map { reminderIndex -> ReminderScheduler.pendingRequestCodeForNoteReminder(noteId, reminderIndex) }

        assertEquals(reminderIds.size, reminderIds.toSet().size)
        assertFalse(legacyNoteId in reminderIds)
    }

    @Test
    fun dismiss_request_codes_are_unique_per_reminder_index() {
        val noteId = 42L
        val dismissIds =
            (0 until ReminderScheduler.MAX_REMINDERS_PER_NOTE)
                .map { reminderIndex -> ReminderScheduler.pendingRequestCodeForDismiss(noteId, reminderIndex) }

        assertEquals(dismissIds.size, dismissIds.toSet().size)
    }

    @Test
    fun moving_or_clearing_due_reminder_cancels_stale_notification() {
        assertEquals(
            EditedNoteNotificationAction.CANCEL,
            resolveEditedNoteNotificationAction(
                hadDueReminderBefore = true,
                hasDueReminderAfter = false,
                isNotificationActive = true,
                isManuallyPinned = false,
            ),
        )
    }

    @Test
    fun manually_pinned_or_manual_notify_notification_refreshes_silently() {
        assertEquals(
            EditedNoteNotificationAction.REFRESH_SILENTLY,
            resolveEditedNoteNotificationAction(
                hadDueReminderBefore = true,
                hasDueReminderAfter = false,
                isNotificationActive = true,
                isManuallyPinned = true,
            ),
        )
        assertEquals(
            EditedNoteNotificationAction.REFRESH_SILENTLY,
            resolveEditedNoteNotificationAction(
                hadDueReminderBefore = false,
                hasDueReminderAfter = false,
                isNotificationActive = true,
                isManuallyPinned = false,
            ),
        )
    }

    @Test
    fun editing_still_overdue_note_refreshes_silently_without_reposting_if_already_dismissed() {
        assertEquals(
            EditedNoteNotificationAction.REFRESH_SILENTLY,
            resolveEditedNoteNotificationAction(
                hadDueReminderBefore = true,
                hasDueReminderAfter = true,
                isNotificationActive = true,
                isManuallyPinned = false,
            ),
        )
        assertEquals(
            EditedNoteNotificationAction.NONE,
            resolveEditedNoteNotificationAction(
                hadDueReminderBefore = true,
                hasDueReminderAfter = true,
                isNotificationActive = false,
                isManuallyPinned = false,
            ),
        )
    }

    @Test
    fun newly_due_reminder_on_save_posts_notification() {
        assertEquals(
            EditedNoteNotificationAction.POST_DUE,
            resolveEditedNoteNotificationAction(
                hadDueReminderBefore = false,
                hasDueReminderAfter = true,
                isNotificationActive = false,
                isManuallyPinned = false,
            ),
        )
    }
}
