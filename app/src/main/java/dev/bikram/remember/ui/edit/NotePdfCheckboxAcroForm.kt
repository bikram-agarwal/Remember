package dev.bikram.remember.ui.edit

import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.TreeMap

internal data class PdfCheckboxField(
    val pageIndex: Int,
    val leftPt: Float,
    val topPt: Float,
    val sizePt: Float,
    val checked: Boolean,
)

private const val CHECKBOX_APPEARANCE_PAD_PT = 0.6f
private const val CHECKBOX_BASE_SIZE_PT = 10f
private const val CHECKBOX_CORNER_RADIUS_PT = 2.5f
private const val BEZIER_CIRCLE_KAPPA = 0.55228475f

private val STARTXREF_REGEX = Regex("""startxref\s+(\d+)\s+%%EOF""")
private val TRAILER_SIZE_REGEX = Regex("""/Size\s+(\d+)""")
private val TRAILER_ROOT_REGEX = Regex("""/Root\s+(\d+)\s+0\s+R""")
private val TRAILER_INFO_REGEX = Regex("""/Info\s+(\d+)\s+0\s+R""")
private val PAGES_REF_REGEX = Regex("""/Pages\s+(\d+)\s+0\s+R""")
private val KIDS_ARRAY_REGEX = Regex("""/Kids\s*\[([^]]*)]""")
private val INDIRECT_REF_REGEX = Regex("""(\d+)\s+0\s+R""")
private val PAGE_TYPE_REGEX = Regex("""/Type\s*/Page(?![a-zA-Z])""")
private val INLINE_ANNOTS_REGEX = Regex("""/Annots\s*\[([^]]*)]""")

/**
 * Appends a PDF 1.4 incremental update (ISO 32000-1 §7.5.6) that adds real interactive AcroForm
 * checkbox widgets (`/FT /Btn`) with custom rounded vector appearance streams (`/AP /N /Yes` and
 * `/Off`) on top of an [android.graphics.pdf.PdfDocument] byte stream.
 *
 * If [pdfBytes] does not contain a classic uncompressed xref table or expected catalog/page
 * dictionaries, returns [pdfBytes] untouched so export never fails or corrupts a document.
 */
internal fun appendInteractivePdfCheckboxes(
    pdfBytes: ByteArray,
    checkboxes: List<PdfCheckboxField>,
    pageHeightPt: Float,
): ByteArray = appendInteractivePdfCheckboxesOrNull(pdfBytes, checkboxes, pageHeightPt) ?: pdfBytes

/**
 * Returns the incrementally-updated PDF bytes with interactive AcroForm checkboxes, or `null` if
 * [pdfBytes] does not use a classic uncompressed xref table so the caller can fall back to static
 * canvas-drawn checkboxes.
 */
internal fun appendInteractivePdfCheckboxesOrNull(
    pdfBytes: ByteArray,
    checkboxes: List<PdfCheckboxField>,
    pageHeightPt: Float,
): ByteArray? {
    if (checkboxes.isEmpty()) return pdfBytes
    val pdfText = String(pdfBytes, Charsets.ISO_8859_1)
    val parsed = parseClassicPdfStructure(pdfText) ?: return null
    if (checkboxes.any { field -> field.pageIndex !in parsed.pageObjIds.indices }) {
        return null
    }

    val incremental = ByteArrayOutputStream()
    val updatedOffsets = TreeMap<Int, Int>()
    var nextObjId = parsed.originalSize

    fun writeAscii(text: String) {
        incremental.write(text.toByteArray(Charsets.ISO_8859_1))
    }

    fun writeIndirectObject(
        objId: Int,
        body: String,
    ) {
        updatedOffsets[objId] = pdfBytes.size + incremental.size()
        writeAscii("$objId 0 obj\n$body\nendobj\n")
    }

    writeAscii("\n")

    val yesApObjId = nextObjId++
    val offApObjId = nextObjId++
    writeIndirectObject(yesApObjId, buildCheckboxAppearanceObject(checked = true))
    writeIndirectObject(offApObjId, buildCheckboxAppearanceObject(checked = false))

    val allWidgetObjIds = mutableListOf<Int>()
    val widgetsByPage = LinkedHashMap<Int, MutableList<Int>>()

    checkboxes.forEachIndexed { index, field ->
        val widgetObjId = nextObjId++
        val pageObjId = parsed.pageObjIds[field.pageIndex]
        val rectLeft = field.leftPt - CHECKBOX_APPEARANCE_PAD_PT
        val rectRight = field.leftPt + field.sizePt + CHECKBOX_APPEARANCE_PAD_PT
        val rectTop = pageHeightPt - (field.topPt - CHECKBOX_APPEARANCE_PAD_PT)
        val rectBottom = pageHeightPt - (field.topPt + field.sizePt + CHECKBOX_APPEARANCE_PAD_PT)
        val stateName = if (field.checked) "/Yes" else "/Off"
        val rectString =
            "[${pdfNum(rectLeft)} ${pdfNum(rectBottom)} ${pdfNum(rectRight)} ${pdfNum(rectTop)}]"
        val widgetDict =
            "<< /Type /Annot /Subtype /Widget /FT /Btn /Ff 0 /T (cb_$index) " +
                "/Rect $rectString /Border [0 0 0] /BS << /W 0 >> /P $pageObjId 0 R /F 4 " +
                "/V $stateName /AS $stateName /MK << >> " +
                "/AP << /N << /Yes $yesApObjId 0 R /Off $offApObjId 0 R >> >> >>"
        writeIndirectObject(widgetObjId, widgetDict)
        allWidgetObjIds += widgetObjId
        widgetsByPage.getOrPut(field.pageIndex) { mutableListOf() } += widgetObjId
    }

    widgetsByPage.forEach { (pageIndex, widgetIds) ->
        val pageObjId = parsed.pageObjIds[pageIndex]
        val originalPageDict = parsed.pageDicts[pageObjId] ?: return null
        val refs = widgetIds.joinToString(" ") { id -> "$id 0 R" }
        val updatedPageDict = injectAnnotsIntoPageDict(originalPageDict, refs) ?: return null
        writeIndirectObject(pageObjId, updatedPageDict)
    }

    val allFieldRefs = allWidgetObjIds.joinToString(" ") { id -> "$id 0 R" }
    val updatedCatalogDict = injectAcroFormIntoCatalogDict(parsed.catalogDict, allFieldRefs) ?: return null
    writeIndirectObject(parsed.catalogObjId, updatedCatalogDict)

    val newXrefOffset = pdfBytes.size + incremental.size()
    writeAscii(buildIncrementalXrefTable(updatedOffsets))
    val infoEntry = parsed.infoObjId?.let { id -> " /Info $id 0 R" }.orEmpty()
    writeAscii(
        "trailer\n<< /Size $nextObjId /Root ${parsed.catalogObjId} 0 R$infoEntry " +
            "/Prev ${parsed.prevXrefOffset} >>\nstartxref\n$newXrefOffset\n%%EOF\n",
    )

    val combined = ByteArray(pdfBytes.size + incremental.size())
    System.arraycopy(pdfBytes, 0, combined, 0, pdfBytes.size)
    val delta = incremental.toByteArray()
    System.arraycopy(delta, 0, combined, pdfBytes.size, delta.size)
    return combined
}

private data class ParsedClassicPdf(
    val prevXrefOffset: Int,
    val originalSize: Int,
    val catalogObjId: Int,
    val infoObjId: Int?,
    val catalogDict: String,
    val pageObjIds: List<Int>,
    val pageDicts: Map<Int, String>,
)

private fun parseClassicPdfStructure(pdfText: String): ParsedClassicPdf? {
    val tailStart = (pdfText.length - 1024).coerceAtLeast(0)
    val startXrefMatch = STARTXREF_REGEX.findAll(pdfText, tailStart).lastOrNull() ?: return null
    val prevXrefOffset = startXrefMatch.groupValues[1].toIntOrNull() ?: return null
    if (prevXrefOffset < 0 || prevXrefOffset >= pdfText.length) return null
    if (!pdfText.startsWith("xref", prevXrefOffset)) return null

    val trailerIndex = pdfText.indexOf("trailer", prevXrefOffset)
    if (trailerIndex < 0) return null
    val objectOffsets = parseClassicXrefOffsets(pdfText.substring(prevXrefOffset, trailerIndex))
    val trailerDict = extractDictionaryAt(pdfText, trailerIndex) ?: return null
    val originalSize = findFirstIntGroup(TRAILER_SIZE_REGEX, trailerDict) ?: return null
    val catalogObjId = findFirstIntGroup(TRAILER_ROOT_REGEX, trailerDict) ?: return null
    val infoObjId = findFirstIntGroup(TRAILER_INFO_REGEX, trailerDict)

    val catalogOffset = objectOffsets[catalogObjId] ?: return null
    val catalogDict = extractDictionaryAt(pdfText, catalogOffset) ?: return null
    val pagesRootId = findFirstIntGroup(PAGES_REF_REGEX, catalogDict) ?: return null

    val pageObjIds = mutableListOf<Int>()
    val pageDicts = LinkedHashMap<Int, String>()
    val visited = HashSet<Int>()
    collectPageObjects(
        pdfText = pdfText,
        objectOffsets = objectOffsets,
        nodeId = pagesRootId,
        visited = visited,
        pageObjIds = pageObjIds,
        pageDicts = pageDicts,
    )
    if (pageObjIds.isEmpty()) return null

    return ParsedClassicPdf(
        prevXrefOffset = prevXrefOffset,
        originalSize = originalSize,
        catalogObjId = catalogObjId,
        infoObjId = infoObjId,
        catalogDict = catalogDict,
        pageObjIds = pageObjIds,
        pageDicts = pageDicts,
    )
}

private fun findFirstIntGroup(
    regex: Regex,
    text: String,
): Int? {
    val match = regex.find(text) ?: return null
    return match.groupValues[1].toIntOrNull()
}

private fun parseClassicXrefOffsets(xrefSection: String): Map<Int, Int> {
    val offsets = HashMap<Int, Int>()
    val lines =
        xrefSection
            .lineSequence()
            .map(String::trim)
            .filter(String::isNotEmpty)
            .toList()
    var lineIndex = 1
    while (lineIndex < lines.size) {
        val headerParts = lines[lineIndex].split(Regex("\\s+"))
        if (headerParts.size != 2) break
        val startId = headerParts[0].toIntOrNull() ?: break
        val count = headerParts[1].toIntOrNull() ?: break
        lineIndex += 1
        for (entryIndex in 0 until count) {
            if (lineIndex >= lines.size) break
            val entryParts = lines[lineIndex].split(Regex("\\s+"))
            if (entryParts.size >= 3 && entryParts[2] == "n") {
                val byteOffset = entryParts[0].toIntOrNull()
                if (byteOffset != null) {
                    offsets[startId + entryIndex] = byteOffset
                }
            }
            lineIndex += 1
        }
    }
    return offsets
}

private fun collectPageObjects(
    pdfText: String,
    objectOffsets: Map<Int, Int>,
    nodeId: Int,
    visited: MutableSet<Int>,
    pageObjIds: MutableList<Int>,
    pageDicts: MutableMap<Int, String>,
) {
    if (!visited.add(nodeId)) return
    val offset = objectOffsets[nodeId] ?: return
    val dict = extractDictionaryAt(pdfText, offset) ?: return
    val kidsMatch = KIDS_ARRAY_REGEX.find(dict)
    if (kidsMatch != null) {
        INDIRECT_REF_REGEX.findAll(kidsMatch.groupValues[1]).forEach { refMatch ->
            val childId = refMatch.groupValues[1].toIntOrNull() ?: return@forEach
            collectPageObjects(pdfText, objectOffsets, childId, visited, pageObjIds, pageDicts)
        }
    } else if (PAGE_TYPE_REGEX.containsMatchIn(dict)) {
        pageObjIds += nodeId
        pageDicts[nodeId] = dict
    }
}

private fun extractDictionaryAt(
    pdfText: String,
    searchFrom: Int,
): String? {
    val start = pdfText.indexOf("<<", searchFrom)
    if (start < 0) return null
    var depth = 0
    var cursor = start
    var parenDepth = 0
    while (cursor < pdfText.length - 1) {
        val currentChar = pdfText[cursor]
        if (parenDepth > 0) {
            if (currentChar == '\\') {
                cursor += 2
                continue
            }
            if (currentChar == '(') parenDepth += 1
            if (currentChar == ')') parenDepth -= 1
            cursor += 1
            continue
        }
        if (currentChar == '(') {
            parenDepth = 1
            cursor += 1
            continue
        }
        if (currentChar == '<' && pdfText[cursor + 1] == '<') {
            depth += 1
            cursor += 2
            continue
        }
        if (currentChar == '>' && pdfText[cursor + 1] == '>') {
            depth -= 1
            cursor += 2
            if (depth == 0) {
                return pdfText.substring(start, cursor)
            }
            continue
        }
        cursor += 1
    }
    return null
}

private fun injectAnnotsIntoPageDict(
    pageDict: String,
    newRefs: String,
): String? {
    val inlineMatch = INLINE_ANNOTS_REGEX.find(pageDict)
    if (inlineMatch != null) {
        val existing = inlineMatch.groupValues[1].trim()
        val combined = if (existing.isEmpty()) newRefs else "$existing $newRefs"
        return pageDict.replaceRange(inlineMatch.range, "/Annots [$combined]")
    }
    if (pageDict.contains("/Annots")) return null
    if (!pageDict.endsWith(">>")) return null
    return pageDict.dropLast(2).trimEnd() + " /Annots [$newRefs] >>"
}

private fun injectAcroFormIntoCatalogDict(
    catalogDict: String,
    allFieldRefs: String,
): String? {
    if (catalogDict.contains("/AcroForm") || !catalogDict.endsWith(">>")) return null
    return catalogDict.dropLast(2).trimEnd() +
        " /AcroForm << /Fields [$allFieldRefs] /NeedAppearances false >> >>"
}

private fun buildIncrementalXrefTable(updatedOffsets: TreeMap<Int, Int>): String {
    val builder = StringBuilder()
    builder.append("xref\n")
    val orderedIds = updatedOffsets.keys.toList()
    var index = 0
    while (index < orderedIds.size) {
        val startId = orderedIds[index]
        var endIndex = index
        while (endIndex + 1 < orderedIds.size && orderedIds[endIndex + 1] == orderedIds[endIndex] + 1) {
            endIndex += 1
        }
        val count = endIndex - index + 1
        builder
            .append(startId)
            .append(' ')
            .append(count)
            .append('\n')
        for (entryIndex in index..endIndex) {
            val offset = updatedOffsets.getValue(orderedIds[entryIndex])
            builder.append(String.format(Locale.ROOT, "%010d 00000 n \n", offset))
        }
        index = endIndex + 1
    }
    return builder.toString()
}

private fun buildCheckboxAppearanceObject(checked: Boolean): String {
    val boxSpan = CHECKBOX_BASE_SIZE_PT + CHECKBOX_APPEARANCE_PAD_PT * 2f
    val pad = CHECKBOX_APPEARANCE_PAD_PT
    val size = CHECKBOX_BASE_SIZE_PT
    val roundedRectPath = buildPdfRoundedRectPath(left = pad, bottom = pad, size = size, radius = CHECKBOX_CORNER_RADIUS_PT)
    val streamContent =
        if (checked) {
            // Rounded accent fill and crisp white checkmark in bottom-up PDF coordinates.
            val checkX1 = pad + size * 0.24f
            val checkY1 = pad + size * 0.48f
            val checkX2 = pad + size * 0.43f
            val checkY2 = pad + size * 0.28f
            val checkX3 = pad + size * 0.78f
            val checkY3 = pad + size * 0.70f
            "q\n" +
                "0.145 0.388 0.922 rg\n" +
                "$roundedRectPath f\n" +
                "1 1 1 RG 1.4 w 1 J 1 j\n" +
                "${pdfNum(checkX1)} ${pdfNum(checkY1)} m " +
                "${pdfNum(checkX2)} ${pdfNum(checkY2)} l " +
                "${pdfNum(checkX3)} ${pdfNum(checkY3)} l S\n" +
                "Q\n"
        } else {
            "q\n" +
                "0.392 0.455 0.545 RG 1.15 w\n" +
                "$roundedRectPath S\n" +
                "Q\n"
        }
    return "<< /Type /XObject /Subtype /Form /FormType 1 /BBox [0 0 ${pdfNum(boxSpan)} ${pdfNum(boxSpan)}] " +
        "/Resources << >> /Length ${streamContent.length} >>\nstream\n$streamContent" +
        "endstream"
}

private fun buildPdfRoundedRectPath(
    left: Float,
    bottom: Float,
    size: Float,
    radius: Float,
): String {
    val right = left + size
    val top = bottom + size
    val control = radius * BEZIER_CIRCLE_KAPPA
    return buildString {
        append("${pdfNum(left + radius)} ${pdfNum(bottom)} m ")
        append("${pdfNum(right - radius)} ${pdfNum(bottom)} l ")
        append("${pdfNum(right - radius + control)} ${pdfNum(bottom)} ${pdfNum(right)} ${pdfNum(bottom + radius - control)} ${pdfNum(right)} ${pdfNum(bottom + radius)} c ")
        append("${pdfNum(right)} ${pdfNum(top - radius)} l ")
        append("${pdfNum(right)} ${pdfNum(top - radius + control)} ${pdfNum(right - radius + control)} ${pdfNum(top)} ${pdfNum(right - radius)} ${pdfNum(top)} c ")
        append("${pdfNum(left + radius)} ${pdfNum(top)} l ")
        append("${pdfNum(left + radius - control)} ${pdfNum(top)} ${pdfNum(left)} ${pdfNum(top - radius + control)} ${pdfNum(left)} ${pdfNum(top - radius)} c ")
        append("${pdfNum(left)} ${pdfNum(bottom + radius)} l ")
        append("${pdfNum(left)} ${pdfNum(bottom + radius - control)} ${pdfNum(left + radius - control)} ${pdfNum(bottom)} ${pdfNum(left + radius)} ${pdfNum(bottom)} c h")
    }
}

private fun pdfNum(value: Float): String = String.format(Locale.ROOT, "%.2f", value)
