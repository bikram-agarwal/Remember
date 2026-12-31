package dev.bikram.remember.widget

import dev.bikram.remember.data.ChecklistItemEntity
import dev.bikram.remember.data.NoteEntity
import dev.bikram.remember.data.NoteKind
import dev.bikram.remember.data.NoteWithItems
import dev.bikram.remember.data.SortDir
import dev.bikram.remember.data.SortKey
import dev.bikram.remember.data.ViewOptions
import dev.bikram.remember.data.Visibility
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale

class NotesWidgetTest {
    @Test
    fun widget_plain_text_strips_inline_markdown() {
        assertEquals("30 May IST", widgetPlainText("**30 May IST**"))
        assertEquals("May 2026 games were:...", widgetPlainText("**May 2026** games were:..."))
        assertEquals("Read docs", widgetPlainText("[Read docs](https://example.com)"))
        assertEquals("Due 11/24/2026", widgetPlainText("Due [11/24/2026](date:2026-11-24)"))
        assertEquals("code", widgetPlainText("`code`"))
    }

    @Test
    fun widget_plain_text_uses_first_non_blank_rendered_line() {
        assertEquals("Heading", widgetPlainText("\n## Heading\nBody"))
        assertEquals("Buy milk", widgetPlainText("- [ ] Buy milk"))
        assertEquals("Quoted", widgetPlainText("> Quoted"))
        assertEquals("Body", widgetPlainText("---\nBody"))
    }

    @Test
    fun quick_capture_copy_stays_full_when_header_fits() {
        val needsCondensedCopy =
            quickCaptureNeedsCondensedCopy(
                widgetWidthDp = 180f,
                density = 1f,
                fontScale = 1f,
                title = "Remember",
                trailingText = "Nothing due",
            ) { text, _ ->
                when (text) {
                    "Remember" -> 80f
                    "Nothing due" -> 50f
                    else -> 0f
                }
            }

        assertEquals(false, needsCondensedCopy)
    }

    @Test
    fun quick_capture_copy_condenses_only_when_header_would_wrap() {
        val needsCondensedCopy =
            quickCaptureNeedsCondensedCopy(
                widgetWidthDp = 180f,
                density = 1f,
                fontScale = 1f,
                title = "Remember",
                trailingText = "Nothing due",
            ) { text, _ ->
                when (text) {
                    "Remember" -> 90f
                    "Nothing due" -> 64f
                    else -> 0f
                }
            }

        assertEquals(true, needsCondensedCopy)
    }

    @Test
    fun selected_notes_widget_items_all_filters_active_uncompleted_notes() {
        val notes =
            listOf(
                createTestNote(id = 1L, title = "Active Note"),
                createTestNote(id = 2L, title = "Completed Note", completedAt = 500L),
                createTestNote(id = 3L, title = "Secret Note", visibility = Visibility.SECRET),
                createTestNote(id = 4L, title = "Another Active Note"),
            )

        val result =
            selectedNotesWidgetItems(
                notes = notes,
                config = SelectedNotesWidgetConfig(filterType = SelectedNotesFilterType.ALL),
                viewOptions = ViewOptions(),
            )

        assertEquals(listOf(1L, 4L), result.map { it.note.id })
    }

    @Test
    fun selected_notes_widget_items_starred_filters_only_starred_notes() {
        val notes =
            listOf(
                createTestNote(id = 1L, title = "Regular"),
                createTestNote(id = 2L, title = "Starred", starred = true),
                createTestNote(id = 3L, title = "Starred Tag", tags = listOf(dev.bikram.remember.data.RememberReservedTags.STARRED)),
                createTestNote(id = 4L, title = "Starred Completed", starred = true, completedAt = 500L),
            )

        val result =
            selectedNotesWidgetItems(
                notes = notes,
                config = SelectedNotesWidgetConfig(filterType = SelectedNotesFilterType.STARRED),
                viewOptions = ViewOptions(),
            )

        assertEquals(listOf(2L, 3L), result.map { it.note.id })
    }

    @Test
    fun selected_notes_widget_items_pinned_filters_only_pinned_notes() {
        val notes =
            listOf(
                createTestNote(id = 1L, title = "Regular"),
                createTestNote(id = 2L, title = "Pinned", pinned = true),
                createTestNote(id = 3L, title = "Pinned Completed", pinned = true, completedAt = 500L),
            )

        val result =
            selectedNotesWidgetItems(
                notes = notes,
                config = SelectedNotesWidgetConfig(filterType = SelectedNotesFilterType.PINNED),
                viewOptions = ViewOptions(),
            )

        assertEquals(listOf(2L), result.map { it.note.id })
    }

    @Test
    fun selected_notes_widget_items_tag_filters_matching_user_tags() {
        val notes =
            listOf(
                createTestNote(id = 1L, title = "Work item", tags = listOf("Work")),
                createTestNote(id = 2L, title = "Personal item", tags = listOf("Personal")),
                createTestNote(id = 3L, title = "Another work item", tags = listOf("work", "project")),
                createTestNote(id = 4L, title = "Completed work", tags = listOf("work"), completedAt = 500L),
            )

        val result =
            selectedNotesWidgetItems(
                notes = notes,
                config = SelectedNotesWidgetConfig(filterType = SelectedNotesFilterType.TAG, tag = "work"),
                viewOptions = ViewOptions(),
            )

        assertEquals(listOf(1L, 3L), result.map { it.note.id })
    }

    @Test
    fun selected_notes_widget_items_respects_alphabetical_sort() {
        val notes =
            listOf(
                createTestNote(id = 1L, title = "Zebra"),
                createTestNote(id = 2L, title = "Apple"),
                createTestNote(id = 3L, title = "Banana"),
            )

        val ascending =
            selectedNotesWidgetItems(
                notes = notes,
                config = SelectedNotesWidgetConfig(filterType = SelectedNotesFilterType.ALL),
                viewOptions = ViewOptions(sortKey = SortKey.ALPHABETICAL, sortDir = SortDir.ASC),
            )

        assertEquals(listOf(2L, 3L, 1L), ascending.map { it.note.id })
    }

    @Test
    fun note_widget_subline_shows_first_unchecked_list_item_by_sort_order() {
        val listNote =
            NoteWithItems(
                note =
                    NoteEntity(
                        id = 1L,
                        kind = NoteKind.LIST,
                        title = "Groceries",
                        body = "",
                        colorIndex = 0,
                        starred = false,
                        trashed = false,
                        createdAt = 1000L,
                        updatedAt = 1000L,
                        visibility = Visibility.DEFAULT,
                    ),
                items =
                    listOf(
                        ChecklistItemEntity(
                            id = 2L,
                            noteId = 1L,
                            text = "Second item",
                            checked = false,
                            sortOrder = 1.0,
                        ),
                        ChecklistItemEntity(
                            id = 1L,
                            noteId = 1L,
                            text = "First item",
                            checked = true,
                            sortOrder = 0.0,
                        ),
                        ChecklistItemEntity(
                            id = 3L,
                            noteId = 1L,
                            text = "Third item",
                            checked = false,
                            sortOrder = 2.0,
                        ),
                    ),
            )

        assertEquals("Second item", noteWidgetSubline(listNote))
    }

    @Test
    fun note_widget_subline_returns_empty_when_all_list_items_are_checked() {
        val listNote =
            NoteWithItems(
                note =
                    NoteEntity(
                        id = 1L,
                        kind = NoteKind.LIST,
                        title = "Groceries",
                        body = "",
                        colorIndex = 0,
                        starred = false,
                        trashed = false,
                        createdAt = 1000L,
                        updatedAt = 1000L,
                        visibility = Visibility.DEFAULT,
                    ),
                items =
                    listOf(
                        ChecklistItemEntity(
                            id = 1L,
                            noteId = 1L,
                            text = "First item",
                            checked = true,
                            sortOrder = 0.0,
                        ),
                        ChecklistItemEntity(
                            id = 2L,
                            noteId = 1L,
                            text = "Second item",
                            checked = true,
                            sortOrder = 1.0,
                        ),
                    ),
            )

        assertEquals("", noteWidgetSubline(listNote))
    }

    @Test
    fun single_note_widget_checklist_entries_moves_checked_items_to_bottom() {
        val items =
            listOf(
                ChecklistItemEntity(id = 1L, noteId = 10L, text = "Checked first", checked = true, sortOrder = 0.0),
                ChecklistItemEntity(id = 2L, noteId = 10L, text = "Unchecked first", checked = false, sortOrder = 1.0),
                ChecklistItemEntity(id = 3L, noteId = 10L, text = "Checked second", checked = true, sortOrder = 2.0),
                ChecklistItemEntity(id = 4L, noteId = 10L, text = "Unchecked second", checked = false, sortOrder = 3.0),
            )

        val entries = singleNoteWidgetChecklistEntries(items)

        assertEquals(
            listOf("row:2", "row:4", "header:2", "row:1", "row:3"),
            entries.map { entry ->
                when (entry) {
                    is SingleNoteChecklistEntry.Row -> "row:${entry.item.id}"
                    is SingleNoteChecklistEntry.GhostParent -> "ghost:${entry.parentId}"
                    is SingleNoteChecklistEntry.CheckedHeader -> "header:${entry.count}"
                }
            },
        )
    }

    @Test
    fun single_note_widget_checklist_entries_moves_checked_child_to_bottom_with_ghost_parent() {
        val items =
            listOf(
                ChecklistItemEntity(id = 1L, noteId = 10L, text = "Done parent", checked = true, sortOrder = 0.0),
                ChecklistItemEntity(id = 2L, noteId = 10L, text = "Done child", checked = true, sortOrder = 1.0, parentId = 1L, depth = 1),
                ChecklistItemEntity(id = 3L, noteId = 10L, text = "Active parent", checked = false, sortOrder = 2.0),
                ChecklistItemEntity(id = 4L, noteId = 10L, text = "Checked child", checked = true, sortOrder = 3.0, parentId = 3L, depth = 1),
                ChecklistItemEntity(id = 5L, noteId = 10L, text = "Unchecked child", checked = false, sortOrder = 4.0, parentId = 3L, depth = 1),
            )

        val entries = singleNoteWidgetChecklistEntries(items)

        assertEquals(
            listOf(
                "row:3",
                "row:5",
                "header:3",
                "row:1",
                "row:2",
                "ghost:3",
                "row:4",
            ),
            entries.map { entry ->
                when (entry) {
                    is SingleNoteChecklistEntry.Row -> "row:${entry.item.id}"
                    is SingleNoteChecklistEntry.GhostParent -> "ghost:${entry.parentId}"
                    is SingleNoteChecklistEntry.CheckedHeader -> "header:${entry.count}"
                }
            },
        )
    }

    @Test
    fun pending_checklist_toggle_overrides_preview_parent_and_child_cascade() {
        val items =
            listOf(
                ChecklistItemEntity(id = 1L, noteId = 10L, text = "Drinkables", checked = false, sortOrder = 0.0),
                ChecklistItemEntity(id = 2L, noteId = 10L, text = "Coffee", checked = false, sortOrder = 1.0, parentId = 1L, depth = 1),
                ChecklistItemEntity(id = 3L, noteId = 10L, text = "Milk", checked = true, sortOrder = 2.0, parentId = 1L, depth = 1),
            )

        val parentOverrides =
            computePendingChecklistToggleOverrides(
                items = items,
                existingOverrides = emptyMap(),
                targetItemId = 1L,
            )
        assertEquals(mapOf(1L to true, 2L to true), parentOverrides)

        val lastChildOverrides =
            computePendingChecklistToggleOverrides(
                items = items,
                existingOverrides = emptyMap(),
                targetItemId = 2L,
            )
        assertEquals(mapOf(1L to true, 2L to true), lastChildOverrides)
    }

    @Test
    fun single_note_widget_body_lines_parses_markdown_and_preserves_checkbox_indices() {
        val body =
            """
            # Weekend Plan
            - [ ] Buy **milk**
            - [x] Wash car
            > Remember bags
            ---
            Plain note line
            """.trimIndent()

        val lines = singleNoteWidgetBodyLines(body)

        assertEquals(
            listOf(
                SingleNoteBodyLine.Heading("Weekend Plan"),
                SingleNoteBodyLine.Checkbox(lineIndex = 1, text = "Buy milk", checked = false, indented = false),
                SingleNoteBodyLine.Checkbox(lineIndex = 2, text = "Wash car", checked = true, indented = false),
                SingleNoteBodyLine.Quote("Remember bags"),
                SingleNoteBodyLine.Divider,
                SingleNoteBodyLine.TextRow("Plain note line"),
            ),
            lines,
        )
    }

    @Test
    fun resolve_selected_note_reminder_display_uses_relative_labels_when_overdue_or_soon_and_dates_otherwise() {
        val zoneId = ZoneId.of("UTC")
        val nowMillis = ZonedDateTime.of(2026, 6, 15, 14, 0, 0, 0, zoneId).toInstant().toEpochMilli()

        assertEquals(
            SelectedNoteReminderDisplay.OverdueDays(5),
            resolveSelectedNoteReminderDisplay(
                reminderAt = ZonedDateTime.of(2026, 6, 10, 9, 0, 0, 0, zoneId).toInstant().toEpochMilli(),
                nowMillis = nowMillis,
                zoneId = zoneId,
                locale = Locale.US,
            ),
        )
        assertEquals(
            SelectedNoteReminderDisplay.OverdueToday,
            resolveSelectedNoteReminderDisplay(
                reminderAt = ZonedDateTime.of(2026, 6, 15, 9, 0, 0, 0, zoneId).toInstant().toEpochMilli(),
                nowMillis = nowMillis,
                zoneId = zoneId,
                locale = Locale.US,
            ),
        )
        assertEquals(
            SelectedNoteReminderDisplay.DueToday,
            resolveSelectedNoteReminderDisplay(
                reminderAt = ZonedDateTime.of(2026, 6, 15, 18, 0, 0, 0, zoneId).toInstant().toEpochMilli(),
                nowMillis = nowMillis,
                zoneId = zoneId,
                locale = Locale.US,
            ),
        )
        assertEquals(
            SelectedNoteReminderDisplay.Tomorrow,
            resolveSelectedNoteReminderDisplay(
                reminderAt = ZonedDateTime.of(2026, 6, 16, 18, 0, 0, 0, zoneId).toInstant().toEpochMilli(),
                nowMillis = nowMillis,
                zoneId = zoneId,
                locale = Locale.US,
            ),
        )
        assertEquals(
            SelectedNoteReminderDisplay.InDays(4),
            resolveSelectedNoteReminderDisplay(
                reminderAt = ZonedDateTime.of(2026, 6, 19, 9, 0, 0, 0, zoneId).toInstant().toEpochMilli(),
                nowMillis = nowMillis,
                zoneId = zoneId,
                locale = Locale.US,
            ),
        )
        assertEquals(
            SelectedNoteReminderDisplay.ShortDate("Jul 3"),
            resolveSelectedNoteReminderDisplay(
                reminderAt = ZonedDateTime.of(2026, 7, 3, 9, 0, 0, 0, zoneId).toInstant().toEpochMilli(),
                nowMillis = nowMillis,
                zoneId = zoneId,
                locale = Locale.US,
            ),
        )
        assertEquals(
            SelectedNoteReminderDisplay.ShortDate("Jan 12, 2027"),
            resolveSelectedNoteReminderDisplay(
                reminderAt = ZonedDateTime.of(2027, 1, 12, 9, 0, 0, 0, zoneId).toInstant().toEpochMilli(),
                nowMillis = nowMillis,
                zoneId = zoneId,
                locale = Locale.US,
            ),
        )
        assertEquals(true, SelectedNoteReminderDisplay.OverdueDays(1).isOverdue)
        assertEquals(true, SelectedNoteReminderDisplay.OverdueToday.isOverdue)
        assertEquals(false, SelectedNoteReminderDisplay.DueToday.isOverdue)
        assertEquals(false, SelectedNoteReminderDisplay.Tomorrow.isOverdue)
        assertEquals(false, SelectedNoteReminderDisplay.InDays(3).isOverdue)
        assertEquals(false, SelectedNoteReminderDisplay.ShortDate("Jul 3").isOverdue)
    }

    private fun createTestNote(
        id: Long,
        title: String = "Note $id",
        starred: Boolean = false,
        pinned: Boolean = false,
        completedAt: Long? = null,
        visibility: Visibility = Visibility.DEFAULT,
        tags: List<String> = emptyList(),
    ): NoteWithItems =
        NoteWithItems(
            note =
                NoteEntity(
                    id = id,
                    kind = NoteKind.NOTE,
                    title = title,
                    body = "",
                    colorIndex = 0,
                    starred = starred,
                    trashed = false,
                    createdAt = id * 1000L,
                    updatedAt = id * 1000L,
                    visibility = visibility,
                    tags = tags,
                    completedAt = completedAt,
                    pinnedAt = if (pinned) 1000L else null,
                ),
            items = emptyList(),
        )
}
