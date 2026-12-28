package dev.bikram.remember.ui.edit

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.result.contract.ActivityResultContract
import dev.bikram.remember.data.NoteKind
import dev.bikram.remember.data.NoteWithItems
import dev.bikram.remember.domain.checklist.EditableItem
import dev.bikram.remember.ui.common.MarkdownBlockKind
import dev.bikram.remember.ui.common.MarkdownInlineKind
import dev.bikram.remember.ui.common.MarkdownInlineSpan
import dev.bikram.remember.ui.common.formatInlineNoteDate
import dev.bikram.remember.ui.common.normalizeMarkdownLineEndings
import dev.bikram.remember.ui.common.parseMarkdownDateTarget
import dev.bikram.remember.ui.common.parseMarkdownDocument
import dev.bikram.remember.ui.common.parseMarkdownInline
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.OutputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.coroutines.coroutineContext

internal enum class NoteExportFormat(
    val extension: String,
    val mimeType: String,
) {
    MARKDOWN(extension = ".md", mimeType = "text/markdown"),
    PLAIN_TEXT(extension = ".txt", mimeType = "text/plain"),
    PDF(extension = ".pdf", mimeType = "application/pdf"),
}

internal data class NoteExportDocument(
    val title: String,
    val kind: NoteKind,
    val body: String = "",
    val items: List<EditableItem> = emptyList(),
    val pictureUri: String? = null,
    val pictureHeroFraming: String? = null,
    val tags: List<String> = emptyList(),
)

internal data class CreateExportDocumentRequest(
    val fileName: String,
    val mimeType: String,
)

internal class CreateExportDocumentContract : ActivityResultContract<CreateExportDocumentRequest, Uri?>() {
    override fun createIntent(
        context: Context,
        input: CreateExportDocumentRequest,
    ): Intent =
        Intent(Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType(input.mimeType)
            .putExtra(Intent.EXTRA_TITLE, input.fileName)

    override fun parseResult(
        resultCode: Int,
        intent: Intent?,
    ): Uri? = if (resultCode == android.app.Activity.RESULT_OK) intent?.data else null
}

private const val MAX_EXPORT_FILE_NAME_LENGTH = 80
private const val PLAIN_TEXT_HORIZONTAL_RULE = "--------------------"
private val EXPORT_EXTENSION_STRIP_REGEX = Regex("""\.(markdown|md|txt|pdf)$""", RegexOption.IGNORE_CASE)
private val INVALID_EXPORT_FILENAME_CHARS_REGEX = Regex("""[/\\:*?"<>|\r\n\t]""")

internal fun NoteWithItems.toExportDocument(): NoteExportDocument {
    val editableItems =
        if (note.kind == NoteKind.LIST) {
            items
                .sortedBy { checklistItem -> checklistItem.sortOrder }
                .map { checklistItem ->
                    EditableItem(
                        localId = checklistItem.id,
                        text = checklistItem.text,
                        details = checklistItem.details,
                        checked = checklistItem.checked,
                        sortOrder = checklistItem.sortOrder,
                        parentLocalId = checklistItem.parentId,
                        depth = checklistItem.depth,
                    )
                }
        } else {
            emptyList()
        }
    return NoteExportDocument(
        title = note.title,
        kind = note.kind,
        body = note.body,
        items = editableItems,
        pictureUri = note.pictureUri,
        pictureHeroFraming = note.pictureHeroFraming,
        tags = note.tags,
    )
}

internal fun buildExportFileName(
    title: String,
    fallbackTitle: String,
    format: NoteExportFormat,
): String {
    val rawTitle = title.trim().ifBlank { fallbackTitle.trim() }.ifBlank { "note" }
    val withoutExtension = rawTitle.replace(EXPORT_EXTENSION_STRIP_REGEX, "")
    val sanitized =
        withoutExtension
            .replace(INVALID_EXPORT_FILENAME_CHARS_REGEX, "_")
            .trim()
            .take(MAX_EXPORT_FILE_NAME_LENGTH)
            .ifBlank { "note" }
    return "$sanitized${format.extension}"
}

internal fun noteDocumentToMarkdown(document: NoteExportDocument): String =
    when (document.kind) {
        NoteKind.LIST -> checklistToMarkdown(document.items)
        NoteKind.NOTE -> document.body
    }

internal fun noteDocumentToPlainText(
    document: NoteExportDocument,
    locale: Locale = Locale.getDefault(),
): String {
    val sections = mutableListOf<String>()
    val cleanTitle = document.title.trim()
    if (cleanTitle.isNotEmpty()) {
        sections += cleanTitle
    }
    val contentText =
        when (document.kind) {
            NoteKind.LIST -> checklistToPlainText(document.items, locale)
            NoteKind.NOTE -> markdownToPlainText(document.body, locale)
        }
    if (contentText.isNotBlank()) {
        sections += contentText
    }
    return sections.joinToString("\n\n")
}

internal fun checklistToPlainText(
    items: List<EditableItem>,
    locale: Locale = Locale.getDefault(),
): String {
    val lines = mutableListOf<String>()
    items.forEach { checklistItem ->
        if (checklistItem.text.isBlank() && checklistItem.details.isBlank()) return@forEach
        val depth = checklistItem.depth.coerceIn(0, 1)
        val indent = "  ".repeat(depth)
        val marker = if (checklistItem.checked) "[x] " else "[ ] "
        val plainItemText = stripMarkdownInlineToPlainText(checklistItem.text.trim(), locale)
        lines += "$indent$marker$plainItemText"
        if (checklistItem.details.isNotBlank()) {
            val detailIndent = "  ".repeat(depth + 1)
            checklistItem.details.normalizeMarkdownLineEndings().lines().forEach { detailLine ->
                if (detailLine.isNotBlank()) {
                    lines += "$detailIndent${stripMarkdownInlineToPlainText(detailLine.trim(), locale)}"
                }
            }
        }
    }
    return lines.joinToString("\n")
}

internal fun markdownToPlainText(
    markdown: String,
    locale: Locale = Locale.getDefault(),
): String {
    if (markdown.isEmpty()) return ""
    val normalized = markdown.normalizeMarkdownLineEndings()
    val parsedDocument = parseMarkdownDocument(normalized)
    val outputLines = mutableListOf<String>()
    parsedDocument.lines.forEach { lineSyntax ->
        val content = normalized.substring(lineSyntax.contentStart, lineSyntax.end)
        when (lineSyntax.kind) {
            MarkdownBlockKind.CodeFence -> Unit
            MarkdownBlockKind.Code -> outputLines += "    $content"
            MarkdownBlockKind.Rule -> outputLines += PLAIN_TEXT_HORIZONTAL_RULE
            MarkdownBlockKind.Heading -> outputLines += stripMarkdownInlineToPlainText(content, locale)
            MarkdownBlockKind.Checklist -> {
                val marker = if (lineSyntax.checked) "[x] " else "[ ] "
                outputLines += "${lineSyntax.indent}$marker${stripMarkdownInlineToPlainText(content, locale)}"
            }
            MarkdownBlockKind.Bullet -> {
                outputLines += "${lineSyntax.indent}• ${stripMarkdownInlineToPlainText(content, locale)}"
            }
            MarkdownBlockKind.Numbered -> {
                outputLines += "${lineSyntax.indent}${lineSyntax.number}. ${stripMarkdownInlineToPlainText(content, locale)}"
            }
            MarkdownBlockKind.Quote -> {
                outputLines += "> ${stripMarkdownInlineToPlainText(content, locale)}"
            }
            MarkdownBlockKind.Plain -> {
                outputLines += stripMarkdownInlineToPlainText(content, locale)
            }
        }
    }
    return outputLines.joinToString("\n")
}

internal fun stripMarkdownInlineToPlainText(
    source: String,
    locale: Locale = Locale.getDefault(),
): String {
    if (source.isEmpty()) return ""
    val spans = parseMarkdownInline(source)
    if (spans.isEmpty()) return source
    val builder = StringBuilder(source.length)
    appendInlinePlainTextRange(
        source = source,
        rangeStart = 0,
        rangeEnd = source.length,
        spans = spans,
        locale = locale,
        target = builder,
    )
    return builder.toString()
}

private fun appendInlinePlainTextRange(
    source: String,
    rangeStart: Int,
    rangeEnd: Int,
    spans: List<MarkdownInlineSpan>,
    locale: Locale,
    target: StringBuilder,
) {
    var cursor = rangeStart
    while (cursor < rangeEnd) {
        val nextSpan =
            spans.firstOrNull { candidate ->
                candidate.openStart >= cursor &&
                    candidate.closeEnd <= rangeEnd &&
                    candidate.openStart >= rangeStart
            }
        if (nextSpan == null) {
            target.append(source, cursor, rangeEnd)
            break
        }
        if (nextSpan.openStart > cursor) {
            target.append(source, cursor, nextSpan.openStart)
        }
        when (nextSpan.kind) {
            MarkdownInlineKind.Code -> {
                target.append(source, nextSpan.openEnd, nextSpan.closeStart)
            }
            MarkdownInlineKind.Date -> {
                val parsedDate = parseMarkdownDateTarget(nextSpan.url.orEmpty())
                if (parsedDate != null) {
                    target.append(formatInlineNoteDate(parsedDate, locale))
                } else {
                    appendInlinePlainTextRange(source, nextSpan.openEnd, nextSpan.closeStart, spans, locale, target)
                }
            }
            MarkdownInlineKind.Link -> {
                val labelBuilder = StringBuilder()
                appendInlinePlainTextRange(source, nextSpan.openEnd, nextSpan.closeStart, spans, locale, labelBuilder)
                val label = labelBuilder.toString()
                val rawUrl = nextSpan.url.orEmpty().trim()
                val strippedUrl = rawUrl.removePrefix("https://").removePrefix("http://")
                val labelMatchesUrl =
                    rawUrl.isEmpty() ||
                        label.equals(rawUrl, ignoreCase = true) ||
                        label.equals(strippedUrl, ignoreCase = true)
                if (labelMatchesUrl) {
                    target.append(label)
                } else {
                    target
                        .append(label)
                        .append(" (")
                        .append(rawUrl)
                        .append(')')
                }
            }
            MarkdownInlineKind.Bold,
            MarkdownInlineKind.Italic,
            MarkdownInlineKind.BoldItalic,
            MarkdownInlineKind.Underline,
            MarkdownInlineKind.Strikethrough,
            -> {
                appendInlinePlainTextRange(source, nextSpan.openEnd, nextSpan.closeStart, spans, locale, target)
            }
        }
        cursor = nextSpan.closeEnd
    }
}

internal fun uniqueExportZipEntryName(
    baseFileName: String,
    extension: String,
    usedEntryNames: MutableSet<String>,
): String {
    if (usedEntryNames.add(baseFileName.lowercase(Locale.ROOT))) {
        return baseFileName
    }
    val stem =
        if (baseFileName.endsWith(extension, ignoreCase = true)) {
            baseFileName.dropLast(extension.length)
        } else {
            baseFileName
        }
    var suffixIndex = 2
    while (true) {
        val candidate = "$stem ($suffixIndex)$extension"
        if (usedEntryNames.add(candidate.lowercase(Locale.ROOT))) {
            return candidate
        }
        suffixIndex++
    }
}

internal fun writeNotesPlainTextZip(
    outputStream: OutputStream,
    notes: List<NoteWithItems>,
    fallbackUntitledNote: String,
    fallbackUntitledList: String,
    locale: Locale = Locale.getDefault(),
) {
    val usedEntryNames = HashSet<String>()
    ZipOutputStream(outputStream).use { zipStream ->
        notes.forEach { noteWithItems ->
            val fallbackTitle =
                if (noteWithItems.note.kind == NoteKind.LIST) fallbackUntitledList else fallbackUntitledNote
            val baseFileName = buildExportFileName(noteWithItems.note.title, fallbackTitle, NoteExportFormat.PLAIN_TEXT)
            val entryName = uniqueExportZipEntryName(baseFileName, NoteExportFormat.PLAIN_TEXT.extension, usedEntryNames)
            val textBytes = noteDocumentToPlainText(noteWithItems.toExportDocument(), locale).toByteArray(Charsets.UTF_8)
            zipStream.putNextEntry(ZipEntry(entryName))
            zipStream.write(textBytes)
            zipStream.closeEntry()
        }
    }
}

internal suspend fun exportNoteDocumentToUri(
    context: Context,
    uri: Uri,
    document: NoteExportDocument,
    format: NoteExportFormat,
): Boolean =
    withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openOutputStream(uri, "wt")?.use { outputStream ->
                when (format) {
                    NoteExportFormat.MARKDOWN -> {
                        outputStream.write(noteDocumentToMarkdown(document).toByteArray(Charsets.UTF_8))
                    }
                    NoteExportFormat.PLAIN_TEXT -> {
                        outputStream.write(noteDocumentToPlainText(document).toByteArray(Charsets.UTF_8))
                    }
                    NoteExportFormat.PDF -> {
                        writeNotePdf(
                            context = context,
                            document = document,
                            outputStream = outputStream,
                        )
                    }
                }
                outputStream.flush()
            } ?: return@runCatching false
            true
        }.getOrDefault(false)
    }

internal suspend fun exportNotesAsZip(
    context: Context,
    uri: Uri,
    notes: List<NoteWithItems>,
    format: NoteExportFormat,
    fallbackUntitledNote: String,
    fallbackUntitledList: String,
    onProgress: (completed: Int, total: Int) -> Unit = { _, _ -> },
): Boolean =
    withContext(Dispatchers.IO) {
        runCatching {
            val totalCount = notes.size
            val usedEntryNames = HashSet<String>()
            context.contentResolver.openOutputStream(uri, "wt")?.use { outputStream ->
                ZipOutputStream(outputStream).use { zipStream ->
                    notes.forEachIndexed { index, noteWithItems ->
                        coroutineContext.ensureActive()
                        val fallbackTitle =
                            if (noteWithItems.note.kind == NoteKind.LIST) {
                                fallbackUntitledList
                            } else {
                                fallbackUntitledNote
                            }
                        val baseFileName = buildExportFileName(noteWithItems.note.title, fallbackTitle, format)
                        val entryName = uniqueExportZipEntryName(baseFileName, format.extension, usedEntryNames)
                        val exportDocument = noteWithItems.toExportDocument()
                        zipStream.putNextEntry(ZipEntry(entryName))
                        when (format) {
                            NoteExportFormat.MARKDOWN -> {
                                zipStream.write(noteDocumentToMarkdown(exportDocument).toByteArray(Charsets.UTF_8))
                            }
                            NoteExportFormat.PLAIN_TEXT -> {
                                zipStream.write(noteDocumentToPlainText(exportDocument).toByteArray(Charsets.UTF_8))
                            }
                            NoteExportFormat.PDF -> {
                                writeNotePdf(
                                    context = context,
                                    document = exportDocument,
                                    outputStream = zipStream,
                                )
                            }
                        }
                        zipStream.closeEntry()
                        onProgress(index + 1, totalCount)
                    }
                }
                outputStream.flush()
            } ?: return@runCatching false
            true
        }.getOrDefault(false)
    }
