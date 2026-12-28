package dev.bikram.remember.ui.edit

import dev.bikram.remember.data.ChecklistItemEntity
import dev.bikram.remember.data.NoteEntity
import dev.bikram.remember.data.NoteKind
import dev.bikram.remember.data.NoteWithItems
import dev.bikram.remember.domain.checklist.EditableItem
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.zip.ZipInputStream

class NoteExportIoTest {
    @Test
    fun `buildExportFileName strips known extensions and appends target extension`() {
        assertEquals("Plan.txt", buildExportFileName("Plan.md", "Untitled note", NoteExportFormat.PLAIN_TEXT))
        assertEquals("Plan.pdf", buildExportFileName("Plan.PDF", "Untitled note", NoteExportFormat.PDF))
        assertEquals("Meeting_Notes.txt", buildExportFileName("Meeting:Notes.txt", "Untitled note", NoteExportFormat.PLAIN_TEXT))
        assertEquals("Untitled list.pdf", buildExportFileName("   ", "Untitled list", NoteExportFormat.PDF))
    }

    @Test
    fun `stripMarkdownInlineToPlainText removes wrappers preserves links and formats dates`() {
        val raw =
            "Read **bold *nested* text**, ~~old~~, <u>under</u>, `val a = *b*`, " +
                "[Docs](https://example.com/docs), [example.com](https://example.com), " +
                "due [2026-12-05](date:2026-12-05)."

        val plain = stripMarkdownInlineToPlainText(raw, Locale.US)

        assertEquals(
            "Read bold nested text, old, under, val a = *b*, " +
                "Docs (https://example.com/docs), example.com, due 12/05/2026.",
            plain,
        )
    }

    @Test
    fun `markdownToPlainText formats headings lists quotes rules and verbatim code blocks`() {
        val markdown =
            """
            # Weekly Plan
            Intro with **emphasis**.

            - [x] Ship release
              - [ ] Write notes
            - Bullet item
            1. First step
            > Remember *this*
            ---
            ```
            val stars = "**not bold**"
            ```
            """.trimIndent()

        val plain = markdownToPlainText(markdown, Locale.US)

        val expected =
            """
            Weekly Plan
            Intro with emphasis.

            [x] Ship release
              [ ] Write notes
            • Bullet item
            1. First step
            > Remember this
            --------------------
                val stars = "**not bold**"
            """.trimIndent()
        assertEquals(expected, plain)
    }

    @Test
    fun `noteDocumentToPlainText includes title and nested checklist details`() {
        val document =
            NoteExportDocument(
                title = "Groceries",
                kind = NoteKind.LIST,
                items =
                    listOf(
                        EditableItem(
                            localId = 1L,
                            text = "**Dairy**",
                            details = "Prefer *organic*\nCheck expiry",
                            checked = false,
                            sortOrder = 1.0,
                            depth = 0,
                        ),
                        EditableItem(
                            localId = 2L,
                            text = "Milk",
                            details = "",
                            checked = true,
                            sortOrder = 2.0,
                            parentLocalId = 1L,
                            depth = 1,
                        ),
                    ),
            )

        val expected =
            """
            Groceries

            [ ] Dairy
              Prefer organic
              Check expiry
              [x] Milk
            """.trimIndent()
        assertEquals(expected, noteDocumentToPlainText(document, Locale.US))
    }

    @Test
    fun `writeNotesPlainTextZip writes deduplicated txt entries for notes and checklists`() {
        val note =
            NoteWithItems(
                note =
                    NoteEntity(
                        id = 1L,
                        kind = NoteKind.NOTE,
                        title = "Project",
                        body = "# Summary\n**Ready**",
                        colorIndex = 0,
                        starred = false,
                        trashed = false,
                        createdAt = 1L,
                        updatedAt = 1L,
                    ),
                items = emptyList(),
            )
        val checklist =
            NoteWithItems(
                note =
                    NoteEntity(
                        id = 2L,
                        kind = NoteKind.LIST,
                        title = "Project",
                        body = "",
                        colorIndex = 0,
                        starred = false,
                        trashed = false,
                        createdAt = 1L,
                        updatedAt = 1L,
                    ),
                items =
                    listOf(
                        ChecklistItemEntity(
                            id = 10L,
                            noteId = 2L,
                            text = "Task 1",
                            details = "Details",
                            checked = true,
                            sortOrder = 1.0,
                        ),
                    ),
            )

        val output = ByteArrayOutputStream()
        writeNotesPlainTextZip(
            outputStream = output,
            notes = listOf(note, checklist),
            fallbackUntitledNote = "Untitled note",
            fallbackUntitledList = "Untitled list",
            locale = Locale.US,
        )

        val entries = linkedMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(output.toByteArray())).use { zipStream ->
            var entry = zipStream.nextEntry
            while (entry != null) {
                entries[entry.name] = zipStream.readBytes().toString(Charsets.UTF_8)
                zipStream.closeEntry()
                entry = zipStream.nextEntry
            }
        }

        assertEquals(listOf("Project.txt", "Project (2).txt"), entries.keys.toList())
        assertEquals("Project\n\nSummary\nReady", entries["Project.txt"])
        assertEquals("Project\n\n[x] Task 1\n  Details", entries["Project (2).txt"])
    }

    @Test
    fun `uniqueExportZipEntryName deduplicates pdf names case-insensitively`() {
        val used = HashSet<String>()
        assertEquals("Trip.pdf", uniqueExportZipEntryName("Trip.pdf", ".pdf", used))
        assertEquals("trip (2).pdf", uniqueExportZipEntryName("trip.pdf", ".pdf", used))
        assertEquals("Trip (3).pdf", uniqueExportZipEntryName("Trip.pdf", ".pdf", used))
    }
}
