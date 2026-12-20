package dev.bikram.remember.reminders

import dev.bikram.remember.data.ChecklistItemEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationContentFormattingTest {
    @Test
    fun note_markdown_preserves_multiline_structure_and_rich_spans() {
        val markdown =
            """
            # Groceries
            - [ ] Buy **milk**
            - [x] Pick up *bread*
            - Extra `oat` snack
            > Don't forget bags
            """.trimIndent()

        val formatted = formatNotificationRichText(markdown)

        assertEquals(
            "Groceries\n" +
                "$NOTIFICATION_CHECKBOX_UNCHECKED Buy milk\n" +
                "$NOTIFICATION_CHECKBOX_CHECKED Pick up bread\n" +
                "$NOTIFICATION_BULLET Extra oat snack\n" +
                "Don't forget bags",
            formatted.text,
        )

        val headingStart = 0
        val headingEnd = "Groceries".length
        assertTrue(
            formatted.spans.contains(
                NotificationTextSpan(headingStart, headingEnd, NotificationTextStyle.BOLD),
            ),
        )

        val milkStart = formatted.text.indexOf("milk")
        assertTrue(
            formatted.spans.contains(
                NotificationTextSpan(milkStart, milkStart + "milk".length, NotificationTextStyle.BOLD),
            ),
        )

        val checkedLineText = "Pick up bread"
        val checkedStart = formatted.text.indexOf(checkedLineText)
        assertTrue(
            formatted.spans.contains(
                NotificationTextSpan(checkedStart, checkedStart + checkedLineText.length, NotificationTextStyle.STRIKETHROUGH),
            ),
        )

        val breadStart = formatted.text.indexOf("bread")
        assertTrue(
            formatted.spans.contains(
                NotificationTextSpan(breadStart, breadStart + "bread".length, NotificationTextStyle.ITALIC),
            ),
        )

        val oatStart = formatted.text.indexOf("oat")
        assertTrue(
            formatted.spans.contains(
                NotificationTextSpan(oatStart, oatStart + "oat".length, NotificationTextStyle.MONOSPACE),
            ),
        )

        val quoteText = "Don't forget bags"
        val quoteStart = formatted.text.indexOf(quoteText)
        assertTrue(
            formatted.spans.contains(
                NotificationTextSpan(quoteStart, quoteStart + quoteText.length, NotificationTextStyle.ITALIC),
            ),
        )
    }

    @Test
    fun code_block_lines_are_monospace_without_stripping_markdown_symbols() {
        val markdown =
            """
            ```
            - **literal**
            ```
            """.trimIndent()

        val formatted = formatNotificationRichText(markdown)

        assertEquals("- **literal**", formatted.text)
        assertEquals(
            listOf(NotificationTextSpan(0, "- **literal**".length, NotificationTextStyle.MONOSPACE)),
            formatted.spans,
        )
    }

    @Test
    fun checklist_rows_filter_checked_and_preserve_parent_child_nesting() {
        val items =
            listOf(
                checklistItem(id = 1L, text = "Parent", sortOrder = 0, checked = false),
                checklistItem(id = 2L, text = "Child", sortOrder = 1, checked = false, parentId = 1L, depth = 1),
                checklistItem(id = 3L, text = "Done parent", sortOrder = 2, checked = true),
                checklistItem(id = 4L, text = "Orphan child", sortOrder = 3, checked = false, parentId = 3L, depth = 1),
                checklistItem(id = 5L, text = "   ", sortOrder = 4, checked = false),
            )

        val rows = extractNotificationChecklistRows(items)

        assertEquals(3, rows.size)
        assertEquals(NotificationChecklistRow(itemId = 1L, text = "Parent", isNested = false), rows[0])
        assertEquals(NotificationChecklistRow(itemId = 2L, text = "Child", isNested = true), rows[1])
        assertEquals(NotificationChecklistRow(itemId = 4L, text = "Orphan child", isNested = false), rows[2])
        assertFalse(rows[2].isNested)
    }

    @Test
    fun nested_markdown_checklists_and_bullets_preserve_indentation() {
        val markdown =
            """
            - [ ] Parent task
             - [ ] One-space child
              - [ ] Two-space child
                - [x] Grandchild done
              - Sub bullet
              1. Sub numbered
            """.trimIndent()

        val formatted = formatNotificationRichText(markdown)

        val expectedLines =
            listOf(
                "$NOTIFICATION_CHECKBOX_UNCHECKED Parent task",
                "$NOTIFICATION_CHECKBOX_UNCHECKED One-space child",
                "$NOTIFICATION_CHECKBOX_UNCHECKED Two-space child",
                "$NOTIFICATION_CHECKBOX_CHECKED Grandchild done",
                "$NOTIFICATION_BULLET Sub bullet",
                "1. Sub numbered",
            )
        assertEquals(expectedLines.joinToString("\n"), formatted.text)

        fun lineIndent(
            lineText: String,
            level: Int,
        ): NotificationLineIndent {
            val start = formatted.text.indexOf(lineText)
            return NotificationLineIndent(start = start, end = start + lineText.length, level = level)
        }

        assertEquals(
            listOf(
                lineIndent(expectedLines[1], level = 1),
                lineIndent(expectedLines[2], level = 1),
                lineIndent(expectedLines[3], level = 2),
                lineIndent(expectedLines[4], level = 1),
                lineIndent(expectedLines[5], level = 1),
            ),
            formatted.indents,
        )

        val grandchildStart = formatted.text.indexOf("Grandchild done")
        assertTrue(
            formatted.spans.contains(
                NotificationTextSpan(
                    grandchildStart,
                    grandchildStart + "Grandchild done".length,
                    NotificationTextStyle.STRIKETHROUGH,
                ),
            ),
        )
    }

    @Test
    fun recently_checked_items_stay_in_place_for_transition_feedback() {
        val items =
            listOf(
                checklistItem(id = 1L, text = "Parent", sortOrder = 0, checked = true),
                checklistItem(id = 2L, text = "Child", sortOrder = 1, checked = true, parentId = 1L, depth = 1),
                checklistItem(id = 3L, text = "Next", sortOrder = 2, checked = false),
            )

        val rows = extractNotificationChecklistRows(items, recentlyCheckedIds = setOf(1L, 2L))

        assertEquals(3, rows.size)
        assertEquals(NotificationChecklistRow(itemId = 1L, text = "Parent", isNested = false, isChecked = true), rows[0])
        assertEquals(NotificationChecklistRow(itemId = 2L, text = "Child", isNested = true, isChecked = true), rows[1])
        assertEquals(NotificationChecklistRow(itemId = 3L, text = "Next", isNested = false, isChecked = false), rows[2])
    }

    @Test
    fun checklist_toggle_request_codes_are_distinct_across_rows_and_existing_codes() {
        val noteId = 42L
        val rowCodes = (0 until 6).map { rowIndex -> ReminderScheduler.pendingRequestCodeForChecklistToggle(noteId, rowIndex) }

        assertEquals(6, rowCodes.toSet().size)
        assertNotEquals(ReminderScheduler.pendingRequestCodeForNote(noteId), rowCodes.first())
        assertNotEquals(ReminderScheduler.pendingRequestCodeForNoteAction(noteId, 0), rowCodes.first())
        assertNotEquals(ReminderScheduler.pendingRequestCodeForDismiss(noteId, 0), rowCodes.first())
    }

    private fun checklistItem(
        id: Long,
        text: String,
        sortOrder: Int,
        checked: Boolean,
        parentId: Long? = null,
        depth: Int = 0,
    ): ChecklistItemEntity =
        ChecklistItemEntity(
            id = id,
            noteId = 10L,
            text = text,
            checked = checked,
            sortOrder = sortOrder.toDouble(),
            parentId = parentId,
            depth = depth,
        )
}
