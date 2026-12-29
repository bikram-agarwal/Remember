package dev.bikram.remember.reminders

import dev.bikram.remember.data.ChecklistItemEntity
import dev.bikram.remember.data.Importance
import dev.bikram.remember.data.NoteEntity
import dev.bikram.remember.data.NoteKind
import dev.bikram.remember.data.NoteReminder
import dev.bikram.remember.data.NoteWithItems
import dev.bikram.remember.data.Visibility
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CriticalAlarmTest {
    private val nowMillis = 10_000_000L

    @Test
    fun fullScreenIntentRequiresCriticalAndAllGatesEnabled() {
        assertTrue(
            shouldUseFullScreenIntent(
                importance = Importance.CRITICAL,
                fullScreenFeatureEnabled = true,
                fullScreenPrefEnabled = true,
                canUseFullScreenIntent = true,
                triggerFullScreen = true,
                silent = false,
                onlyAlertOnce = false,
            ),
        )

        Importance.entries.filter { it != Importance.CRITICAL }.forEach { importance ->
            assertFalse(
                importance.name,
                shouldUseFullScreenIntent(
                    importance = importance,
                    fullScreenFeatureEnabled = true,
                    fullScreenPrefEnabled = true,
                    canUseFullScreenIntent = true,
                    triggerFullScreen = true,
                    silent = false,
                    onlyAlertOnce = false,
                ),
            )
        }
    }

    @Test
    fun fullScreenIntentBlockedWhenFlavorPrefPermissionOrAlertModeDisallowsIt() {
        assertFalse(
            shouldUseFullScreenIntent(
                importance = Importance.CRITICAL,
                fullScreenFeatureEnabled = false,
                fullScreenPrefEnabled = true,
                canUseFullScreenIntent = true,
                triggerFullScreen = true,
                silent = false,
                onlyAlertOnce = false,
            ),
        )
        assertFalse(
            shouldUseFullScreenIntent(
                importance = Importance.CRITICAL,
                fullScreenFeatureEnabled = true,
                fullScreenPrefEnabled = false,
                canUseFullScreenIntent = true,
                triggerFullScreen = true,
                silent = false,
                onlyAlertOnce = false,
            ),
        )
        assertFalse(
            shouldUseFullScreenIntent(
                importance = Importance.CRITICAL,
                fullScreenFeatureEnabled = true,
                fullScreenPrefEnabled = true,
                canUseFullScreenIntent = false,
                triggerFullScreen = true,
                silent = false,
                onlyAlertOnce = false,
            ),
        )
        assertFalse(
            shouldUseFullScreenIntent(
                importance = Importance.CRITICAL,
                fullScreenFeatureEnabled = true,
                fullScreenPrefEnabled = true,
                canUseFullScreenIntent = true,
                triggerFullScreen = false,
                silent = false,
                onlyAlertOnce = false,
            ),
        )
        assertFalse(
            shouldUseFullScreenIntent(
                importance = Importance.CRITICAL,
                fullScreenFeatureEnabled = true,
                fullScreenPrefEnabled = true,
                canUseFullScreenIntent = true,
                triggerFullScreen = true,
                silent = true,
                onlyAlertOnce = false,
            ),
        )
        assertFalse(
            shouldUseFullScreenIntent(
                importance = Importance.CRITICAL,
                fullScreenFeatureEnabled = true,
                fullScreenPrefEnabled = true,
                canUseFullScreenIntent = true,
                triggerFullScreen = true,
                silent = false,
                onlyAlertOnce = true,
            ),
        )
    }

    @Test
    fun selectsOverdueCriticalNotesAndPrioritizesTriggeredNote() {
        val olderOverdue = criticalNote(id = 1L, title = "Older", reminderAt = nowMillis - 60_000L)
        val newerOverdue = criticalNote(id = 2L, title = "Newer", reminderAt = nowMillis - 10_000L)
        val earlyDelivery = criticalNote(id = 3L, title = "Early", reminderAt = nowMillis + 1_000L)
        val futureCritical = criticalNote(id = 4L, title = "Future", reminderAt = nowMillis + 60_000L)
        val highOverdue =
            criticalNote(
                id = 5L,
                title = "High",
                reminderAt = nowMillis - 5_000L,
                importance = Importance.HIGH,
            )

        val selected =
            selectActiveCriticalAlarmNotes(
                activeNotes = listOf(olderOverdue, newerOverdue, earlyDelivery, futureCritical, highOverdue),
                nowMillis = nowMillis,
                triggeredNoteId = 1L,
            )

        assertEquals(listOf(1L, 3L, 2L), selected.map { row -> row.note.id })
    }

    @Test
    fun secretPrivateAndLockedNotesAreRedactedForLockScreen() {
        val secretNote =
            criticalNote(
                id = 1L,
                title = "Bank PIN",
                body = "1234",
                visibility = Visibility.SECRET,
                tags = listOf("finance"),
                pictureUri = "content://hero/secret",
            )
        val privateNote =
            criticalNote(
                id = 2L,
                title = "Doctor",
                body = "Private results",
                visibility = Visibility.PRIVATE,
                tags = listOf("health"),
                pictureUri = "content://hero/private",
            )
        val lockedNote =
            criticalNote(
                id = 3L,
                title = "Vault",
                body = "Top secret",
                locked = true,
                tags = listOf("personal"),
                pictureUri = "content://hero/locked",
            )

        val secretDisplay =
            buildCriticalAlarmDisplay(
                noteWithItems = secretNote,
                nowMillis = nowMillis,
                hiddenTitlePlaceholder = "Reminder",
                untitledPlaceholder = "Untitled",
                allItemsCheckedText = "All done",
            )
        assertEquals("Reminder", secretDisplay.title)
        assertTrue(secretDisplay.previewLines.isEmpty())
        assertTrue(secretDisplay.tags.isEmpty())
        assertEquals(null, secretDisplay.pictureUri)
        assertTrue(secretDisplay.isRedacted)

        val privateDisplay =
            buildCriticalAlarmDisplay(
                noteWithItems = privateNote,
                nowMillis = nowMillis,
                hiddenTitlePlaceholder = "Reminder",
                untitledPlaceholder = "Untitled",
                allItemsCheckedText = "All done",
            )
        assertEquals("Doctor", privateDisplay.title)
        assertTrue(privateDisplay.previewLines.isEmpty())
        assertTrue(privateDisplay.tags.isEmpty())
        assertEquals(null, privateDisplay.pictureUri)
        assertTrue(privateDisplay.isRedacted)

        val lockedDisplay =
            buildCriticalAlarmDisplay(
                noteWithItems = lockedNote,
                nowMillis = nowMillis,
                hiddenTitlePlaceholder = "Reminder",
                untitledPlaceholder = "Untitled",
                allItemsCheckedText = "All done",
            )
        assertEquals("Vault", lockedDisplay.title)
        assertTrue(lockedDisplay.previewLines.isEmpty())
        assertTrue(lockedDisplay.tags.isEmpty())
        assertEquals(null, lockedDisplay.pictureUri)
        assertTrue(lockedDisplay.isRedacted)
    }

    @Test
    fun unlockedDefaultNoteAndChecklistFormatPreviewLines() {
        val note =
            criticalNote(
                id = 1L,
                title = "Medication",
                body = "**Take 2 pills** with water\nCheck blood pressure",
            )
        val noteDisplay =
            buildCriticalAlarmDisplay(
                noteWithItems = note,
                nowMillis = nowMillis,
                hiddenTitlePlaceholder = "Reminder",
                untitledPlaceholder = "Untitled",
                allItemsCheckedText = "All done",
            )
        assertEquals("Medication", noteDisplay.title)
        assertFalse(noteDisplay.isRedacted)
        assertEquals(listOf("Take 2 pills with water", "Check blood pressure"), noteDisplay.previewLines)

        val checklist =
            NoteWithItems(
                note =
                    criticalNote(
                        id = 2L,
                        title = "Morning",
                        kind = NoteKind.LIST,
                    ).note,
                items =
                    listOf(
                        ChecklistItemEntity(id = 10L, noteId = 2L, text = "Done item", checked = true, sortOrder = 0.0),
                        ChecklistItemEntity(id = 11L, noteId = 2L, text = "Drinkables", checked = false, sortOrder = 1.0),
                        ChecklistItemEntity(
                            id = 12L,
                            noteId = 2L,
                            text = "Coffee",
                            checked = false,
                            sortOrder = 2.0,
                            parentId = 11L,
                        ),
                    ),
            )
        val checklistDisplay =
            buildCriticalAlarmDisplay(
                noteWithItems = checklist,
                nowMillis = nowMillis,
                hiddenTitlePlaceholder = "Reminder",
                untitledPlaceholder = "Untitled",
                allItemsCheckedText = "All done",
            )
        assertTrue(checklistDisplay.isChecklist)
        assertEquals(
            listOf(
                "$NOTIFICATION_CHECKBOX_UNCHECKED Drinkables",
                "${NOTIFICATION_CHILD_CHECKBOX_INDENT}Coffee",
            ),
            checklistDisplay.previewLines,
        )
    }

    @Test
    fun fullScreenIntentBurstDeduplicatesSimultaneousFiresAndAllowsLaterFires() {
        CriticalAlarmCoordinator.resetForTest()
        assertTrue(CriticalAlarmCoordinator.tryClaimFullScreenIntent(nowMillis = 10_000L))
        assertFalse(CriticalAlarmCoordinator.tryClaimFullScreenIntent(nowMillis = 10_050L))
        assertFalse(CriticalAlarmCoordinator.tryClaimFullScreenIntent(nowMillis = 11_999L))
        assertTrue(CriticalAlarmCoordinator.tryClaimFullScreenIntent(nowMillis = 12_000L))
        CriticalAlarmCoordinator.resetForTest()
    }

    private fun criticalNote(
        id: Long,
        title: String,
        body: String = "",
        reminderAt: Long = nowMillis - 1_000L,
        importance: Importance = Importance.CRITICAL,
        visibility: Visibility = Visibility.DEFAULT,
        locked: Boolean = false,
        kind: NoteKind = NoteKind.NOTE,
        tags: List<String> = emptyList(),
        pictureUri: String? = null,
    ): NoteWithItems =
        NoteWithItems(
            note =
                NoteEntity(
                    id = id,
                    kind = kind,
                    title = title,
                    body = body,
                    colorIndex = 0,
                    starred = false,
                    trashed = false,
                    createdAt = 0L,
                    updatedAt = 0L,
                    reminderAt = reminderAt,
                    importance = importance,
                    visibility = visibility,
                    pictureUri = pictureUri,
                    locked = locked,
                    tags = tags,
                    reminders = listOf(NoteReminder(reminderAt = reminderAt)),
                ),
            items = emptyList(),
        )
}
