package dev.bikram.remember.data

/**
 * Shared content length caps enforced across Android editors, imports, conversions, and the Web
 * Companion. Chosen to keep SQLite rows well under Android's ~2 MB CursorWindow limit and Compose
 * editors responsive while remaining generous for everyday notes and checklists.
 */
object ContentLimits {
    const val MAX_TITLE_CHARS = 200
    const val MAX_NOTE_BODY_CHARS = 30_000
    const val MAX_CHECKLIST_ITEM_TEXT_CHARS = 500
    const val MAX_CHECKLIST_ITEM_DETAILS_CHARS = 5_000
    const val MAX_CHECKLIST_ITEMS = 500

    /** Show subtle length counters once a field reaches this fraction of its cap. */
    const val COUNTER_REVEAL_THRESHOLD_FRACTION = 0.85f
}

internal data class ClampedTextResult(
    val text: String,
    val cursorOffset: Int,
    val wasClamped: Boolean,
)

/**
 * Truncates [text] to at most [maxChars] UTF-16 code units without splitting a surrogate pair.
 */
internal fun truncateToCharLimit(
    text: String,
    maxChars: Int,
): String {
    if (maxChars <= 0) return ""
    if (text.length <= maxChars) return text
    val cutIndex =
        if (text[maxChars - 1].isHighSurrogate()) {
            maxChars - 1
        } else {
            maxChars
        }
    return text.substring(0, cutIndex)
}

/**
 * Enforces [maxChars] on an interactive edit from [previous] to [proposed]:
 * - Edits within [maxChars] pass through untouched.
 * - Legacy content already longer than [maxChars] may be edited/shortened freely, but cannot grow.
 * - When an insertion crosses [maxChars], only the newly inserted slice is trimmed so existing text
 *   before and after the edit stays intact, never splitting a UTF-16 surrogate pair.
 */
internal fun clampTextEditWithinLimit(
    previous: String,
    proposed: String,
    maxChars: Int,
    proposedCursor: Int = proposed.length,
): ClampedTextResult {
    if (proposed.length <= maxChars) {
        return ClampedTextResult(
            text = proposed,
            cursorOffset = proposedCursor.coerceIn(0, proposed.length),
            wasClamped = false,
        )
    }
    if (previous.length >= maxChars) {
        return if (proposed.length <= previous.length) {
            ClampedTextResult(
                text = proposed,
                cursorOffset = proposedCursor.coerceIn(0, proposed.length),
                wasClamped = false,
            )
        } else {
            ClampedTextResult(
                text = previous,
                cursorOffset = proposedCursor.coerceIn(0, previous.length),
                wasClamped = true,
            )
        }
    }

    val minLength = minOf(previous.length, proposed.length)
    var prefixLength = 0
    while (prefixLength < minLength && previous[prefixLength] == proposed[prefixLength]) {
        prefixLength++
    }
    val maxSuffix = minLength - prefixLength
    var suffixLength = 0
    while (
        suffixLength < maxSuffix &&
        previous[previous.lastIndex - suffixLength] == proposed[proposed.lastIndex - suffixLength]
    ) {
        suffixLength++
    }

    val allowedInsertionLength = (maxChars - prefixLength - suffixLength).coerceAtLeast(0)
    var insertionEnd = (prefixLength + allowedInsertionLength).coerceAtMost(proposed.length - suffixLength)
    if (insertionEnd > prefixLength && proposed[insertionEnd - 1].isHighSurrogate()) {
        insertionEnd--
    }
    val clampedText = proposed.substring(0, insertionEnd) + proposed.substring(proposed.length - suffixLength)
    val clampedCursor =
        if (proposedCursor <= insertionEnd) {
            proposedCursor.coerceIn(0, clampedText.length)
        } else {
            insertionEnd.coerceIn(0, clampedText.length)
        }
    return ClampedTextResult(
        text = clampedText,
        cursorOffset = clampedCursor,
        wasClamped = true,
    )
}

/**
 * Returns true when an update from [existingLength] (or `null` for newly created items) to
 * [candidateLength] violates [maxChars] — allowing already-oversized legacy content to be edited
 * without growing further.
 */
internal fun exceedsContentLimit(
    candidateLength: Int,
    maxChars: Int,
    existingLength: Int? = null,
): Boolean {
    if (candidateLength <= maxChars) return false
    if (existingLength != null && existingLength > maxChars && candidateLength <= existingLength) {
        return false
    }
    return true
}
