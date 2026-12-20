package dev.bikram.remember.reminders

import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.LeadingMarginSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import android.text.style.UnderlineSpan
import dev.bikram.remember.data.ChecklistItemEntity

internal const val NOTIFICATION_CHECKBOX_UNCHECKED = "\u2610"
internal const val NOTIFICATION_CHECKBOX_CHECKED = "\u2611"
internal const val NOTIFICATION_BULLET = "\u2022"
internal const val NOTIFICATION_CHILD_CHECKBOX_INDENT = "\u2003\u00A0$NOTIFICATION_CHECKBOX_UNCHECKED\u00A0"

internal data class NotificationChecklistRow(
    val itemId: Long,
    val text: String,
    val isNested: Boolean,
    val isChecked: Boolean = false,
)

internal enum class NotificationTextStyle {
    BOLD,
    ITALIC,
    BOLD_ITALIC,
    STRIKETHROUGH,
    UNDERLINE,
    MONOSPACE,
}

internal data class NotificationTextSpan(
    val start: Int,
    val end: Int,
    val style: NotificationTextStyle,
)

internal data class NotificationLineIndent(
    val start: Int,
    val end: Int,
    val level: Int,
)

internal data class NotificationRichText(
    val text: String,
    val spans: List<NotificationTextSpan>,
    val indents: List<NotificationLineIndent> = emptyList(),
) {
    fun toSpannable(indentUnitPx: Int = 0): CharSequence {
        if (spans.isEmpty() && (indentUnitPx <= 0 || indents.isEmpty())) return text
        val builder = SpannableStringBuilder(text)
        spans.forEach { span ->
            if (span.start in 0 until span.end && span.end <= builder.length) {
                val androidSpan: Any =
                    when (span.style) {
                        NotificationTextStyle.BOLD -> StyleSpan(Typeface.BOLD)
                        NotificationTextStyle.ITALIC -> StyleSpan(Typeface.ITALIC)
                        NotificationTextStyle.BOLD_ITALIC -> StyleSpan(Typeface.BOLD_ITALIC)
                        NotificationTextStyle.STRIKETHROUGH -> StrikethroughSpan()
                        NotificationTextStyle.UNDERLINE -> UnderlineSpan()
                        NotificationTextStyle.MONOSPACE -> TypefaceSpan("monospace")
                    }
                builder.setSpan(androidSpan, span.start, span.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        if (indentUnitPx > 0) {
            indents.forEach { indent ->
                if (indent.level > 0 && indent.start in 0 until indent.end && indent.end <= builder.length) {
                    builder.setSpan(
                        LeadingMarginSpan.Standard(indent.level * indentUnitPx),
                        indent.start,
                        indent.end,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                    )
                }
            }
        }
        return builder
    }
}

private val markdownHeadingRegex = Regex("""^\s*#{1,6}\s+""")
private val markdownUncheckedChecklistRegex = Regex("""^\s*[-*+]\s+\[\s\]\s+""")
private val markdownCheckedChecklistRegex = Regex("""^\s*[-*+]\s+\[[xX]\]\s+""")
private val markdownBulletRegex = Regex("""^\s*[-*+]\s+""")
private val markdownNumberedRegex = Regex("""^\s*(\d+[.)])\s+""")
private val markdownQuoteRegex = Regex("""^\s*>\s?""")
private val markdownCodeFenceRegex = Regex("""^\s*```.*$""")

private val inlineMarkdownTokenRegex =
    Regex(
        """\[([^]]+)]\([^)]+\)|`([^`]+)`|\*\*\*(.+?)\*\*\*|\*\*(.+?)\*\*|(?<!\*)\*(?!\s)(.+?)(?<!\s)\*(?!\*)|~~(.+?)~~|<u>(.+?)</u>""",
        RegexOption.IGNORE_CASE,
    )

/**
 * Extracts unchecked checklist rows in display order, preserving one level of nesting when a
 * child's parent is also rendered directly above it. Items whose ids are in [recentlyCheckedIds]
 * remain briefly in place with [NotificationChecklistRow.isChecked] set so the user sees check-off
 * feedback before the row disappears.
 */
internal fun extractNotificationChecklistRows(
    items: List<ChecklistItemEntity>,
    recentlyCheckedIds: Set<Long> = emptySet(),
): List<NotificationChecklistRow> {
    val rows = mutableListOf<NotificationChecklistRow>()
    var lastRenderedParentId: Long? = null
    items
        .filter { item -> !item.checked || item.id in recentlyCheckedIds }
        .sortedBy { item -> item.sortOrder }
        .forEach { item ->
            val firstLine =
                formatNotificationRichText(item.text)
                    .text
                    .lineSequence()
                    .firstOrNull { line -> line.isNotBlank() }
                    ?.trim()
                    .orEmpty()
            if (firstLine.isBlank()) return@forEach

            val isNested = item.parentId != null && item.parentId == lastRenderedParentId
            rows +=
                NotificationChecklistRow(
                    itemId = item.id,
                    text = firstLine,
                    isNested = isNested,
                    isChecked = item.checked,
                )
            if (item.parentId == null) lastRenderedParentId = item.id
        }
    return rows
}

/**
 * Formats markdown note text for Android notifications:
 * - Converts markdown checklists (`- [ ]` / `- [x]`) to `☐ ` / `☑ ` (with strikethrough on checked)
 * - Converts markdown bullets (`- `, `* `, `+ `) to `• `
 * - Preserves headings (bold), blockquotes (italic), code blocks/inline code (monospace),
 *   and inline bold / italic / strikethrough / underline via spans.
 */
internal fun formatNotificationRichText(markdown: String): NotificationRichText {
    val output = StringBuilder()
    val spans = mutableListOf<NotificationTextSpan>()
    val indents = mutableListOf<NotificationLineIndent>()
    var insideCodeBlock = false

    markdown.lines().forEach { rawLine ->
        val trimmedLine = rawLine.trimEnd()
        if (markdownCodeFenceRegex.matches(trimmedLine)) {
            insideCodeBlock = !insideCodeBlock
            return@forEach
        }

        if (insideCodeBlock) {
            if (trimmedLine.isBlank()) return@forEach
            if (output.isNotEmpty()) output.append('\n')
            val lineStart = output.length
            output.append(trimmedLine)
            spans += NotificationTextSpan(lineStart, output.length, NotificationTextStyle.MONOSPACE)
            return@forEach
        }

        val parsedLine = parseNotificationMarkdownLine(trimmedLine)
        if (parsedLine.text.isBlank()) return@forEach

        if (output.isNotEmpty()) output.append('\n')
        val lineOffset = output.length
        output.append(parsedLine.text)
        parsedLine.spans.forEach { span ->
            spans +=
                NotificationTextSpan(
                    start = lineOffset + span.start,
                    end = lineOffset + span.end,
                    style = span.style,
                )
        }
        if (parsedLine.indentLevel > 0) {
            indents +=
                NotificationLineIndent(
                    start = lineOffset,
                    end = output.length,
                    level = parsedLine.indentLevel,
                )
        }
    }

    return NotificationRichText(text = output.toString(), spans = spans, indents = indents)
}

private data class ParsedNotificationLine(
    val text: String,
    val spans: List<NotificationTextSpan>,
    val indentLevel: Int = 0,
)

private fun parseNotificationMarkdownLine(line: String): ParsedNotificationLine {
    val leadingWhitespaceLength =
        line.indexOfFirst { character -> !character.isWhitespace() }.let { index ->
            if (index < 0) line.length else index
        }
    val indentColumns =
        line.substring(0, leadingWhitespaceLength).sumOf { character ->
            if (character == '\t') 2 else 1
        }
    val indentLevel = if (indentColumns > 0) ((indentColumns + 1) / 2).coerceAtMost(3) else 0

    var workingLine = line
    var prefix = ""
    var wholeLineStyle: NotificationTextStyle? = null
    var styleAfterPrefixOnly = false
    var appliedIndentLevel = 0

    val numberedMatch = markdownNumberedRegex.find(workingLine)
    when {
        markdownHeadingRegex.containsMatchIn(workingLine) -> {
            workingLine = workingLine.replaceFirst(markdownHeadingRegex, "")
            wholeLineStyle = NotificationTextStyle.BOLD
        }
        markdownUncheckedChecklistRegex.containsMatchIn(workingLine) -> {
            workingLine = workingLine.replaceFirst(markdownUncheckedChecklistRegex, "")
            prefix = "$NOTIFICATION_CHECKBOX_UNCHECKED "
            appliedIndentLevel = indentLevel
        }
        markdownCheckedChecklistRegex.containsMatchIn(workingLine) -> {
            workingLine = workingLine.replaceFirst(markdownCheckedChecklistRegex, "")
            prefix = "$NOTIFICATION_CHECKBOX_CHECKED "
            wholeLineStyle = NotificationTextStyle.STRIKETHROUGH
            styleAfterPrefixOnly = true
            appliedIndentLevel = indentLevel
        }
        markdownBulletRegex.containsMatchIn(workingLine) -> {
            workingLine = workingLine.replaceFirst(markdownBulletRegex, "")
            prefix = "$NOTIFICATION_BULLET "
            appliedIndentLevel = indentLevel
        }
        numberedMatch != null -> {
            workingLine = workingLine.replaceFirst(markdownNumberedRegex, "")
            prefix = "${numberedMatch.groupValues[1]} "
            appliedIndentLevel = indentLevel
        }
        markdownQuoteRegex.containsMatchIn(workingLine) -> {
            workingLine = workingLine.replaceFirst(markdownQuoteRegex, "")
            wholeLineStyle = NotificationTextStyle.ITALIC
        }
    }

    val trimmedContent = workingLine.trim()
    if (trimmedContent.isBlank()) {
        return ParsedNotificationLine(text = "", spans = emptyList())
    }

    val lineBuilder = StringBuilder()
    val lineSpans = mutableListOf<NotificationTextSpan>()
    lineBuilder.append(prefix)
    val contentStart = lineBuilder.length

    var cursor = 0
    inlineMarkdownTokenRegex.findAll(trimmedContent).forEach { matchResult ->
        val matchStart = matchResult.range.first
        if (matchStart > cursor) {
            lineBuilder.append(trimmedContent, cursor, matchStart)
        }

        val tokenStart = lineBuilder.length
        val linkText = matchResult.groups[1]?.value
        val inlineCode = matchResult.groups[2]?.value
        val boldItalic = matchResult.groups[3]?.value
        val bold = matchResult.groups[4]?.value
        val italic = matchResult.groups[5]?.value
        val strike = matchResult.groups[6]?.value
        val underline = matchResult.groups[7]?.value

        when {
            linkText != null -> lineBuilder.append(linkText)
            inlineCode != null -> {
                lineBuilder.append(inlineCode)
                lineSpans += NotificationTextSpan(tokenStart, lineBuilder.length, NotificationTextStyle.MONOSPACE)
            }
            boldItalic != null -> {
                lineBuilder.append(boldItalic)
                lineSpans += NotificationTextSpan(tokenStart, lineBuilder.length, NotificationTextStyle.BOLD_ITALIC)
            }
            bold != null -> {
                lineBuilder.append(bold)
                lineSpans += NotificationTextSpan(tokenStart, lineBuilder.length, NotificationTextStyle.BOLD)
            }
            italic != null -> {
                lineBuilder.append(italic)
                lineSpans += NotificationTextSpan(tokenStart, lineBuilder.length, NotificationTextStyle.ITALIC)
            }
            strike != null -> {
                lineBuilder.append(strike)
                lineSpans += NotificationTextSpan(tokenStart, lineBuilder.length, NotificationTextStyle.STRIKETHROUGH)
            }
            underline != null -> {
                lineBuilder.append(underline)
                lineSpans += NotificationTextSpan(tokenStart, lineBuilder.length, NotificationTextStyle.UNDERLINE)
            }
        }
        cursor = matchResult.range.last + 1
    }
    if (cursor < trimmedContent.length) {
        lineBuilder.append(trimmedContent, cursor, trimmedContent.length)
    }

    if (wholeLineStyle != null) {
        val styleStart = if (styleAfterPrefixOnly) contentStart else 0
        if (styleStart < lineBuilder.length) {
            lineSpans.add(0, NotificationTextSpan(styleStart, lineBuilder.length, wholeLineStyle))
        }
    }

    return ParsedNotificationLine(
        text = lineBuilder.toString(),
        spans = lineSpans,
        indentLevel = appliedIndentLevel,
    )
}
