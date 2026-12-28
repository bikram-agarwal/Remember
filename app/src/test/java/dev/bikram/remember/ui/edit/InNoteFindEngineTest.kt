package dev.bikram.remember.ui.edit

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import dev.bikram.remember.domain.checklist.EditableItem
import dev.bikram.remember.ui.common.MarkdownStyler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InNoteFindEngineTest {
    @Test
    fun findMatchRangesFindsCaseInsensitiveNonOverlappingMatches() {
        val matches = findMatchRanges("Milk, milk, MILK, and oatmilk", "milk")
        assertEquals(
            listOf(
                TextMatchRange(0, 4),
                TextMatchRange(6, 10),
                TextMatchRange(12, 16),
                TextMatchRange(25, 29),
            ),
            matches,
        )
    }

    @Test
    fun findMatchRangesHandlesBlankQueryAndRepeatedPatterns() {
        assertTrue(findMatchRanges("hello world", "   ").isEmpty())
        assertEquals(
            listOf(TextMatchRange(0, 2), TextMatchRange(2, 4)),
            findMatchRanges("aaaaa", "aa"),
        )
    }

    @Test
    fun findMatchRangesFallsBackToWordTokensOnlyWhenEnabled() {
        val text = "Buy some oat milk tomorrow"
        assertTrue(findMatchRanges(text, "buy milk", fallbackToWordTokens = false).isEmpty())
        assertEquals(
            listOf(TextMatchRange(0, 3), TextMatchRange(13, 17)),
            findMatchRanges(text, "buy milk", fallbackToWordTokens = true),
        )
    }

    @Test
    fun findMatchRangesPrefersExactPhraseOverWordTokens() {
        val text = "buy milk before buying more milk"
        assertEquals(
            listOf(TextMatchRange(0, 8)),
            findMatchRanges(text, "buy milk", fallbackToWordTokens = true),
        )
    }

    @Test
    fun extractVisibleMarkdownSegmentsStripsHiddenSyntax() {
        val markdown = "Hello **world** and [click here](https://example.com/world)\n```\ncode world\n```"
        val segments = extractVisibleMarkdownSegments(markdown)
        assertEquals(2, segments.size)
        assertEquals("Hello world and click here", segments[0].text)
        assertEquals("code world", segments[1].text)
    }

    @Test
    fun findMatchesInNoteOrdersTitleBeforeBodySegments() {
        val segments = extractVisibleMarkdownSegments("First line with milk\nSecond line with MILK")
        val result =
            findMatchesInNote(
                title = "Milk run",
                bodySegments = segments,
                query = "milk",
                fallbackToWordTokens = false,
            )
        assertEquals(3, result.matches.size)
        assertEquals(false, result.usedWordTokenFallback)
        assertEquals(FindMatchTarget.Title, result.matches[0].target)
        assertEquals(FindMatchTarget.NoteBody(0), result.matches[1].target)
        assertTrue(result.matches[2].target is FindMatchTarget.NoteBody)
    }

    @Test
    fun findMatchesInNoteDisablesTokenFallbackNoteWideWhenExactPhraseExists() {
        val segments = extractVisibleMarkdownSegments("Practice essay and precis writing daily")
        val exactInTitle =
            findMatchesInNote(
                title = "rc, precis, essay sci jca",
                bodySegments = segments,
                query = "rc, precis, essay sci jca",
                fallbackToWordTokens = true,
            )
        assertEquals(1, exactInTitle.matches.size)
        assertEquals(false, exactInTitle.usedWordTokenFallback)

        val nonAdjacentOnly =
            findMatchesInNote(
                title = "Writing notes",
                bodySegments = segments,
                query = "essay daily",
                fallbackToWordTokens = true,
            )
        assertEquals(2, nonAdjacentOnly.matches.size)
        assertEquals(true, nonAdjacentOnly.usedWordTokenFallback)
    }

    @Test
    fun findMatchesInChecklistOrdersTitleThenItemTextThenDetails() {
        val items =
            listOf(
                EditableItem(localId = 1L, text = "Buy milk", details = "Whole milk only", checked = false, sortOrder = 0.0),
                EditableItem(localId = 2L, text = "Bread", details = "", checked = false, sortOrder = 1.0),
                EditableItem(localId = 3L, text = "Almond milk", details = "", checked = true, sortOrder = 2.0),
            )
        val result =
            findMatchesInChecklist(
                title = "Milk list",
                orderedItems = items,
                query = "milk",
                fallbackToWordTokens = false,
            )
        assertEquals(
            listOf(
                FindMatch(FindMatchTarget.Title, TextMatchRange(0, 4)),
                FindMatch(FindMatchTarget.ChecklistItemTitle(1L), TextMatchRange(4, 8)),
                FindMatch(FindMatchTarget.ChecklistItemDetails(1L), TextMatchRange(6, 10)),
                FindMatch(FindMatchTarget.ChecklistItemTitle(3L), TextMatchRange(7, 11)),
            ),
            result.matches,
        )
    }

    @Test
    fun navigationWrapsAroundCleanly() {
        assertEquals(-1, nextMatchIndex(0, 0))
        assertEquals(-1, previousMatchIndex(0, 0))
        assertEquals(1, nextMatchIndex(0, 3))
        assertEquals(0, nextMatchIndex(2, 3))
        assertEquals(2, previousMatchIndex(0, 3))
        assertEquals(1, previousMatchIndex(2, 3))
    }

    @Test
    fun projectLivePreviewMarkdownTextMatchesOutputTransformationOnMultiBlockNotes() {
        val markdown =
            """
            # Heading milk

            Paragraph with **bold milk** and [link](https://example.com/milk) on [12/27/2026](date:2026-12-27)

            - [ ] Buy milk
              continued milk line
            - [x] Checked milk
            - Bullet milk
            1. Numbered milk
            > Quote milk

            ---

            ```
            code milk

            second code milk
            ```
            """.trimIndent()
        val outputTransformation = MarkdownOutputTransformation(testMarkdownStyler(), initialSettledSource = markdown)
        val preview = outputTransformation.preview(markdown)
        val bufferText = StringBuilder(markdown)
        preview.edits.forEach { edit ->
            bufferText.replace(edit.start, edit.end, edit.text)
        }

        val projectedText = projectLivePreviewMarkdownText(markdown)
        assertEquals(preview.text.text, projectedText)
        assertEquals(bufferText.toString(), projectedText)

        val noteMatches =
            findMatchesInNote(
                title = "Milk",
                bodySegments = listOf(VisibleMarkdownSegment(0, projectedText)),
                query = "milk",
                fallbackToWordTokens = false,
            ).matches.filter { match -> match.target is FindMatchTarget.NoteBody }
        val renderedMatches = findMatchRanges(bufferText.toString(), "milk")
        assertEquals(renderedMatches.size, noteMatches.size)
        renderedMatches.forEachIndexed { index, expectedRange ->
            assertEquals(expectedRange, noteMatches[index].range)
            assertEquals(index, noteMatches[index].occurrenceInTarget)
        }
    }

    @Test
    fun projectLivePreviewMarkdownTextMatchesRawFallbackPastHighlightLimit() {
        val repeatedChunk = "Paragraph with **bold milk** and [link](https://example.com/milk)\n"
        val largeMarkdown = repeatedChunk.repeat((LIVE_PREVIEW_HIGHLIGHT_MAX_CHARS / repeatedChunk.length) + 2)
        assertTrue(largeMarkdown.length > LIVE_PREVIEW_HIGHLIGHT_MAX_CHARS)

        val outputTransformation = MarkdownOutputTransformation(testMarkdownStyler(), initialSettledSource = largeMarkdown)
        val projectedText = projectLivePreviewMarkdownText(largeMarkdown)

        assertEquals(largeMarkdown, projectedText)
        assertEquals(outputTransformation.preview(largeMarkdown).text.text, projectedText)
    }

    private fun testMarkdownStyler(): MarkdownStyler =
        MarkdownStyler(
            bodyStyle = TextStyle.Default,
            linkColor = Color.Blue,
            codeBackground = Color.LightGray,
            quoteColor = Color.Gray,
            quoteBarColor = Color.Blue,
            syntaxMarkerColor = Color.Gray,
            headingOneBaseStyle = TextStyle.Default,
            headingTwoBaseStyle = TextStyle.Default,
            headingThreeBaseStyle = TextStyle.Default,
        )
}
