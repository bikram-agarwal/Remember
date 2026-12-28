package dev.bikram.remember.ui.edit

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.Locale

class NotePdfCheckboxAcroFormTest {
    @Test
    fun `appendInteractivePdfCheckboxes returns original bytes when checkbox list is empty`() {
        val original = buildSyntheticPdf(pageCount = 1)
        val result = appendInteractivePdfCheckboxes(original, emptyList(), pageHeightPt = 842f)
        assertArrayEquals(original, result)
    }

    @Test
    fun `appendInteractivePdfCheckboxes appends valid incremental AcroForm widgets across multiple pages`() {
        val original = buildSyntheticPdf(pageCount = 2)
        val checkboxes =
            listOf(
                PdfCheckboxField(pageIndex = 0, leftPt = 48f, topPt = 120f, sizePt = 10f, checked = false),
                PdfCheckboxField(pageIndex = 0, leftPt = 66f, topPt = 144f, sizePt = 10f, checked = true),
                PdfCheckboxField(pageIndex = 1, leftPt = 48f, topPt = 60f, sizePt = 10f, checked = true),
            )

        val updated = appendInteractivePdfCheckboxes(original, checkboxes, pageHeightPt = 842f)
        val updatedText = String(updated, Charsets.ISO_8859_1)

        // Original bytes stay intact at the start (true incremental update).
        assertArrayEquals(original, updated.copyOfRange(0, original.size))

        // Verify the appended startxref points to the new xref table and every recorded byte offset
        // lands on the exact indirect object header.
        val startXrefMatch = Regex("""startxref\s+(\d+)\s+%%EOF""").findAll(updatedText).last()
        val newXrefOffset = startXrefMatch.groupValues[1].toInt()
        assertTrue(updatedText.startsWith("xref\n", newXrefOffset))

        val trailerIndex = updatedText.indexOf("trailer\n", newXrefOffset)
        assertTrue(trailerIndex > newXrefOffset)
        val xrefLines = updatedText.substring(newXrefOffset, trailerIndex).lines().filter(String::isNotEmpty)
        var lineIndex = 1
        val parsedOffsets = LinkedHashMap<Int, Int>()
        while (lineIndex < xrefLines.size) {
            val header = xrefLines[lineIndex].split(" ")
            val startId = header[0].toInt()
            val count = header[1].toInt()
            lineIndex += 1
            for (entryIndex in 0 until count) {
                val entryLine = xrefLines[lineIndex]
                assertEquals(19, entryLine.length) // 20 bytes including trailing '\n'
                val offset = entryLine.substring(0, 10).toInt()
                val objId = startId + entryIndex
                assertTrue(
                    "Offset $offset did not point to '$objId 0 obj'",
                    updatedText.startsWith("$objId 0 obj\n", offset),
                )
                parsedOffsets[objId] = offset
                lineIndex += 1
            }
        }

        // Verify Catalog (2), Page 0 (4), Page 1 (5), two appearance streams (6, 7), and 3 widgets (8, 9, 10).
        assertEquals(setOf(2, 4, 5, 6, 7, 8, 9, 10), parsedOffsets.keys)

        val deltaText = updatedText.substring(original.size)
        assertTrue(deltaText.contains("/AcroForm << /Fields [8 0 R 9 0 R 10 0 R] /NeedAppearances false >>"))
        assertTrue(deltaText.contains("4 0 obj\n<< /Type /Page /Parent 3 0 R /MediaBox [0 0 595 842] /Annots [8 0 R 9 0 R] >>"))
        assertTrue(deltaText.contains("5 0 obj\n<< /Type /Page /Parent 3 0 R /MediaBox [0 0 595 842] /Annots [10 0 R] >>"))

        // Verify checked vs unchecked widget states, zero-width border style, and bottom-up PDF coordinates:
        // topPt = 120, sizePt = 10, pad = 0.6 => bottom = 842 - 130.60 = 711.40, top = 842 - 119.40 = 722.60.
        assertTrue(deltaText.contains("/T (cb_0) /Rect [47.40 711.40 58.60 722.60] /Border [0 0 0] /BS << /W 0 >> /P 4 0 R /F 4 /V /Off /AS /Off"))
        assertTrue(deltaText.contains("/T (cb_1) /Rect [65.40 687.40 76.60 698.60] /Border [0 0 0] /BS << /W 0 >> /P 4 0 R /F 4 /V /Yes /AS /Yes"))
        assertTrue(deltaText.contains("/T (cb_2) /Rect [47.40 771.40 58.60 782.60] /Border [0 0 0] /BS << /W 0 >> /P 5 0 R /F 4 /V /Yes /AS /Yes"))
        assertTrue(deltaText.contains("/Prev "))
        assertTrue(deltaText.contains("/Size 11"))
        assertTrue(deltaText.contains("/Info 1 0 R"))
    }

    @Test
    fun `appendInteractivePdfCheckboxes safely returns original bytes for unrecognized pdf structure`() {
        val unsupported = "%PDF-1.7\n1 0 obj\n<< /Type /XRef >>\nendobj\nstartxref\n9\n%%EOF\n".toByteArray(Charsets.ISO_8859_1)
        val checkbox = PdfCheckboxField(pageIndex = 0, leftPt = 48f, topPt = 100f, sizePt = 10f, checked = true)
        val result = appendInteractivePdfCheckboxes(unsupported, listOf(checkbox), pageHeightPt = 842f)
        assertArrayEquals(unsupported, result)
    }

    @Test
    fun `appendInteractivePdfCheckboxes safely returns original bytes when pageIndex is out of bounds`() {
        val original = buildSyntheticPdf(pageCount = 1)
        val outOfBounds = PdfCheckboxField(pageIndex = 2, leftPt = 48f, topPt = 100f, sizePt = 10f, checked = false)
        val result = appendInteractivePdfCheckboxes(original, listOf(outOfBounds), pageHeightPt = 842f)
        assertArrayEquals(original, result)
    }

    private fun buildSyntheticPdf(pageCount: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val offsets = LinkedHashMap<Int, Int>()

        fun writeAscii(text: String) {
            out.write(text.toByteArray(Charsets.ISO_8859_1))
        }

        fun writeObj(
            objId: Int,
            body: String,
        ) {
            offsets[objId] = out.size()
            writeAscii("$objId 0 obj\n$body\nendobj\n")
        }

        writeAscii("%PDF-1.4\n")
        writeObj(1, "<< /Creator (Test) >>")
        writeObj(2, "<< /Type /Catalog /Pages 3 0 R >>")
        val pageIds = (0 until pageCount).map { idx -> 4 + idx }
        val kids = pageIds.joinToString(" ") { id -> "$id 0 R" }
        writeObj(3, "<< /Type /Pages /Count $pageCount /Kids [$kids] >>")
        pageIds.forEach { pageId ->
            writeObj(pageId, "<< /Type /Page /Parent 3 0 R /MediaBox [0 0 595 842] >>")
        }

        val xrefOffset = out.size()
        val totalSize = 4 + pageCount
        writeAscii("xref\n0 $totalSize\n0000000000 65535 f \n")
        for (objId in 1 until totalSize) {
            writeAscii(String.format(Locale.ROOT, "%010d 00000 n \n", offsets.getValue(objId)))
        }
        writeAscii("trailer\n<< /Size $totalSize /Root 2 0 R /Info 1 0 R >>\nstartxref\n$xrefOffset\n%%EOF\n")
        return out.toByteArray()
    }
}
