package dev.bikram.remember.ui.edit

import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import dev.bikram.remember.domain.checklist.EditableItem
import dev.bikram.remember.ui.common.MarkdownBlockKind
import dev.bikram.remember.ui.common.MarkdownInlineProjection
import dev.bikram.remember.ui.common.parseMarkdownLines

internal enum class SearchBarMode {
    NONE,
    GLOBAL_SEARCH,
    IN_NOTE,
}

@Immutable
internal data class SearchHighlightColors(
    val matchBackground: Color,
    val matchContent: Color,
    val activeBackground: Color,
    val activeContent: Color,
)

private val SEARCH_HIGHLIGHT_ACTIVE_DARK = Color(0xFFFF9800)
private val SEARCH_HIGHLIGHT_ACTIVE_LIGHT = Color(0xFFFFB300)
private val SEARCH_HIGHLIGHT_ACTIVE_CONTENT = Color(0xFF1A1A1A)
private val SEARCH_HIGHLIGHT_PASSIVE_DARK = Color(0xFFFFD54F).copy(alpha = 0.42f)
private val SEARCH_HIGHLIGHT_PASSIVE_LIGHT = Color(0xFFFFF176).copy(alpha = 0.55f)

@Composable
internal fun rememberSearchHighlightColors(): SearchHighlightColors {
    val scheme = MaterialTheme.colorScheme
    return remember(scheme) {
        val isDark = scheme.surface.luminance() < 0.5f
        SearchHighlightColors(
            matchBackground = if (isDark) SEARCH_HIGHLIGHT_PASSIVE_DARK else SEARCH_HIGHLIGHT_PASSIVE_LIGHT,
            matchContent = scheme.onSurface,
            activeBackground = if (isDark) SEARCH_HIGHLIGHT_ACTIVE_DARK else SEARCH_HIGHLIGHT_ACTIVE_LIGHT,
            activeContent = SEARCH_HIGHLIGHT_ACTIVE_CONTENT,
        )
    }
}

@Immutable
internal data class TextMatchRange(
    val start: Int,
    val end: Int,
)

@Immutable
internal sealed interface SearchMatchTarget {
    data object Title : SearchMatchTarget

    data class NoteBody(
        val segmentOffset: Int = 0,
    ) : SearchMatchTarget

    data class ChecklistItemTitle(
        val itemLocalId: Long,
    ) : SearchMatchTarget

    data class ChecklistItemDetails(
        val itemLocalId: Long,
    ) : SearchMatchTarget
}

@Immutable
internal data class SearchMatch(
    val target: SearchMatchTarget,
    val range: TextMatchRange,
    val occurrenceInTarget: Int = 0,
)

@Immutable
internal data class SearchMatchResult(
    val matches: List<SearchMatch>,
    val usedWordTokenFallback: Boolean,
)

@Immutable
internal data class VisibleMarkdownSegment(
    val sourceOffset: Int,
    val text: String,
)

@Immutable
internal data class TextSearchHighlight(
    val query: String,
    val fallbackToWordTokens: Boolean,
    val activeMatch: SearchMatch?,
    val colors: SearchHighlightColors,
)

private val FtsPunctuationRegex = Regex("[\"'*:()\\-^]")
private val WhitespaceRegex = Regex("\\s+")
private val ChecklistContinuationRegex = Regex("^ {2,}(.*)$")

internal fun extractSearchTokens(rawQuery: String): List<String> {
    val sanitized = rawQuery.replace(FtsPunctuationRegex, " ").trim()
    if (sanitized.isEmpty()) return emptyList()
    return sanitized
        .split(WhitespaceRegex)
        .filter { it.isNotEmpty() }
        .distinctBy { it.lowercase() }
}

/**
 * Finds all non-overlapping case-insensitive occurrences of [query] in [text].
 *
 * When [fallbackToWordTokens] is true (used when handing off a multi-word FTS query from Global
 * Search) and the full query has no contiguous substring match, falls back to matching each
 * individual word token so notes matched by non-adjacent terms still highlight cleanly.
 */
internal fun searchMatchRanges(
    text: String,
    query: String,
    fallbackToWordTokens: Boolean = false,
): List<TextMatchRange> {
    val trimmed = query.trim()
    if (trimmed.isEmpty() || text.isEmpty()) return emptyList()

    val exactMatches = searchExactMatches(text, trimmed)
    if (exactMatches.isNotEmpty() || !fallbackToWordTokens) {
        return exactMatches
    }

    val tokens = extractSearchTokens(trimmed)
    if (tokens.size <= 1) {
        val singleToken = tokens.firstOrNull() ?: return emptyList()
        return if (singleToken.equals(trimmed, ignoreCase = true)) {
            emptyList()
        } else {
            searchExactMatches(text, singleToken)
        }
    }

    val candidates =
        tokens
            .flatMap { token -> searchExactMatches(text, token) }
            .sortedWith(compareBy<TextMatchRange> { it.start }.thenByDescending { it.end - it.start })

    val merged = mutableListOf<TextMatchRange>()
    var lastEnd = 0
    for (candidate in candidates) {
        if (candidate.start >= lastEnd) {
            merged.add(candidate)
            lastEnd = candidate.end
        }
    }
    return merged
}

private fun searchExactMatches(
    text: String,
    needle: String,
): List<TextMatchRange> {
    if (needle.isEmpty() || text.length < needle.length) return emptyList()
    val results = mutableListOf<TextMatchRange>()
    var searchFrom = 0
    while (searchFrom <= text.length - needle.length) {
        val index = text.indexOf(needle, startIndex = searchFrom, ignoreCase = true)
        if (index < 0) break
        val end = index + needle.length
        results.add(TextMatchRange(start = index, end = end))
        searchFrom = end
    }
    return results
}

/**
 * Extracts the visible text segments that [dev.bikram.remember.ui.common.MarkdownText] renders
 * in View mode, keyed by each segment's [sourceOffset] in [markdown].
 */
internal fun extractVisibleMarkdownSegments(markdown: String): List<VisibleMarkdownSegment> {
    if (markdown.isEmpty()) return emptyList()
    val blocks = parseMarkdownLines(markdown)
    val segments = mutableListOf<VisibleMarkdownSegment>()
    var lineIndex = 0
    while (lineIndex < blocks.size) {
        val block = blocks[lineIndex]
        when (block.kind) {
            MarkdownBlockKind.Quote -> {
                while (lineIndex < blocks.size && blocks[lineIndex].kind == MarkdownBlockKind.Quote) {
                    val quoteBlock = blocks[lineIndex]
                    val raw = markdown.substring(quoteBlock.contentStart, quoteBlock.end)
                    segments.add(
                        VisibleMarkdownSegment(
                            sourceOffset = quoteBlock.contentStart,
                            text = MarkdownInlineProjection(raw).text,
                        ),
                    )
                    lineIndex++
                }
            }
            MarkdownBlockKind.CodeFence -> {
                val codeBlockStartOffset =
                    if (lineIndex + 1 < blocks.size) blocks[lineIndex + 1].start else block.end
                val codeLines = mutableListOf<String>()
                lineIndex++
                while (lineIndex < blocks.size && blocks[lineIndex].kind != MarkdownBlockKind.CodeFence) {
                    val codeBlock = blocks[lineIndex]
                    codeLines.add(markdown.substring(codeBlock.start, codeBlock.end))
                    lineIndex++
                }
                if (lineIndex < blocks.size && blocks[lineIndex].kind == MarkdownBlockKind.CodeFence) {
                    lineIndex++
                }
                segments.add(
                    VisibleMarkdownSegment(
                        sourceOffset = codeBlockStartOffset,
                        text = codeLines.joinToString("\n"),
                    ),
                )
            }
            MarkdownBlockKind.Rule -> {
                lineIndex++
            }
            MarkdownBlockKind.Checklist -> {
                val raw = markdown.substring(block.contentStart, block.end)
                segments.add(
                    VisibleMarkdownSegment(
                        sourceOffset = block.contentStart,
                        text = MarkdownInlineProjection(raw).text,
                    ),
                )
                lineIndex++
                while (lineIndex < blocks.size && blocks[lineIndex].kind == MarkdownBlockKind.Plain) {
                    val contBlock = blocks[lineIndex]
                    val contLine = markdown.substring(contBlock.start, contBlock.end)
                    val match = ChecklistContinuationRegex.matchEntire(contLine) ?: break
                    val contentRange = match.groups[1]?.range ?: break
                    val contSourceOffset = contBlock.start + contentRange.first
                    segments.add(
                        VisibleMarkdownSegment(
                            sourceOffset = contSourceOffset,
                            text = MarkdownInlineProjection(match.groupValues[1]).text,
                        ),
                    )
                    lineIndex++
                }
            }
            else -> {
                val raw = markdown.substring(block.contentStart, block.end)
                segments.add(
                    VisibleMarkdownSegment(
                        sourceOffset = block.contentStart,
                        text = MarkdownInlineProjection(raw).text,
                    ),
                )
                lineIndex++
            }
        }
    }
    return segments
}

internal fun searchMatchesInNote(
    title: String,
    bodySegments: List<VisibleMarkdownSegment>,
    query: String,
    fallbackToWordTokens: Boolean,
): SearchMatchResult {
    val trimmed = query.trim()
    if (trimmed.isEmpty()) return SearchMatchResult(emptyList(), usedWordTokenFallback = false)

    val exactMatches = collectNoteMatches(title, bodySegments, trimmed, fallbackToWordTokens = false)
    if (exactMatches.isNotEmpty() || !fallbackToWordTokens) {
        return SearchMatchResult(exactMatches, usedWordTokenFallback = false)
    }
    val tokenMatches = collectNoteMatches(title, bodySegments, trimmed, fallbackToWordTokens = true)
    return SearchMatchResult(tokenMatches, usedWordTokenFallback = tokenMatches.isNotEmpty())
}

private fun collectNoteMatches(
    title: String,
    bodySegments: List<VisibleMarkdownSegment>,
    query: String,
    fallbackToWordTokens: Boolean,
): List<SearchMatch> {
    val matches = mutableListOf<SearchMatch>()
    searchMatchRanges(title, query, fallbackToWordTokens).forEachIndexed { occurrence, range ->
        matches.add(SearchMatch(target = SearchMatchTarget.Title, range = range, occurrenceInTarget = occurrence))
    }
    bodySegments.forEach { segment ->
        searchMatchRanges(segment.text, query, fallbackToWordTokens).forEachIndexed { occurrence, range ->
            matches.add(
                SearchMatch(
                    target = SearchMatchTarget.NoteBody(segment.sourceOffset),
                    range = range,
                    occurrenceInTarget = occurrence,
                ),
            )
        }
    }
    return matches
}

internal fun searchMatchesInChecklist(
    title: String,
    orderedItems: List<EditableItem>,
    query: String,
    fallbackToWordTokens: Boolean,
): SearchMatchResult {
    val trimmed = query.trim()
    if (trimmed.isEmpty()) return SearchMatchResult(emptyList(), usedWordTokenFallback = false)

    val exactMatches = collectChecklistMatches(title, orderedItems, trimmed, fallbackToWordTokens = false)
    if (exactMatches.isNotEmpty() || !fallbackToWordTokens) {
        return SearchMatchResult(exactMatches, usedWordTokenFallback = false)
    }
    val tokenMatches = collectChecklistMatches(title, orderedItems, trimmed, fallbackToWordTokens = true)
    return SearchMatchResult(tokenMatches, usedWordTokenFallback = tokenMatches.isNotEmpty())
}

private fun collectChecklistMatches(
    title: String,
    orderedItems: List<EditableItem>,
    query: String,
    fallbackToWordTokens: Boolean,
): List<SearchMatch> {
    val matches = mutableListOf<SearchMatch>()
    searchMatchRanges(title, query, fallbackToWordTokens).forEachIndexed { occurrence, range ->
        matches.add(SearchMatch(target = SearchMatchTarget.Title, range = range, occurrenceInTarget = occurrence))
    }
    orderedItems.forEach { item ->
        searchMatchRanges(item.text, query, fallbackToWordTokens).forEachIndexed { occurrence, range ->
            matches.add(
                SearchMatch(
                    target = SearchMatchTarget.ChecklistItemTitle(item.localId),
                    range = range,
                    occurrenceInTarget = occurrence,
                ),
            )
        }
        if (item.details.isNotBlank()) {
            searchMatchRanges(item.details, query, fallbackToWordTokens).forEachIndexed { occurrence, range ->
                matches.add(
                    SearchMatch(
                        target = SearchMatchTarget.ChecklistItemDetails(item.localId),
                        range = range,
                        occurrenceInTarget = occurrence,
                    ),
                )
            }
        }
    }
    return matches
}

internal fun nextMatchIndex(
    currentIndex: Int,
    totalMatches: Int,
): Int {
    if (totalMatches <= 0) return -1
    return if (currentIndex < 0) 0 else (currentIndex + 1) % totalMatches
}

internal fun previousMatchIndex(
    currentIndex: Int,
    totalMatches: Int,
): Int {
    if (totalMatches <= 0) return -1
    return if (currentIndex <= 0) totalMatches - 1 else currentIndex - 1
}

internal fun AnnotatedString.withSearchHighlights(
    matches: List<TextMatchRange>,
    activeRange: TextMatchRange?,
    colors: SearchHighlightColors,
    activeOccurrenceIndex: Int = -1,
): AnnotatedString {
    if (matches.isEmpty()) return this
    val textLength = length
    return buildAnnotatedString {
        append(this@withSearchHighlights)
        matches.forEachIndexed { index, range ->
            val start = range.start.coerceIn(0, textLength)
            val end = range.end.coerceIn(start, textLength)
            if (start < end) {
                val isActive =
                    if (activeOccurrenceIndex >= 0) {
                        index == activeOccurrenceIndex
                    } else {
                        range == activeRange
                    }
                addStyle(
                    style =
                        SpanStyle(
                            background = if (isActive) colors.activeBackground else colors.matchBackground,
                            color = if (isActive) colors.activeContent else colors.matchContent,
                        ),
                    start = start,
                    end = end,
                )
            }
        }
    }
}

internal fun String.withSearchHighlights(
    query: String,
    fallbackToWordTokens: Boolean,
    activeRange: TextMatchRange?,
    colors: SearchHighlightColors,
    activeOccurrenceIndex: Int = -1,
): AnnotatedString {
    val matches = searchMatchRanges(this, query, fallbackToWordTokens)
    return AnnotatedString(this).withSearchHighlights(matches, activeRange, colors, activeOccurrenceIndex)
}

internal fun TextFieldBuffer.applySearchHighlights(
    query: String,
    fallbackToWordTokens: Boolean,
    activeRange: TextMatchRange?,
    colors: SearchHighlightColors,
    activeOccurrenceIndex: Int = -1,
) {
    if (query.isBlank() || length == 0) return
    val text = toString()
    val matches = searchMatchRanges(text, query, fallbackToWordTokens)
    if (matches.isEmpty()) return
    matches.forEachIndexed { index, range ->
        val start = range.start.coerceIn(0, length)
        val end = range.end.coerceIn(start, length)
        if (start < end) {
            val isActive =
                if (activeOccurrenceIndex >= 0) {
                    index == activeOccurrenceIndex
                } else {
                    range == activeRange
                }
            addStyle(
                spanStyle =
                    SpanStyle(
                        background = if (isActive) colors.activeBackground else colors.matchBackground,
                        color = if (isActive) colors.activeContent else colors.matchContent,
                    ),
                start = start,
                end = end,
            )
        }
    }
}

/**
 * Reusable [OutputTransformation] whose search state is backed by snapshot state so updating the
 * query or active match never forces `BasicTextField` to restart the IME session.
 */
internal class SearchHighlightOutputTransformation : OutputTransformation {
    var query by mutableStateOf("")
    var fallbackToWordTokens by mutableStateOf(false)
    var activeRange by mutableStateOf<TextMatchRange?>(null)
    var activeOccurrenceIndex by mutableStateOf(-1)
    var colors by mutableStateOf<SearchHighlightColors?>(null)

    override fun TextFieldBuffer.transformOutput() {
        val currentColors = colors ?: return
        applySearchHighlights(
            query = query,
            fallbackToWordTokens = fallbackToWordTokens,
            activeRange = activeRange,
            colors = currentColors,
            activeOccurrenceIndex = activeOccurrenceIndex,
        )
    }
}
