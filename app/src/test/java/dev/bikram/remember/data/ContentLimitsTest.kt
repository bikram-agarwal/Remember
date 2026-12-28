package dev.bikram.remember.data

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import dev.bikram.remember.ui.components.toNoteCardUiModel
import dev.bikram.remember.ui.edit.MarkdownEditorState
import dev.bikram.remember.ui.edit.NoteMarkdownImportResult
import dev.bikram.remember.ui.edit.canConvertMarkdownNoteToChecklist
import dev.bikram.remember.ui.edit.markdownTitleFromFileName
import dev.bikram.remember.ui.edit.markdownToChecklistItems
import dev.bikram.remember.ui.edit.readMarkdownFromInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class ContentLimitsTest {
    @Test
    fun truncateToCharLimitAvoidsSplittingSurrogatePairs() {
        val emoji = "\uD83D\uDE80"
        val text = "ab$emoji"
        assertEquals("ab", truncateToCharLimit(text, 3))
        assertEquals(text, truncateToCharLimit(text, 4))
    }

    @Test
    fun clampTextEditWithinLimitTrimsInsertedSliceWhilePreservingExistingSuffix() {
        val previous = "hello world"
        val proposed = "hello 1234567890 world"
        val result =
            clampTextEditWithinLimit(
                previous = previous,
                proposed = proposed,
                maxChars = 15,
                proposedCursor = 16,
            )
        assertTrue(result.wasClamped)
        assertEquals("hello 1234world", result.text)
        assertEquals(15, result.text.length)
        assertEquals(10, result.cursorOffset)
    }

    @Test
    fun clampTextEditWithinLimitAllowsShorteningOversizedLegacyContentButBlocksGrowth() {
        val oversized = "a".repeat(25)
        val shortened = clampTextEditWithinLimit(previous = oversized, proposed = "a".repeat(22), maxChars = 10)
        assertFalse(shortened.wasClamped)
        assertEquals(22, shortened.text.length)

        val grown = clampTextEditWithinLimit(previous = oversized, proposed = "a".repeat(26), maxChars = 10)
        assertTrue(grown.wasClamped)
        assertEquals(oversized, grown.text)
    }

    @Test
    fun exceedsContentLimitRespectsLegacyOversizedExistingLength() {
        assertFalse(exceedsContentLimit(candidateLength = 10, maxChars = 10, existingLength = null))
        assertTrue(exceedsContentLimit(candidateLength = 11, maxChars = 10, existingLength = null))
        assertFalse(exceedsContentLimit(candidateLength = 15, maxChars = 10, existingLength = 20))
        assertTrue(exceedsContentLimit(candidateLength = 21, maxChars = 10, existingLength = 20))
    }

    @Test
    fun markdownEditorStateClampsEditsAtNoteBodyLimit() {
        val nearLimit = "x".repeat(ContentLimits.MAX_NOTE_BODY_CHARS - 5)
        val editorState = MarkdownEditorState(nearLimit)
        val attempted = nearLimit + "abcdefghij"
        editorState.update(TextFieldValue(attempted, TextRange(attempted.length)))
        assertEquals(ContentLimits.MAX_NOTE_BODY_CHARS, editorState.markdown.length)
        assertTrue(editorState.markdown.endsWith("abcde"))
    }

    @Test
    fun markdownImportAndChecklistParsingHonorContentLimits() {
        val oversizedMarkdown = "a".repeat(ContentLimits.MAX_NOTE_BODY_CHARS + 1)
        val importResult =
            readMarkdownFromInputStream(
                ByteArrayInputStream(oversizedMarkdown.toByteArray(Charsets.UTF_8)),
            )
        assertEquals(NoteMarkdownImportResult.TooLong, importResult)

        val longFileName = "${"t".repeat(ContentLimits.MAX_TITLE_CHARS + 50)}.md"
        assertEquals(ContentLimits.MAX_TITLE_CHARS, markdownTitleFromFileName(longFileName)?.length)

        val manyChecklistLines =
            (1..(ContentLimits.MAX_CHECKLIST_ITEMS + 20))
                .joinToString("\n") { index -> "- [ ] Item $index ${"z".repeat(ContentLimits.MAX_CHECKLIST_ITEM_TEXT_CHARS)}" }
        assertFalse(canConvertMarkdownNoteToChecklist(manyChecklistLines))
        val parsedItems = markdownToChecklistItems(manyChecklistLines)
        assertEquals(ContentLimits.MAX_CHECKLIST_ITEMS, parsedItems.size)
        assertTrue(parsedItems.all { item -> item.text.length <= ContentLimits.MAX_CHECKLIST_ITEM_TEXT_CHARS })
    }

    @Test
    fun noteCardUiModelBoundsLargeNoteBodyForCardPreviews() {
        val largeBody = "a".repeat(ContentLimits.MAX_NOTE_BODY_CHARS)
        val noteWithItems =
            NoteWithItems(
                note =
                    NoteEntity(
                        id = 1L,
                        kind = NoteKind.NOTE,
                        title = "Big note",
                        body = largeBody,
                        colorIndex = 0,
                        starred = false,
                        trashed = false,
                        createdAt = 1L,
                        updatedAt = 1L,
                    ),
                items = emptyList(),
            )
        val card = noteWithItems.toNoteCardUiModel()
        assertTrue(card.body.length <= 1_200)
        assertTrue(card.body.isNotEmpty())
    }
}
