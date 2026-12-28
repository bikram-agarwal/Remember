package dev.bikram.remember.ui.edit

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import android.text.style.UnderlineSpan
import androidx.core.net.toUri
import dev.bikram.remember.data.AppMediaStorage
import dev.bikram.remember.data.NoteKind
import dev.bikram.remember.domain.checklist.EditableItem
import dev.bikram.remember.ui.common.HERO_MASK_ASPECT_RATIO
import dev.bikram.remember.ui.common.HeroFraming
import dev.bikram.remember.ui.common.MarkdownBlockKind
import dev.bikram.remember.ui.common.MarkdownInlineKind
import dev.bikram.remember.ui.common.MarkdownInlineSpan
import dev.bikram.remember.ui.common.formatInlineNoteDate
import dev.bikram.remember.ui.common.normalizeMarkdownLineEndings
import dev.bikram.remember.ui.common.parseMarkdownDateTarget
import dev.bikram.remember.ui.common.parseMarkdownDocument
import dev.bikram.remember.ui.common.parseMarkdownInline
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val PDF_PAGE_WIDTH_PT = 595
private const val PDF_PAGE_HEIGHT_PT = 842
private const val PDF_MARGIN_HORIZONTAL_PT = 48f
private const val PDF_MARGIN_TOP_PT = 48f
private const val PDF_MARGIN_BOTTOM_PT = 48f
private const val PDF_CONTENT_WIDTH_PT = PDF_PAGE_WIDTH_PT - PDF_MARGIN_HORIZONTAL_PT * 2f
private const val PDF_CONTENT_BOTTOM_PT = PDF_PAGE_HEIGHT_PT - PDF_MARGIN_BOTTOM_PT

/**
 * Draw text at 3x font point size under a 1/3 canvas scale so Android's SkPDF backend rasterizes
 * Type 3 color emoji glyphs at ~216 DPI instead of 72 DPI while keeping the exact A4 page geometry
 * and selectable Unicode text.
 */
private const val PDF_TEXT_SCALE = 3f

private const val HERO_PDF_MAX_DECODE_PX = 1280
private const val HERO_PDF_MAX_HEIGHT_PT = 220f
private const val HERO_PDF_CORNER_RADIUS_PT = 12f
private const val HERO_PDF_BOTTOM_SPACING_PT = 16f

private const val COLOR_INK_PRIMARY = 0xFF1A1C1E.toInt()
private const val COLOR_INK_BODY = 0xFF1F2328.toInt()
private const val COLOR_INK_MUTED = 0xFF57606A.toInt()
private const val COLOR_INK_CHECKED = 0xFF6B7280.toInt()
private const val COLOR_INK_LINK = 0xFF1A56DB.toInt()
private const val COLOR_INK_DATE = 0xFF0F4C81.toInt()
private const val COLOR_BG_DATE = 0xFFE8F0FE.toInt()
private const val COLOR_BG_INLINE_CODE = 0xFFECEFF3.toInt()
private const val COLOR_BG_CODE_BLOCK = 0xFFF3F5F8.toInt()
private const val COLOR_BORDER_CODE_BLOCK = 0xFFDDE2E8.toInt()
private const val COLOR_BG_QUOTE = 0xFFF7F9FC.toInt()
private const val COLOR_ACCENT_QUOTE = 0xFF94A3B8.toInt()
private const val COLOR_BG_TAG = 0xFFEEF1F5.toInt()
private const val COLOR_DIVIDER = 0xFFD8DEE4.toInt()
private const val COLOR_CHECKBOX_FILL = 0xFF2563EB.toInt()
private const val COLOR_CHECKBOX_BORDER = 0xFF64748B.toInt()

private const val LINE_SPACING_BODY = 1.32f
private const val LINE_SPACING_CODE = 1.28f
private const val CHECKBOX_SIZE_PT = 10f
private const val CHECKBOX_GAP_PT = 8f
private const val LIST_INDENT_STEP_PT = 18f

/**
 * Renders [document] (including hero image, title, tags, Markdown blocks, or checklist items)
 * directly to a multi-page PDF written to [outputStream].
 */
internal fun writeNotePdf(
    context: Context,
    document: NoteExportDocument,
    outputStream: OutputStream,
    locale: Locale = Locale.getDefault(),
) {
    val pdfDocument = PdfDocument()
    val recordedCheckboxes: List<PdfCheckboxField>
    val rawPdfBytes =
        try {
            val writer = PdfPageWriter(pdfDocument, locale, drawStaticCheckboxes = false)
            writer.drawDocument(context, document)
            writer.finishCurrentPage()
            recordedCheckboxes = writer.recordedCheckboxes()
            if (recordedCheckboxes.isEmpty()) {
                pdfDocument.writeTo(outputStream)
                return
            }
            ByteArrayOutputStream().also { buffer -> pdfDocument.writeTo(buffer) }.toByteArray()
        } finally {
            pdfDocument.close()
        }
    val interactivePdfBytes =
        appendInteractivePdfCheckboxesOrNull(
            pdfBytes = rawPdfBytes,
            checkboxes = recordedCheckboxes,
            pageHeightPt = PDF_PAGE_HEIGHT_PT.toFloat(),
        )
    if (interactivePdfBytes != null) {
        outputStream.write(interactivePdfBytes)
        return
    }
    // Fallback if a future Android PDF backend stops emitting a classic uncompressed xref table.
    val fallbackDocument = PdfDocument()
    try {
        val fallbackWriter = PdfPageWriter(fallbackDocument, locale, drawStaticCheckboxes = true)
        fallbackWriter.drawDocument(context, document)
        fallbackWriter.finishCurrentPage()
        fallbackDocument.writeTo(outputStream)
    } finally {
        fallbackDocument.close()
    }
}

private class PdfPageWriter(
    private val pdfDocument: PdfDocument,
    private val locale: Locale,
    private val drawStaticCheckboxes: Boolean,
) {
    private var currentPageNumber = 0
    private var currentPage: PdfDocument.Page? = null
    private var cursorY = PDF_MARGIN_TOP_PT
    private val checkboxFields = mutableListOf<PdfCheckboxField>()

    fun recordedCheckboxes(): List<PdfCheckboxField> = checkboxFields.toList()

    private val titlePaint =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_INK_PRIMARY
            textSize = 20f * PDF_TEXT_SCALE
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }

    private val heading1Paint =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_INK_PRIMARY
            textSize = 16f * PDF_TEXT_SCALE
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }

    private val heading2Paint =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_INK_PRIMARY
            textSize = 13.5f * PDF_TEXT_SCALE
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }

    private val heading3Paint =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_INK_PRIMARY
            textSize = 12f * PDF_TEXT_SCALE
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }

    private val bodyPaint =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_INK_BODY
            textSize = 11f * PDF_TEXT_SCALE
            typeface = Typeface.SANS_SERIF
        }

    private val checkedBodyPaint =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_INK_CHECKED
            textSize = 11f * PDF_TEXT_SCALE
            typeface = Typeface.SANS_SERIF
        }

    private val detailPaint =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_INK_MUTED
            textSize = 9.5f * PDF_TEXT_SCALE
            typeface = Typeface.SANS_SERIF
        }

    private val quotePaint =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_INK_MUTED
            textSize = 10.5f * PDF_TEXT_SCALE
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.ITALIC)
        }

    private val codePaint =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_INK_BODY
            textSize = 9.5f * PDF_TEXT_SCALE
            typeface = Typeface.MONOSPACE
        }

    private val tagTextPaint =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_INK_MUTED
            textSize = 9.5f * PDF_TEXT_SCALE
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }

    private val listMarkerPaint =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_INK_MUTED
            textSize = 10.5f * PDF_TEXT_SCALE
            typeface = Typeface.SANS_SERIF
        }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    private fun startNewPage(): Canvas {
        finishCurrentPage()
        currentPageNumber += 1
        val pageInfo = PdfDocument.PageInfo.Builder(PDF_PAGE_WIDTH_PT, PDF_PAGE_HEIGHT_PT, currentPageNumber).create()
        val page = pdfDocument.startPage(pageInfo)
        currentPage = page
        cursorY = PDF_MARGIN_TOP_PT
        val canvas = page.canvas
        canvas.drawColor(Color.WHITE)
        return canvas
    }

    private fun activeCanvas(): Canvas = currentPage?.canvas ?: startNewPage()

    private fun remainingHeight(): Float = PDF_CONTENT_BOTTOM_PT - cursorY

    private fun isAtTopOfPage(): Boolean = cursorY <= PDF_MARGIN_TOP_PT + 0.5f

    private fun ensureSpace(requiredHeight: Float) {
        if (!isAtTopOfPage() && cursorY + requiredHeight > PDF_CONTENT_BOTTOM_PT) {
            startNewPage()
        }
    }

    private fun addVerticalSpace(points: Float) {
        if (!isAtTopOfPage()) {
            cursorY = min(PDF_CONTENT_BOTTOM_PT, cursorY + points)
        }
    }

    fun finishCurrentPage() {
        currentPage?.let { page ->
            pdfDocument.finishPage(page)
            currentPage = null
        }
    }

    fun drawDocument(
        context: Context,
        document: NoteExportDocument,
    ) {
        startNewPage()
        val hasHero = drawHeroImageIfPresent(context, document.pictureUri, document.pictureHeroFraming)
        val cleanTitle = document.title.trim()
        val hasTitle = cleanTitle.isNotEmpty()
        if (hasTitle) {
            val titleLayout = buildStaticLayout(cleanTitle, titlePaint, PDF_CONTENT_WIDTH_PT, lineSpacingMultiplier = 1.2f)
            drawStaticLayoutPaginated(titleLayout, PDF_MARGIN_HORIZONTAL_PT)
            addVerticalSpace(6f)
        }
        val cleanTags = document.tags.map(String::trim).filter(String::isNotEmpty)
        if (cleanTags.isNotEmpty()) {
            drawTagPills(cleanTags)
            addVerticalSpace(10f)
        }
        val hasBodyContent =
            when (document.kind) {
                NoteKind.LIST -> document.items.any { item -> item.text.isNotBlank() || item.details.isNotBlank() }
                NoteKind.NOTE -> document.body.isNotBlank()
            }
        if ((hasHero || hasTitle || cleanTags.isNotEmpty()) && hasBodyContent) {
            drawDivider(topSpacing = 4f, bottomSpacing = 12f)
        }
        when (document.kind) {
            NoteKind.LIST -> drawChecklistItems(document.items)
            NoteKind.NOTE -> drawMarkdownBody(document.body)
        }
    }

    private fun drawHeroImageIfPresent(
        context: Context,
        pictureUri: String?,
        pictureHeroFraming: String?,
    ): Boolean {
        if (pictureUri.isNullOrBlank()) return false
        val bitmap = decodeHeroBitmapForPdf(context, pictureUri) ?: return false
        try {
            val bannerWidth = PDF_CONTENT_WIDTH_PT
            val bannerHeight = min(HERO_PDF_MAX_HEIGHT_PT, bannerWidth / HERO_MASK_ASPECT_RATIO)
            ensureSpace(bannerHeight)
            val destRect = RectF(PDF_MARGIN_HORIZONTAL_PT, cursorY, PDF_MARGIN_HORIZONTAL_PT + bannerWidth, cursorY + bannerHeight)
            val framing = HeroFraming.fromJsonString(pictureHeroFraming)
            drawFramedBitmap(activeCanvas(), bitmap, destRect, framing)
            cursorY += bannerHeight + HERO_PDF_BOTTOM_SPACING_PT
            return true
        } finally {
            bitmap.recycle()
        }
    }

    private fun drawFramedBitmap(
        canvas: Canvas,
        bitmap: Bitmap,
        destRect: RectF,
        framing: HeroFraming?,
    ) {
        val containerWidth = destRect.width()
        val containerHeight = destRect.height()
        val imageWidth = bitmap.width.toFloat().coerceAtLeast(1f)
        val imageHeight = bitmap.height.toFloat().coerceAtLeast(1f)
        val containerRatio = containerWidth / containerHeight

        val viewportWidth: Float
        val viewportHeight: Float
        if (framing != null && containerRatio > HERO_MASK_ASPECT_RATIO) {
            viewportWidth = containerWidth
            viewportHeight = containerWidth / HERO_MASK_ASPECT_RATIO
        } else if (framing != null) {
            viewportHeight = containerHeight
            viewportWidth = containerHeight * HERO_MASK_ASPECT_RATIO
        } else {
            viewportWidth = containerWidth
            viewportHeight = containerHeight
        }

        val resolvedFraming = framing?.clamped() ?: HeroFraming()
        val coverScale = max(viewportWidth / imageWidth, viewportHeight / imageHeight)
        val displayScale = coverScale * resolvedFraming.zoom.coerceIn(1f, 8f)
        val scaledWidth = imageWidth * displayScale
        val scaledHeight = imageHeight * displayScale

        val leftUnclamped = containerWidth / 2f - resolvedFraming.focalX * imageWidth * displayScale
        val topUnclamped = containerHeight / 2f - resolvedFraming.focalY * imageHeight * displayScale
        val minLeft = (containerWidth + viewportWidth) / 2f - scaledWidth
        val maxLeft = (containerWidth - viewportWidth) / 2f
        val minTop = (containerHeight + viewportHeight) / 2f - scaledHeight
        val maxTop = (containerHeight - viewportHeight) / 2f

        val offsetLeft =
            if (minLeft <= maxLeft) leftUnclamped.coerceIn(minLeft, maxLeft) else (minLeft + maxLeft) / 2f
        val offsetTop =
            if (minTop <= maxTop) topUnclamped.coerceIn(minTop, maxTop) else (minTop + maxTop) / 2f

        val clipPath = Path().apply { addRoundRect(destRect, HERO_PDF_CORNER_RADIUS_PT, HERO_PDF_CORNER_RADIUS_PT, Path.Direction.CW) }
        val drawRect =
            RectF(
                destRect.left + offsetLeft,
                destRect.top + offsetTop,
                destRect.left + offsetLeft + scaledWidth,
                destRect.top + offsetTop + scaledHeight,
            )
        val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        canvas.save()
        canvas.clipPath(clipPath)
        canvas.drawBitmap(bitmap, null, drawRect, bitmapPaint)
        canvas.restore()

        strokePaint.color = COLOR_DIVIDER
        strokePaint.strokeWidth = 0.75f
        canvas.drawRoundRect(destRect, HERO_PDF_CORNER_RADIUS_PT, HERO_PDF_CORNER_RADIUS_PT, strokePaint)
    }

    private fun drawTagPills(tags: List<String>) {
        val horizontalPadding = 8f
        val pillHeight = 18f
        val pillGapX = 6f
        val pillGapY = 5f
        val rightLimit = PDF_MARGIN_HORIZONTAL_PT + PDF_CONTENT_WIDTH_PT
        var currentX = PDF_MARGIN_HORIZONTAL_PT
        ensureSpace(pillHeight)

        tags.forEach { tag ->
            val label = "#$tag"
            val textWidth = tagTextPaint.measureText(label) / PDF_TEXT_SCALE
            val pillWidth = min(PDF_CONTENT_WIDTH_PT, textWidth + horizontalPadding * 2f)
            if (currentX > PDF_MARGIN_HORIZONTAL_PT && currentX + pillWidth > rightLimit) {
                cursorY += pillHeight + pillGapY
                currentX = PDF_MARGIN_HORIZONTAL_PT
                ensureSpace(pillHeight)
            }
            val canvas = activeCanvas()
            val pillRect = RectF(currentX, cursorY, currentX + pillWidth, cursorY + pillHeight)
            fillPaint.color = COLOR_BG_TAG
            canvas.drawRoundRect(pillRect, pillHeight / 2f, pillHeight / 2f, fillPaint)
            val fontMetrics = tagTextPaint.fontMetrics
            val textHeightPt = (fontMetrics.bottom - fontMetrics.top) / PDF_TEXT_SCALE
            val textBaseline = cursorY + (pillHeight - textHeightPt) / 2f - fontMetrics.top / PDF_TEXT_SCALE
            drawScaledText(canvas, label, currentX + horizontalPadding, textBaseline, tagTextPaint)
            currentX += pillWidth + pillGapX
        }
        cursorY += pillHeight
    }

    private fun drawDivider(
        topSpacing: Float,
        bottomSpacing: Float,
    ) {
        addVerticalSpace(topSpacing)
        ensureSpace(2f)
        strokePaint.color = COLOR_DIVIDER
        strokePaint.strokeWidth = 0.8f
        activeCanvas().drawLine(
            PDF_MARGIN_HORIZONTAL_PT,
            cursorY,
            PDF_MARGIN_HORIZONTAL_PT + PDF_CONTENT_WIDTH_PT,
            cursorY,
            strokePaint,
        )
        cursorY += 1f + bottomSpacing
    }

    private fun drawChecklistItems(items: List<EditableItem>) {
        items.forEach { checklistItem ->
            if (checklistItem.text.isBlank() && checklistItem.details.isBlank()) return@forEach
            val depth = checklistItem.depth.coerceIn(0, 1)
            val indentOffset = depth * LIST_INDENT_STEP_PT
            val textLeft = PDF_MARGIN_HORIZONTAL_PT + indentOffset + CHECKBOX_SIZE_PT + CHECKBOX_GAP_PT
            val textWidth = (PDF_CONTENT_WIDTH_PT - indentOffset - CHECKBOX_SIZE_PT - CHECKBOX_GAP_PT).coerceAtLeast(80f)
            val itemPaint = if (checklistItem.checked) checkedBodyPaint else bodyPaint
            val styledText =
                buildPdfInlineSpannable(
                    source = checklistItem.text.trim(),
                    locale = locale,
                    strikethroughAll = checklistItem.checked,
                )
            val textLayout = buildStaticLayout(styledText, itemPaint, textWidth, LINE_SPACING_BODY)

            val firstLineHeight = if (textLayout.lineCount > 0) textLayout.lineBottomPt(0) else CHECKBOX_SIZE_PT
            ensureSpace(max(firstLineHeight, CHECKBOX_SIZE_PT))
            val checkboxLeft = PDF_MARGIN_HORIZONTAL_PT + indentOffset
            val checkboxTop = cursorY + max(0f, (firstLineHeight - CHECKBOX_SIZE_PT) / 2f)
            drawAndRecordCheckbox(checkboxLeft, checkboxTop, checklistItem.checked)
            drawStaticLayoutPaginated(textLayout, textLeft)

            if (checklistItem.details.isNotBlank()) {
                checklistItem.details.normalizeMarkdownLineEndings().lines().forEach { detailLine ->
                    val trimmedDetail = detailLine.trim()
                    if (trimmedDetail.isNotEmpty()) {
                        val detailSpannable = buildPdfInlineSpannable(trimmedDetail, locale, strikethroughAll = false)
                        val detailLayout = buildStaticLayout(detailSpannable, detailPaint, textWidth, 1.25f)
                        addVerticalSpace(2f)
                        drawStaticLayoutPaginated(detailLayout, textLeft)
                    }
                }
            }
            addVerticalSpace(6f)
        }
    }

    private fun drawMarkdownBody(markdown: String) {
        if (markdown.isEmpty()) return
        val normalized = markdown.normalizeMarkdownLineEndings()
        val parsed = parseMarkdownDocument(normalized)
        val lines = parsed.lines
        var lineIndex = 0

        while (lineIndex < lines.size) {
            val lineSyntax = lines[lineIndex]
            when (lineSyntax.kind) {
                MarkdownBlockKind.CodeFence -> {
                    val codeLines = mutableListOf<String>()
                    lineIndex += 1
                    while (lineIndex < lines.size && lines[lineIndex].kind != MarkdownBlockKind.CodeFence) {
                        codeLines += normalized.substring(lines[lineIndex].contentStart, lines[lineIndex].end)
                        lineIndex += 1
                    }
                    if (lineIndex < lines.size && lines[lineIndex].kind == MarkdownBlockKind.CodeFence) {
                        lineIndex += 1
                    }
                    drawCodeBlock(codeLines)
                }
                MarkdownBlockKind.Quote -> {
                    val quoteLines = mutableListOf<String>()
                    while (lineIndex < lines.size && lines[lineIndex].kind == MarkdownBlockKind.Quote) {
                        quoteLines += normalized.substring(lines[lineIndex].contentStart, lines[lineIndex].end)
                        lineIndex += 1
                    }
                    drawQuoteBlock(quoteLines)
                }
                MarkdownBlockKind.Rule -> {
                    drawDivider(topSpacing = 8f, bottomSpacing = 10f)
                    lineIndex += 1
                }
                MarkdownBlockKind.Heading -> {
                    val content = normalized.substring(lineSyntax.contentStart, lineSyntax.end)
                    drawHeading(content, lineSyntax.headingLevel)
                    lineIndex += 1
                }
                MarkdownBlockKind.Checklist -> {
                    val content = normalized.substring(lineSyntax.contentStart, lineSyntax.end)
                    drawMarkdownChecklistLine(content, lineSyntax.indent, lineSyntax.checked)
                    lineIndex += 1
                }
                MarkdownBlockKind.Bullet -> {
                    val content = normalized.substring(lineSyntax.contentStart, lineSyntax.end)
                    drawMarkdownBulletLine(content, lineSyntax.indent)
                    lineIndex += 1
                }
                MarkdownBlockKind.Numbered -> {
                    val content = normalized.substring(lineSyntax.contentStart, lineSyntax.end)
                    drawMarkdownNumberedLine(content, lineSyntax.indent, lineSyntax.number)
                    lineIndex += 1
                }
                MarkdownBlockKind.Code -> {
                    val content = normalized.substring(lineSyntax.contentStart, lineSyntax.end)
                    drawCodeBlock(listOf(content))
                    lineIndex += 1
                }
                MarkdownBlockKind.Plain -> {
                    val content = normalized.substring(lineSyntax.contentStart, lineSyntax.end)
                    if (content.isBlank()) {
                        addVerticalSpace(7f)
                    } else {
                        val styled = buildPdfInlineSpannable(content, locale, strikethroughAll = false)
                        val layout = buildStaticLayout(styled, bodyPaint, PDF_CONTENT_WIDTH_PT, LINE_SPACING_BODY)
                        drawStaticLayoutPaginated(layout, PDF_MARGIN_HORIZONTAL_PT)
                        addVerticalSpace(3f)
                    }
                    lineIndex += 1
                }
            }
        }
    }

    private fun drawHeading(
        content: String,
        level: Int,
    ) {
        val paint =
            when (level) {
                1 -> heading1Paint
                2 -> heading2Paint
                else -> heading3Paint
            }
        val topSpacing =
            when (level) {
                1 -> 12f
                2 -> 10f
                else -> 8f
            }
        addVerticalSpace(topSpacing)
        val styled = buildPdfInlineSpannable(content, locale, strikethroughAll = false)
        val layout = buildStaticLayout(styled, paint, PDF_CONTENT_WIDTH_PT, lineSpacingMultiplier = 1.22f)
        // Keep headings paired with at least one following line of body text.
        ensureSpace(layout.heightPt() + 24f)
        drawStaticLayoutPaginated(layout, PDF_MARGIN_HORIZONTAL_PT)
        addVerticalSpace(5f)
    }

    private fun drawMarkdownChecklistLine(
        content: String,
        indent: String,
        checked: Boolean,
    ) {
        val indentLevel = indentLevelOf(indent)
        val indentOffset = indentLevel * LIST_INDENT_STEP_PT
        val textLeft = PDF_MARGIN_HORIZONTAL_PT + indentOffset + CHECKBOX_SIZE_PT + CHECKBOX_GAP_PT
        val textWidth = (PDF_CONTENT_WIDTH_PT - indentOffset - CHECKBOX_SIZE_PT - CHECKBOX_GAP_PT).coerceAtLeast(80f)
        val paint = if (checked) checkedBodyPaint else bodyPaint
        val styled = buildPdfInlineSpannable(content, locale, strikethroughAll = checked)
        val layout = buildStaticLayout(styled, paint, textWidth, LINE_SPACING_BODY)
        val firstLineHeight = if (layout.lineCount > 0) layout.lineBottomPt(0) else CHECKBOX_SIZE_PT
        ensureSpace(max(firstLineHeight, CHECKBOX_SIZE_PT))
        val checkboxLeft = PDF_MARGIN_HORIZONTAL_PT + indentOffset
        val checkboxTop = cursorY + max(0f, (firstLineHeight - CHECKBOX_SIZE_PT) / 2f)
        drawAndRecordCheckbox(checkboxLeft, checkboxTop, checked)
        drawStaticLayoutPaginated(layout, textLeft)
        addVerticalSpace(4f)
    }

    private fun drawMarkdownBulletLine(
        content: String,
        indent: String,
    ) {
        val indentLevel = indentLevelOf(indent)
        val indentOffset = indentLevel * LIST_INDENT_STEP_PT
        val markerWidth = 14f
        val textLeft = PDF_MARGIN_HORIZONTAL_PT + indentOffset + markerWidth
        val textWidth = (PDF_CONTENT_WIDTH_PT - indentOffset - markerWidth).coerceAtLeast(80f)
        val styled = buildPdfInlineSpannable(content, locale, strikethroughAll = false)
        val layout = buildStaticLayout(styled, bodyPaint, textWidth, LINE_SPACING_BODY)
        val firstLineHeight = if (layout.lineCount > 0) layout.lineBottomPt(0) else 14f
        ensureSpace(firstLineHeight)
        fillPaint.color = COLOR_INK_MUTED
        val dotCenterX = PDF_MARGIN_HORIZONTAL_PT + indentOffset + 5f
        val dotCenterY = cursorY + firstLineHeight * 0.45f
        activeCanvas().drawCircle(dotCenterX, dotCenterY, 2.2f, fillPaint)
        drawStaticLayoutPaginated(layout, textLeft)
        addVerticalSpace(3f)
    }

    private fun drawMarkdownNumberedLine(
        content: String,
        indent: String,
        number: String,
    ) {
        val indentLevel = indentLevelOf(indent)
        val indentOffset = indentLevel * LIST_INDENT_STEP_PT
        val markerText = "$number."
        val markerWidth = max(18f, listMarkerPaint.measureText(markerText) / PDF_TEXT_SCALE + 6f)
        val textLeft = PDF_MARGIN_HORIZONTAL_PT + indentOffset + markerWidth
        val textWidth = (PDF_CONTENT_WIDTH_PT - indentOffset - markerWidth).coerceAtLeast(80f)
        val styled = buildPdfInlineSpannable(content, locale, strikethroughAll = false)
        val layout = buildStaticLayout(styled, bodyPaint, textWidth, LINE_SPACING_BODY)
        val firstLineHeight = if (layout.lineCount > 0) layout.lineBottomPt(0) else 14f
        ensureSpace(firstLineHeight)
        val baseline = cursorY + if (layout.lineCount > 0) layout.lineBaselinePt(0) else 11f
        drawScaledText(activeCanvas(), markerText, PDF_MARGIN_HORIZONTAL_PT + indentOffset, baseline, listMarkerPaint)
        drawStaticLayoutPaginated(layout, textLeft)
        addVerticalSpace(3f)
    }

    private fun drawQuoteBlock(quoteLines: List<String>) {
        if (quoteLines.isEmpty()) return
        addVerticalSpace(4f)
        val barWidth = 2.5f
        val paddingHorizontal = 10f
        val paddingVertical = 5f
        val textLeft = PDF_MARGIN_HORIZONTAL_PT + barWidth + paddingHorizontal
        val textWidth = (PDF_CONTENT_WIDTH_PT - barWidth - paddingHorizontal * 2f).coerceAtLeast(80f)

        val joined = SpannableStringBuilder()
        quoteLines.forEachIndexed { lineIndex, quoteLine ->
            if (lineIndex > 0) joined.append('\n')
            joined.append(buildPdfInlineSpannable(quoteLine, locale, strikethroughAll = false))
        }
        val layout = buildStaticLayout(joined, quotePaint, textWidth, LINE_SPACING_BODY)

        var lineStart = 0
        while (lineStart < layout.lineCount) {
            val minNeeded = (layout.lineBottomPt(lineStart) - layout.lineTopPt(lineStart)) + paddingVertical * 2f
            ensureSpace(minNeeded)
            val availableTextHeight = (remainingHeight() - paddingVertical * 2f).coerceAtLeast(1f)
            val chunkTopPt = layout.lineTopPt(lineStart)
            var lineEnd = lineStart + 1
            while (lineEnd < layout.lineCount &&
                (layout.lineBottomPt(lineEnd) - chunkTopPt) <= availableTextHeight
            ) {
                lineEnd += 1
            }
            val chunkHeight = layout.lineBottomPt(lineEnd - 1) - chunkTopPt
            val boxTop = cursorY
            val boxBottom = cursorY + chunkHeight + paddingVertical * 2f
            val canvas = activeCanvas()
            val backgroundRect = RectF(PDF_MARGIN_HORIZONTAL_PT, boxTop, PDF_MARGIN_HORIZONTAL_PT + PDF_CONTENT_WIDTH_PT, boxBottom)
            fillPaint.color = COLOR_BG_QUOTE
            canvas.drawRoundRect(backgroundRect, 4f, 4f, fillPaint)
            fillPaint.color = COLOR_ACCENT_QUOTE
            val barRect = RectF(PDF_MARGIN_HORIZONTAL_PT, boxTop, PDF_MARGIN_HORIZONTAL_PT + barWidth, boxBottom)
            canvas.drawRoundRect(barRect, barWidth / 2f, barWidth / 2f, fillPaint)

            drawLayoutSlice(
                canvas = canvas,
                layout = layout,
                drawLeft = textLeft,
                drawTop = boxTop + paddingVertical,
                sliceTopPt = chunkTopPt,
                sliceBottomPt = layout.lineBottomPt(lineEnd - 1),
            )
            cursorY = boxBottom
            lineStart = lineEnd
            if (lineStart < layout.lineCount) {
                startNewPage()
            }
        }
        addVerticalSpace(6f)
    }

    private fun drawCodeBlock(codeLines: List<String>) {
        if (codeLines.isEmpty()) return
        addVerticalSpace(4f)
        val paddingHorizontal = 10f
        val paddingVertical = 8f
        val textLeft = PDF_MARGIN_HORIZONTAL_PT + paddingHorizontal
        val textWidth = (PDF_CONTENT_WIDTH_PT - paddingHorizontal * 2f).coerceAtLeast(80f)
        val joinedCode = codeLines.joinToString("\n").ifEmpty { " " }
        val layout = buildStaticLayout(joinedCode, codePaint, textWidth, LINE_SPACING_CODE)

        var lineStart = 0
        while (lineStart < layout.lineCount) {
            val minNeeded = (layout.lineBottomPt(lineStart) - layout.lineTopPt(lineStart)) + paddingVertical * 2f
            ensureSpace(minNeeded)
            val availableTextHeight = (remainingHeight() - paddingVertical * 2f).coerceAtLeast(1f)
            val chunkTopPt = layout.lineTopPt(lineStart)
            var lineEnd = lineStart + 1
            while (lineEnd < layout.lineCount &&
                (layout.lineBottomPt(lineEnd) - chunkTopPt) <= availableTextHeight
            ) {
                lineEnd += 1
            }
            val chunkHeight = layout.lineBottomPt(lineEnd - 1) - chunkTopPt
            val boxTop = cursorY
            val boxBottom = cursorY + chunkHeight + paddingVertical * 2f
            val canvas = activeCanvas()
            val boxRect = RectF(PDF_MARGIN_HORIZONTAL_PT, boxTop, PDF_MARGIN_HORIZONTAL_PT + PDF_CONTENT_WIDTH_PT, boxBottom)
            fillPaint.color = COLOR_BG_CODE_BLOCK
            canvas.drawRoundRect(boxRect, 6f, 6f, fillPaint)
            strokePaint.color = COLOR_BORDER_CODE_BLOCK
            strokePaint.strokeWidth = 0.75f
            canvas.drawRoundRect(boxRect, 6f, 6f, strokePaint)

            drawLayoutSlice(
                canvas = canvas,
                layout = layout,
                drawLeft = textLeft,
                drawTop = boxTop + paddingVertical,
                sliceTopPt = chunkTopPt,
                sliceBottomPt = layout.lineBottomPt(lineEnd - 1),
            )
            cursorY = boxBottom
            lineStart = lineEnd
            if (lineStart < layout.lineCount) {
                startNewPage()
            }
        }
        addVerticalSpace(7f)
    }

    private fun drawAndRecordCheckbox(
        left: Float,
        top: Float,
        checked: Boolean,
    ) {
        if (drawStaticCheckboxes) {
            drawCheckbox(activeCanvas(), left, top, checked)
        }
        checkboxFields +=
            PdfCheckboxField(
                pageIndex = (currentPageNumber - 1).coerceAtLeast(0),
                leftPt = left,
                topPt = top,
                sizePt = CHECKBOX_SIZE_PT,
                checked = checked,
            )
    }

    private fun drawCheckbox(
        canvas: Canvas,
        left: Float,
        top: Float,
        checked: Boolean,
    ) {
        val boxRect = RectF(left, top, left + CHECKBOX_SIZE_PT, top + CHECKBOX_SIZE_PT)
        if (checked) {
            fillPaint.color = COLOR_CHECKBOX_FILL
            canvas.drawRoundRect(boxRect, 2.5f, 2.5f, fillPaint)
            strokePaint.color = Color.WHITE
            strokePaint.strokeWidth = 1.4f
            strokePaint.strokeCap = Paint.Cap.ROUND
            strokePaint.strokeJoin = Paint.Join.ROUND
            val checkPath =
                Path().apply {
                    moveTo(left + CHECKBOX_SIZE_PT * 0.24f, top + CHECKBOX_SIZE_PT * 0.52f)
                    lineTo(left + CHECKBOX_SIZE_PT * 0.43f, top + CHECKBOX_SIZE_PT * 0.72f)
                    lineTo(left + CHECKBOX_SIZE_PT * 0.78f, top + CHECKBOX_SIZE_PT * 0.30f)
                }
            canvas.drawPath(checkPath, strokePaint)
        } else {
            strokePaint.color = COLOR_CHECKBOX_BORDER
            strokePaint.strokeWidth = 1.15f
            canvas.drawRoundRect(boxRect, 2.5f, 2.5f, strokePaint)
        }
    }

    private fun drawStaticLayoutPaginated(
        layout: StaticLayout,
        drawLeft: Float,
    ) {
        if (layout.lineCount == 0) return
        val layoutHeightPt = layout.heightPt()
        if (cursorY + layoutHeightPt <= PDF_CONTENT_BOTTOM_PT) {
            drawScaledLayout(activeCanvas(), layout, drawLeft, cursorY)
            cursorY += layoutHeightPt
            return
        }
        val fullPageHeight = PDF_CONTENT_BOTTOM_PT - PDF_MARGIN_TOP_PT
        if (!isAtTopOfPage() && layoutHeightPt <= fullPageHeight) {
            startNewPage()
            drawScaledLayout(activeCanvas(), layout, drawLeft, cursorY)
            cursorY += layoutHeightPt
            return
        }
        var lineStart = 0
        while (lineStart < layout.lineCount) {
            val firstLineHeight = layout.lineBottomPt(lineStart) - layout.lineTopPt(lineStart)
            ensureSpace(firstLineHeight)
            val availableHeight = remainingHeight().coerceAtLeast(firstLineHeight)
            val sliceTopPt = layout.lineTopPt(lineStart)
            var lineEnd = lineStart + 1
            while (lineEnd < layout.lineCount &&
                (layout.lineBottomPt(lineEnd) - sliceTopPt) <= availableHeight
            ) {
                lineEnd += 1
            }
            val sliceBottomPt = layout.lineBottomPt(lineEnd - 1)
            drawLayoutSlice(
                canvas = activeCanvas(),
                layout = layout,
                drawLeft = drawLeft,
                drawTop = cursorY,
                sliceTopPt = sliceTopPt,
                sliceBottomPt = sliceBottomPt,
            )
            cursorY += (sliceBottomPt - sliceTopPt)
            lineStart = lineEnd
            if (lineStart < layout.lineCount) {
                startNewPage()
            }
        }
    }

    private fun drawScaledLayout(
        canvas: Canvas,
        layout: StaticLayout,
        drawLeft: Float,
        drawTop: Float,
    ) {
        canvas.save()
        canvas.translate(drawLeft, drawTop)
        canvas.scale(1f / PDF_TEXT_SCALE, 1f / PDF_TEXT_SCALE)
        layout.draw(canvas)
        canvas.restore()
    }

    private fun drawScaledText(
        canvas: Canvas,
        text: String,
        drawLeft: Float,
        baselineY: Float,
        paint: TextPaint,
    ) {
        canvas.save()
        canvas.translate(drawLeft, baselineY)
        canvas.scale(1f / PDF_TEXT_SCALE, 1f / PDF_TEXT_SCALE)
        canvas.drawText(text, 0f, 0f, paint)
        canvas.restore()
    }

    private fun drawLayoutSlice(
        canvas: Canvas,
        layout: StaticLayout,
        drawLeft: Float,
        drawTop: Float,
        sliceTopPt: Float,
        sliceBottomPt: Float,
    ) {
        val sliceHeightPt = sliceBottomPt - sliceTopPt
        canvas.save()
        canvas.clipRect(drawLeft, drawTop, drawLeft + layout.widthPt(), drawTop + sliceHeightPt)
        canvas.translate(drawLeft, drawTop - sliceTopPt)
        canvas.scale(1f / PDF_TEXT_SCALE, 1f / PDF_TEXT_SCALE)
        layout.draw(canvas)
        canvas.restore()
    }

    private fun buildStaticLayout(
        text: CharSequence,
        paint: TextPaint,
        widthPt: Float,
        lineSpacingMultiplier: Float,
    ): StaticLayout =
        StaticLayout.Builder
            .obtain(text, 0, text.length, paint, (widthPt * PDF_TEXT_SCALE).roundToInt().coerceAtLeast(1))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(0f, lineSpacingMultiplier)
            .setIncludePad(false)
            .build()

    private fun StaticLayout.heightPt(): Float = height / PDF_TEXT_SCALE

    private fun StaticLayout.widthPt(): Float = width / PDF_TEXT_SCALE

    private fun StaticLayout.lineTopPt(lineIndex: Int): Float = getLineTop(lineIndex) / PDF_TEXT_SCALE

    private fun StaticLayout.lineBottomPt(lineIndex: Int): Float = getLineBottom(lineIndex) / PDF_TEXT_SCALE

    private fun StaticLayout.lineBaselinePt(lineIndex: Int): Float = getLineBaseline(lineIndex) / PDF_TEXT_SCALE

    private fun indentLevelOf(whitespace: String): Int {
        val spaces = whitespace.sumOf { character -> if (character == '\t') 2 else 1 }
        return (spaces / 2).coerceIn(0, 3)
    }
}

private fun decodeHeroBitmapForPdf(
    context: Context,
    pictureUri: String,
): Bitmap? =
    runCatching {
        val appFile = AppMediaStorage.appStoredFileForUri(context, pictureUri)?.takeIf(File::isFile)
        val source =
            if (appFile != null) {
                ImageDecoder.createSource(appFile)
            } else {
                val parsedUri = pictureUri.toUri()
                if (parsedUri.scheme == "file" && parsedUri.path != null) {
                    val directFile = File(parsedUri.path!!)
                    if (directFile.isFile) {
                        ImageDecoder.createSource(directFile)
                    } else {
                        return@runCatching null
                    }
                } else {
                    ImageDecoder.createSource(context.contentResolver, parsedUri)
                }
            }
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val originalWidth = info.size.width
            val originalHeight = info.size.height
            val longestSide = max(originalWidth, originalHeight)
            if (longestSide > HERO_PDF_MAX_DECODE_PX) {
                val scale = HERO_PDF_MAX_DECODE_PX.toFloat() / longestSide.toFloat()
                val targetWidth = (originalWidth * scale).roundToInt().coerceAtLeast(1)
                val targetHeight = (originalHeight * scale).roundToInt().coerceAtLeast(1)
                decoder.setTargetSize(targetWidth, targetHeight)
            }
        }
    }.getOrNull()

internal fun buildPdfInlineSpannable(
    source: String,
    locale: Locale = Locale.getDefault(),
    strikethroughAll: Boolean = false,
): SpannableStringBuilder {
    val builder = SpannableStringBuilder()
    if (source.isNotEmpty()) {
        val spans = parseMarkdownInline(source)
        if (spans.isEmpty()) {
            builder.append(source)
        } else {
            appendPdfInlineRange(
                source = source,
                rangeStart = 0,
                rangeEnd = source.length,
                spans = spans,
                locale = locale,
                target = builder,
            )
        }
    }
    if (strikethroughAll && builder.isNotEmpty()) {
        builder.setSpan(StrikethroughSpan(), 0, builder.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
    return builder
}

private fun appendPdfInlineRange(
    source: String,
    rangeStart: Int,
    rangeEnd: Int,
    spans: List<MarkdownInlineSpan>,
    locale: Locale,
    target: SpannableStringBuilder,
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
        val contentStart = target.length
        when (nextSpan.kind) {
            MarkdownInlineKind.Code -> {
                target.append(source, nextSpan.openEnd, nextSpan.closeStart)
                val contentEnd = target.length
                if (contentEnd > contentStart) {
                    target.setSpan(TypefaceSpan("monospace"), contentStart, contentEnd, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                    target.setSpan(BackgroundColorSpan(COLOR_BG_INLINE_CODE), contentStart, contentEnd, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                    target.setSpan(RelativeSizeSpan(0.92f), contentStart, contentEnd, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
            MarkdownInlineKind.Date -> {
                val parsedDate = parseMarkdownDateTarget(nextSpan.url.orEmpty())
                if (parsedDate != null) {
                    target.append(' ').append(formatInlineNoteDate(parsedDate, locale)).append(' ')
                    val contentEnd = target.length
                    target.setSpan(ForegroundColorSpan(COLOR_INK_DATE), contentStart, contentEnd, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                    target.setSpan(BackgroundColorSpan(COLOR_BG_DATE), contentStart, contentEnd, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                    target.setSpan(StyleSpan(Typeface.BOLD), contentStart, contentEnd, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                    target.setSpan(RelativeSizeSpan(0.92f), contentStart, contentEnd, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                } else {
                    appendPdfInlineRange(source, nextSpan.openEnd, nextSpan.closeStart, spans, locale, target)
                }
            }
            MarkdownInlineKind.Link -> {
                appendPdfInlineRange(source, nextSpan.openEnd, nextSpan.closeStart, spans, locale, target)
                val contentEnd = target.length
                if (contentEnd > contentStart) {
                    target.setSpan(ForegroundColorSpan(COLOR_INK_LINK), contentStart, contentEnd, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                    target.setSpan(UnderlineSpan(), contentStart, contentEnd, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
            MarkdownInlineKind.Bold -> {
                appendPdfInlineRange(source, nextSpan.openEnd, nextSpan.closeStart, spans, locale, target)
                applyPdfSpan(target, StyleSpan(Typeface.BOLD), contentStart)
            }
            MarkdownInlineKind.Italic -> {
                appendPdfInlineRange(source, nextSpan.openEnd, nextSpan.closeStart, spans, locale, target)
                applyPdfSpan(target, StyleSpan(Typeface.ITALIC), contentStart)
            }
            MarkdownInlineKind.BoldItalic -> {
                appendPdfInlineRange(source, nextSpan.openEnd, nextSpan.closeStart, spans, locale, target)
                applyPdfSpan(target, StyleSpan(Typeface.BOLD_ITALIC), contentStart)
            }
            MarkdownInlineKind.Underline -> {
                appendPdfInlineRange(source, nextSpan.openEnd, nextSpan.closeStart, spans, locale, target)
                applyPdfSpan(target, UnderlineSpan(), contentStart)
            }
            MarkdownInlineKind.Strikethrough -> {
                appendPdfInlineRange(source, nextSpan.openEnd, nextSpan.closeStart, spans, locale, target)
                applyPdfSpan(target, StrikethroughSpan(), contentStart)
            }
        }
        cursor = nextSpan.closeEnd
    }
}

private fun applyPdfSpan(
    target: SpannableStringBuilder,
    span: Any,
    contentStart: Int,
) {
    if (target.length > contentStart) {
        target.setSpan(span, contentStart, target.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
}
