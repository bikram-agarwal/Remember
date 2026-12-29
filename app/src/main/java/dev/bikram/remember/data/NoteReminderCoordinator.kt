package dev.bikram.remember.data

import androidx.room.withTransaction
import dev.bikram.remember.reminders.EARLY_DELIVERY_TOLERANCE_MILLIS
import dev.bikram.remember.reminders.EditedNoteNotificationAction
import dev.bikram.remember.reminders.ReminderScheduler
import dev.bikram.remember.reminders.latestDueReminderIndex
import dev.bikram.remember.reminders.needsCriticalRepeat
import dev.bikram.remember.reminders.resolveEditedNoteNotificationAction

/**
 * Everything a note's reminders need once the note itself is stored: resolving which reminder
 * slots a save should end up with, keeping the scheduler's alarms and notifications in step with
 * the stored rows, and the mark-done / mark-not-done transitions that advance or consume a
 * recurrence rule. Split out of [NoteRepository] so reminder rules live in one place rather than
 * being threaded through every write path.
 */
internal class NoteReminderCoordinator(
    private val noteDao: NoteDao,
    private val itemDao: ChecklistItemDao,
    private val scheduler: ReminderScheduler?,
    private val clock: () -> Long,
    private val database: RememberDatabase?,
) {
    fun resolveUpdatedReminders(
        existingNote: NoteEntity?,
        options: NoteOptions,
    ): List<NoteReminder> {
        if (options.reminders.isNotEmpty()) {
            return options.reminders.limitedToReminderSlots()
        }
        val optionPrimaryAt = options.reminderAt ?: return emptyList()
        val existingReminders = existingNote?.reminders?.limitedToReminderSlots() ?: emptyList()
        if (existingReminders.isNotEmpty()) {
            val soonest = existingReminders.minByOrNull { it.reminderAt }
            return existingReminders.map { reminder ->
                if (reminder == soonest) {
                    NoteReminder(optionPrimaryAt, options.recurrence)
                } else {
                    reminder
                }
            }
        }
        return listOf(NoteReminder(optionPrimaryAt, options.recurrence)).limitedToReminderSlots()
    }

    suspend fun syncReminderAfterEdit(
        id: Long,
        previousNote: NoteEntity?,
    ) {
        val schedulerNonNull = scheduler ?: return
        val row = noteDao.get(id) ?: return
        val note = row.note
        if (note.trashed || note.archived || note.completedAt != null) {
            schedulerNonNull.cancel(id)
            schedulerNonNull.cancelNotification(id)
            return
        }
        val now = clock()
        schedulerNonNull.scheduleFutureReminders(note, now)
        val hadDueReminderBefore =
            previousNote != null &&
                latestDueReminderIndex(previousNote, now + EARLY_DELIVERY_TOLERANCE_MILLIS) != null
        val hasDueReminderAfter = latestDueReminderIndex(note, now) != null
        when (
            resolveEditedNoteNotificationAction(
                hadDueReminderBefore = hadDueReminderBefore,
                hasDueReminderAfter = hasDueReminderAfter,
                isNotificationActive = schedulerNonNull.isNotificationActive(id),
                isManuallyPinned = schedulerNonNull.isManuallyPinned(id),
            )
        ) {
            EditedNoteNotificationAction.CANCEL -> schedulerNonNull.cancelNotification(id)
            EditedNoteNotificationAction.REFRESH_SILENTLY -> schedulerNonNull.refreshNotificationIfActive(note, row.items)
            EditedNoteNotificationAction.POST_DUE -> schedulerNonNull.scheduleOrShow(note, row.items)
            EditedNoteNotificationAction.NONE -> Unit
        }
    }

    suspend fun refreshNotificationVisibilityPreview(
        id: Long,
        visibility: Visibility,
    ) {
        val row = noteDao.get(id) ?: return
        scheduler?.refreshNotificationIfActive(row.note.copy(visibility = visibility), row.items)
    }

    suspend fun refreshActiveReminderNotifications() {
        val schedulerNonNull = scheduler ?: return
        val now = clock()
        val restoreMissingOverdue = schedulerNonNull.keepReminderNotificationsUntilDone()
        val reminders = noteDao.activeRemindersUntil(Long.MAX_VALUE)
        reminders.forEach { noteWithItems ->
            if (schedulerNonNull.isNotificationActive(noteWithItems.note.id)) {
                schedulerNonNull.refreshNotificationIfActive(noteWithItems.note, noteWithItems.items)
            } else if (restoreMissingOverdue) {
                schedulerNonNull.restoreMissingOverdueNotification(noteWithItems.note, noteWithItems.items, now)
            }
        }
    }

    suspend fun reconcileMissingOverdueReminderNotifications() {
        val schedulerNonNull = scheduler ?: return
        if (!schedulerNonNull.keepReminderNotificationsUntilDone()) return
        val now = clock()
        val dueReminders = noteDao.activeRemindersUntil(now - ReminderScheduler.OVERDUE_RESTORE_GRACE_MILLIS)
        dueReminders.forEach { noteWithItems ->
            schedulerNonNull.restoreMissingOverdueNotification(noteWithItems.note, noteWithItems.items, now)
        }
    }

    suspend fun refreshReminderSummaryNotification() {
        val schedulerNonNull = scheduler ?: return
        val now = clock()
        val reminders = reminderSummaryItems(now)
        schedulerNonNull.refreshSummaryNotification(reminders, now)
    }

    suspend fun reminderSummaryItems(now: Long): List<NoteWithItems> = noteDao.activeRemindersUntil(now + REMINDER_SUMMARY_WINDOW_MILLIS)

    suspend fun refreshCriticalReminderRepeat() {
        val schedulerNonNull = scheduler ?: return
        val now = clock()
        schedulerNonNull.reconcileCriticalRepeat(noteDao.activeRemindersUntil(now).map { row -> row.note }, now)
    }

    suspend fun criticalRepeatNotes(now: Long): List<NoteWithItems> = noteDao.activeRemindersUntil(now).filter { row -> needsCriticalRepeat(row.note, now) }

    /**
     * Consume the currently due recurring occurrence after the user marks it done. Merely
     * firing the notification must not call this: until completion, the card should keep
     * its past [NoteEntity.reminderAt] and remain in Overdue.
     */
    private suspend fun advanceRecurringReminderAfterCompletion(id: Long) {
        val note = noteDao.get(id)?.note ?: return
        val rule = note.recurrence?.sanitized() ?: return
        val current = note.reminderAt ?: return
        val consumedRule = rule.afterFire()
        val stoppedByCount =
            consumedRule.endKind == RecurrenceEndKind.AFTER_COUNT &&
                consumedRule.endCount != null &&
                consumedRule.endCount <= 0
        val nextTime = if (stoppedByCount) null else consumedRule.nextAfter(current)
        val nextRule = if (stoppedByCount || nextTime == null) null else consumedRule
        noteDao.update(
            note.copy(
                reminderAt = nextTime,
                recurrence = nextRule,
                updatedAt = clock(),
            ),
        )
        if (nextTime != null) {
            val noteWithItems = noteDao.get(id)
            if (noteWithItems != null) {
                scheduler?.scheduleOrShow(noteWithItems.note, noteWithItems.items)
            }
        }
    }

    /**
     * Mark a note done. Behavior depends on whether the note has a live recurrence rule:
     *
     * - **Recurring** (rule still has occurrences): roll [reminderAt] forward via
     *   [advanceRecurringReminderAfterCompletion] and leave [completedAt] null. The note stays active and
     *   reappears in Today / Upcoming for the next occurrence. This is what the user means
     *   by "I completed this fire of the reminder, but the task itself isn't done."
     * - **Recurring but exhausted** (rule's end condition is consumed): the next-fire
     *   computation returns null, the note has no future, so set [completedAt] = now and
     *   route the note into the Done bucket.
     * - **Non-recurring**: set [completedAt] = now and cancel any pending alarm.
     *
     * Returns the pre-completion [NoteCompletionSnapshot] when the row was written
     * (or null when the note id no longer exists). The snackbar Undo path uses this
     * snapshot to restore the original reminderAt + recurrence -- including for
     * recurring rows whose rule was advanced or consumed in place. Captured from the
     * single [noteDao.get] this method already does, so undo support is free of any
     * extra DB read.
     */
    suspend fun markCompleted(noteId: Long): NoteCompletionSnapshot? {
        val existingWithItems = noteDao.get(noteId) ?: return null
        val existing = existingWithItems.note
        val activeReminders = existing.getActiveReminders()
        val checkedItemsToUncheck =
            if (existing.kind == NoteKind.LIST && existing.uncheckAllOnDone) {
                existingWithItems.items.filter { item -> item.checked }
            } else {
                emptyList()
            }
        val snapshot =
            NoteCompletionSnapshot(
                reminderAt = existing.reminderAt,
                recurrence = existing.recurrence,
                reminders = existing.reminders,
                checkedItemIds = checkedItemsToUncheck.map { item -> item.id }.toSet(),
            )
        val updatedItems =
            if (checkedItemsToUncheck.isEmpty()) {
                existingWithItems.items
            } else {
                existingWithItems.items.map { item -> if (item.checked) item.copy(checked = false) else item }
            }

        if (activeReminders.isEmpty()) {
            val completedNote =
                existing.copy(
                    completedAt = clock(),
                    updatedAt = clock(),
                )
            persistNoteAndItemUpdates(completedNote, checkedItemsToUncheck, checked = false)
            scheduler?.cancel(noteId)
            scheduler?.cancelNotification(noteId)
            return snapshot
        }

        val soonest = activeReminders.minByOrNull { it.reminderAt } ?: return snapshot
        val updatedReminders =
            activeReminders.mapNotNull { reminder ->
                if (reminder == soonest) {
                    val rule = reminder.recurrence?.sanitized()
                    if (rule != null) {
                        val current = reminder.originalReminderAt ?: reminder.reminderAt
                        val consumedRule = rule.afterFire()
                        val stoppedByCount =
                            consumedRule.endKind == RecurrenceEndKind.AFTER_COUNT &&
                                consumedRule.endCount != null &&
                                consumedRule.endCount <= 0
                        val nextTime = if (stoppedByCount) null else consumedRule.nextAfter(current)
                        val nextRule = if (stoppedByCount || nextTime == null) null else consumedRule
                        if (nextTime != null) {
                            NoteReminder(reminderAt = nextTime, recurrence = nextRule)
                        } else {
                            null
                        }
                    } else {
                        null
                    }
                } else {
                    reminder
                }
            }

        val nextNote =
            if (updatedReminders.isEmpty()) {
                existing.copy(
                    reminders = emptyList(),
                    reminderAt = null,
                    recurrence = null,
                    completedAt = clock(),
                    updatedAt = clock(),
                )
            } else {
                existing
                    .copy(
                        reminders = updatedReminders,
                        updatedAt = clock(),
                    ).withSyncedPrimaryReminder()
            }

        persistNoteAndItemUpdates(nextNote, checkedItemsToUncheck, checked = false)
        scheduler?.cancelNotification(noteId)
        if (nextNote.completedAt != null) {
            scheduler?.cancel(noteId)
        } else {
            scheduler?.scheduleOrShow(nextNote, updatedItems)
        }
        return snapshot
    }

    suspend fun markIncomplete(
        noteId: Long,
        snapshot: NoteCompletionSnapshot?,
    ): Boolean {
        val existingWithItems = noteDao.get(noteId) ?: return false
        val existing = existingWithItems.note
        if (existing.completedAt == null && snapshot == null) return false
        val restoredNote = restoredIncompleteNote(existing, snapshot)
        val itemsToRecheck =
            if (snapshot != null && snapshot.checkedItemIds.isNotEmpty()) {
                existingWithItems.items.filter { item -> item.id in snapshot.checkedItemIds && !item.checked }
            } else {
                emptyList()
            }
        val restoredItems =
            if (itemsToRecheck.isEmpty()) {
                existingWithItems.items
            } else {
                val recheckIds = itemsToRecheck.map { item -> item.id }.toSet()
                existingWithItems.items.map { item -> if (item.id in recheckIds) item.copy(checked = true) else item }
            }
        persistNoteAndItemUpdates(restoredNote, itemsToRecheck, checked = true)
        scheduler?.scheduleOrShow(restoredNote, restoredItems)
        return true
    }

    suspend fun restoreCompletionStates(snapshots: Map<Long, NoteCompletionSnapshot>) {
        if (snapshots.isEmpty()) return
        val applyAll: suspend () -> Unit = {
            snapshots.forEach { (id, snapshot) ->
                val existingWithItems = noteDao.get(id) ?: return@forEach
                val existing = existingWithItems.note
                val restoredNote = restoredIncompleteNote(existing, snapshot)
                val itemsToRecheck =
                    if (snapshot.checkedItemIds.isNotEmpty()) {
                        existingWithItems.items.filter { item -> item.id in snapshot.checkedItemIds && !item.checked }
                    } else {
                        emptyList()
                    }
                val restoredItems =
                    if (itemsToRecheck.isEmpty()) {
                        existingWithItems.items
                    } else {
                        val recheckIds = itemsToRecheck.map { item -> item.id }.toSet()
                        existingWithItems.items.map { item -> if (item.id in recheckIds) item.copy(checked = true) else item }
                    }
                noteDao.update(restoredNote)
                itemsToRecheck.forEach { item -> itemDao.update(item.copy(checked = true)) }
                scheduler?.cancel(id)
                scheduler?.scheduleOrShow(restoredNote, restoredItems)
            }
        }
        if (database != null) database.withTransaction { applyAll() } else applyAll()
    }

    private suspend fun persistNoteAndItemUpdates(
        note: NoteEntity,
        itemsToUpdate: List<ChecklistItemEntity>,
        checked: Boolean,
    ) {
        val applyUpdates: suspend () -> Unit = {
            itemsToUpdate.forEach { item -> itemDao.update(item.copy(checked = checked)) }
            noteDao.update(note)
        }
        if (database != null && itemsToUpdate.isNotEmpty()) {
            database.withTransaction { applyUpdates() }
        } else {
            applyUpdates()
        }
    }

    private fun restoredIncompleteNote(
        existing: NoteEntity,
        snapshot: NoteCompletionSnapshot?,
    ): NoteEntity {
        val restoredNote =
            existing.copy(
                completedAt = null,
                reminderAt = snapshot?.reminderAt ?: existing.reminderAt,
                recurrence = snapshot?.recurrence?.sanitized() ?: existing.recurrence,
                reminders = snapshot?.reminders ?: existing.reminders,
                updatedAt = clock(),
            )
        return restoredNote.withSyncedPrimaryReminder()
    }

    private companion object {
        const val REMINDER_SUMMARY_WINDOW_MILLIS = 7L * 24L * 60L * 60L * 1_000L
    }
}
