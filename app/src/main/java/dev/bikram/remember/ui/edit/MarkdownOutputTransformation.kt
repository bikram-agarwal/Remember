@file:Suppress("ktlint:standard:function-expression-body")

package dev.bikram.remember.ui.edit

import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.buildAnnotatedString
import dev.bikram.remember.ui.common.MarkdownBlockKind
import dev.bikram.remember.ui.common.MarkdownInlineKind
import dev.bikram.remember.ui.common.MarkdownStyler
import dev.bikram.remember.ui.common.parseMarkdownDocument
import dev.bikram.remember.ui.common.parseMarkdownLines
import dev.bikram.remember.ui.common.withCombinedMarkdownDecorations

private const val LIVE_PREVIEW_UNCHECKED_CHECKLIST_MARKER = "\u2610 "
private const val LIVE_PREVIEW_CHECKED_CHECKLIST_MARKER = "\u2611 "
private const val LIVE_PREVIEW_QUOTE_MARKER = "| "
private const val LIVE_PREVIEW_DATE_INNER_PAD = "\u00A0"

// Hard safety net: never parse markdown for live-preview highlighting past this size, regardless
// of debounce state, so a huge paste/import can never reintroduce per-keystroke cost.
internal const val LIVE_PREVIEW_HIGHLIGHT_MAX_CHARS = 20_000

// Below this size, highlighting recomputes on every keystroke (cheap enough to feel instant).
// At or above it, callers should debounce updates to `settledSource` so highlighting only
// recomputes once typing pauses instead of on every keystroke; see MarkdownTextEditor.
internal const val LIVE_PREVIEW_DEBOUNCE_THRESHOLD_CHARS = 4_000

// Rule drawing uses the same block interpretation as preview and saved rendering.
internal fun markdownHorizontalRuleLineStarts(source: String): List<Int> {
    if (!source.contains("---")) return emptyList()
    return parseMarkdownLines(source).filter { it.kind == MarkdownBlockKind.Rule }.map { it.start }
}

/**
 * Projects [source] into the exact plain text that [MarkdownOutputTransformation] writes into
 * `TextFieldBuffer` in Live Preview edit mode (honoring [LIVE_PREVIEW_HIGHLIGHT_MAX_CHARS]).
 */
internal fun projectLivePreviewMarkdownText(source: String): String {
    if (source.isEmpty() || source.length > LIVE_PREVIEW_HIGHLIGHT_MAX_CHARS) {
        return source
    }
    return MarkdownPreviewTransformationBuilder(source = source, styler = null).buildPlainText()
}

/**
 * Emit individual display edits so Compose owns the field's cursor/selection mapping.
 * The preview's source positions are only used for styling and drawing editor decorations.
 */
internal class MarkdownOutputTransformation(
    private val styler: MarkdownStyler,
    initialSettledSource: String = "",
) : OutputTransformation {
    // Snapshot state, not a constructor value: BasicTextField restarts the IME session whenever it
    // receives a new OutputTransformation instance, which makes autocorrect keyboards drop the
    // word being composed. Compose re-runs transformOutput when this state changes instead.
    var settledSource by mutableStateOf(initialSettledSource)
    var searchQuery by mutableStateOf("")
    var searchFallbackToWordTokens by mutableStateOf(false)
    var searchActiveRange by mutableStateOf<TextMatchRange?>(null)
    var searchActiveOccurrenceIndex by mutableStateOf(-1)
    var searchColors by mutableStateOf<SearchHighlightColors?>(null)
    private var lastSource: String? = null
    private var lastHighlighted: Boolean? = null
    private var lastPreview: MarkdownPreview? = null

    override fun TextFieldBuffer.transformOutput() {
        val preview = preview(toString())
        preview.edits.forEach { edit -> replace(edit.start, edit.end, edit.text) }
        preview.text.spanStyles.forEach { span -> addStyle(span.item, span.start, span.end) }
        searchColors?.let { colors ->
            applySearchHighlights(
                query = searchQuery,
                fallbackToWordTokens = searchFallbackToWordTokens,
                activeRange = searchActiveRange,
                colors = colors,
                activeOccurrenceIndex = searchActiveOccurrenceIndex,
            )
        }
    }

    fun preview(source: String): MarkdownPreview {
        val shouldHighlight =
            source.length <= LIVE_PREVIEW_HIGHLIGHT_MAX_CHARS &&
                (source.length < LIVE_PREVIEW_DEBOUNCE_THRESHOLD_CHARS || source == settledSource)
        if (lastSource == source && lastHighlighted == shouldHighlight) {
            lastPreview?.let { return it }
        }
        val preview =
            if (shouldHighlight) {
                MarkdownPreviewTransformationBuilder(source, styler).build()
            } else {
                MarkdownPreview(
                    text = AnnotatedString(source),
                    originalPositions = IntArray(source.length + 1) { it },
                    displayedPositions = IntArray(source.length + 1) { it },
                    edits = emptyList(),
                )
            }
        lastSource = source
        lastHighlighted = shouldHighlight
        lastPreview = preview
        return preview
    }
}

private class MarkdownPreviewTransformationBuilder(
    private val source: String,
    private val styler: MarkdownStyler?,
) {
    private val hiddenRanges = mutableListOf<HiddenRange>()
    private val styleRanges = mutableListOf<MarkdownStyleRange>()
    private val dateSpanMarkers = mutableListOf<DateSpanPaddingSpec>()
    private val insertedTextBeforeSourceIndex = mutableMapOf<Int, String>()

    fun buildPlainText(): String {
        collectMarkdownRanges()
        val normalizedHiddenRanges = hiddenRanges.normalized()
        val transformedText = StringBuilder(source.length)
        var hiddenRangeIndex = 0

        for (sourceIndex in source.indices) {
            insertedTextBeforeSourceIndex[sourceIndex]?.let(transformedText::append)
            while (
                hiddenRangeIndex < normalizedHiddenRanges.size &&
                sourceIndex >= normalizedHiddenRanges[hiddenRangeIndex].end
            ) {
                hiddenRangeIndex++
            }
            val hidden =
                hiddenRangeIndex < normalizedHiddenRanges.size &&
                    sourceIndex >= normalizedHiddenRanges[hiddenRangeIndex].start &&
                    sourceIndex < normalizedHiddenRanges[hiddenRangeIndex].end
            if (!hidden) {
                transformedText.append(source[sourceIndex])
            }
        }
        return transformedText.toString()
    }

    fun build(): MarkdownPreview {
        val activeStyler = requireNotNull(styler)
        collectMarkdownRanges()
        val normalizedHiddenRanges = hiddenRanges.normalized()
        val transformedText = StringBuilder(source.length)
        val originalToTransformed = IntArray(source.length + 1)
        val transformedToOriginal = mutableListOf<Int>()
        val preInsertTransformed = IntArray(source.length + 1)
        var hiddenRangeIndex = 0
        var transformedOffset = 0

        for (sourceIndex in source.indices) {
            preInsertTransformed[sourceIndex] = transformedOffset
            insertedTextBeforeSourceIndex[sourceIndex]?.let { insertedText ->
                insertedText.forEach { character ->
                    transformedToOriginal.add(sourceIndex)
                    transformedText.append(character)
                    transformedOffset++
                }
            }
            while (
                hiddenRangeIndex < normalizedHiddenRanges.size &&
                sourceIndex >= normalizedHiddenRanges[hiddenRangeIndex].end
            ) {
                hiddenRangeIndex++
            }
            originalToTransformed[sourceIndex] = transformedOffset
            val hidden =
                hiddenRangeIndex < normalizedHiddenRanges.size &&
                    sourceIndex >= normalizedHiddenRanges[hiddenRangeIndex].start &&
                    sourceIndex < normalizedHiddenRanges[hiddenRangeIndex].end
            if (!hidden) {
                if (transformedToOriginal.size == transformedOffset) {
                    transformedToOriginal.add(sourceIndex)
                }
                transformedText.append(source[sourceIndex])
                transformedOffset++
            }
        }
        preInsertTransformed[source.length] = transformedOffset
        originalToTransformed[source.length] = transformedOffset
        transformedToOriginal.add(source.length)

        val datePillRanges =
            dateSpanMarkers.mapNotNull { spec ->
                val pillStart = preInsertTransformed[spec.openStart]
                val pillEnd = preInsertTransformed[spec.closeStart] + spec.innerTrailLength
                if (pillStart < pillEnd) MarkdownPreviewDateRange(pillStart, pillEnd) else null
            }

        val annotatedString =
            buildAnnotatedString {
                append(transformedText.toString())
                styleRanges.forEach { styleRange ->
                    val transformedStart = originalToTransformed[styleRange.start.coerceIn(0, source.length)]
                    val transformedEnd = originalToTransformed[styleRange.end.coerceIn(0, source.length)]
                    if (transformedStart < transformedEnd) {
                        addStyle(styleRange.style, transformedStart, transformedEnd)
                    }
                }
                datePillRanges.forEach { pillRange ->
                    addStyle(activeStyler.dateChipSpanStyle, pillRange.start, pillRange.endExclusive)
                }
            }

        return MarkdownPreview(
            text = annotatedString.withCombinedMarkdownDecorations(),
            originalPositions = originalToTransformed,
            displayedPositions = transformedToOriginal.toIntArray(),
            edits =
                normalizedHiddenRanges
                    .map { range ->
                        MarkdownPreviewEdit(range.start, range.end, insertedTextBeforeSourceIndex[range.start].orEmpty())
                    }.sortedByDescending { it.start },
            datePillRanges = datePillRanges,
        )
    }

    private fun collectMarkdownRanges() {
        val activeStyler = styler
        val syntax = parseMarkdownDocument(source)
        for (line in syntax.lines) {
            if (line.contentStart > line.start) hiddenRanges.add(HiddenRange(line.start, line.contentStart))
            when (line.kind) {
                MarkdownBlockKind.Heading ->
                    if (activeStyler != null) {
                        styleRanges.add(MarkdownStyleRange(line.contentStart, line.end, activeStyler.headingSpanStyle(line.headingLevel)))
                    }
                MarkdownBlockKind.Checklist -> {
                    insertedTextBeforeSourceIndex[line.start] = line.indent + if (line.checked) LIVE_PREVIEW_CHECKED_CHECKLIST_MARKER else LIVE_PREVIEW_UNCHECKED_CHECKLIST_MARKER
                    if (line.checked && activeStyler != null) styleRanges.add(MarkdownStyleRange(line.contentStart, line.end, activeStyler.strikethroughSpanStyle))
                }
                MarkdownBlockKind.Bullet -> insertedTextBeforeSourceIndex[line.start] = "  " + line.indent + "\u2022 "
                MarkdownBlockKind.Numbered -> insertedTextBeforeSourceIndex[line.start] = " " + line.indent + line.number + ". "
                MarkdownBlockKind.Quote -> {
                    insertedTextBeforeSourceIndex[line.start] = LIVE_PREVIEW_QUOTE_MARKER
                    if (activeStyler != null) styleRanges.add(MarkdownStyleRange(line.contentStart, line.end, activeStyler.quoteSpanStyle))
                }
                MarkdownBlockKind.Code ->
                    if (activeStyler != null) {
                        styleRanges.add(MarkdownStyleRange(line.start, line.end, activeStyler.codeBlockSpanStyle))
                    }
                else -> Unit
            }
        }
        for (span in syntax.spans) {
            hiddenRanges.add(HiddenRange(span.openStart, span.openEnd))
            hiddenRanges.add(HiddenRange(span.closeStart, span.closeEnd))
            if (span.kind == MarkdownInlineKind.Date) {
                // Only the pill's own inner padding is injected. An extra "gap" character outside
                // it would be a phantom: it looks like a real space, but Backspace on it can only
                // delete the chip it is attached to.
                insertedTextBeforeSourceIndex[span.openStart] = LIVE_PREVIEW_DATE_INNER_PAD
                insertedTextBeforeSourceIndex[span.closeStart] = LIVE_PREVIEW_DATE_INNER_PAD
                if (activeStyler != null) {
                    dateSpanMarkers.add(
                        DateSpanPaddingSpec(
                            openStart = span.openStart,
                            closeStart = span.closeStart,
                            innerTrailLength = LIVE_PREVIEW_DATE_INNER_PAD.length,
                        ),
                    )
                }
            } else if (activeStyler != null) {
                styleRanges.add(MarkdownStyleRange(span.openEnd, span.closeStart, activeStyler.inlineSpanStyle(span.kind)))
            }
        }
    }
}

private fun List<HiddenRange>.normalized(): List<HiddenRange> {
    if (isEmpty()) {
        return emptyList()
    }
    val sortedRanges = sortedBy { range -> range.start }
    val normalizedRanges = mutableListOf<HiddenRange>()
    var currentRange = sortedRanges.first()
    sortedRanges.drop(1).forEach { range ->
        // Adjacent ranges must remain separate output edits. Merging a replaced list prefix
        // with empty inline markers maps the caret inside that replacement, before the bullet.
        if (range.start < currentRange.end) {
            currentRange = HiddenRange(currentRange.start, maxOf(currentRange.end, range.end))
        } else {
            normalizedRanges.add(currentRange)
            currentRange = range
        }
    }
    normalizedRanges.add(currentRange)
    return normalizedRanges
}

private data class HiddenRange(
    val start: Int,
    val end: Int,
)

private data class MarkdownStyleRange(
    val start: Int,
    val end: Int,
    val style: androidx.compose.ui.text.SpanStyle,
)

private data class DateSpanPaddingSpec(
    val openStart: Int,
    val closeStart: Int,
    val innerTrailLength: Int,
)

/** Half-open `[start, endExclusive)` range of a date pill in the transformed (displayed) text. */
internal data class MarkdownPreviewDateRange(
    val start: Int,
    val endExclusive: Int,
)

internal data class MarkdownPreviewEdit(
    val start: Int,
    val end: Int,
    val text: String,
)

internal class MarkdownPreview(
    val text: AnnotatedString,
    private val originalPositions: IntArray,
    private val displayedPositions: IntArray,
    val edits: List<MarkdownPreviewEdit>,
    val datePillRanges: List<MarkdownPreviewDateRange> = emptyList(),
) {
    fun originalToTransformed(offset: Int): Int {
        return originalPositions[offset.coerceIn(0, originalPositions.lastIndex)]
    }

    fun transformedToOriginal(offset: Int): Int {
        return displayedPositions[offset.coerceIn(0, displayedPositions.lastIndex)]
    }
}
