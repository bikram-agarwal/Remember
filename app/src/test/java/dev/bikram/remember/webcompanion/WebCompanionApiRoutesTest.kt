package dev.bikram.remember.webcompanion

import androidx.compose.ui.graphics.Color
import dev.bikram.remember.data.AttachmentDao
import dev.bikram.remember.data.ColorSource
import dev.bikram.remember.data.ThemeState
import dev.bikram.remember.data.ChecklistItemDao
import dev.bikram.remember.data.ChecklistItemEntity
import dev.bikram.remember.data.NoteAttachmentEntity
import dev.bikram.remember.data.NoteDao
import dev.bikram.remember.data.NoteEntity
import dev.bikram.remember.data.NoteKind
import dev.bikram.remember.data.NoteReminder
import dev.bikram.remember.data.NoteRepository
import dev.bikram.remember.data.NoteTagCacheRow
import dev.bikram.remember.data.NoteTagLink
import dev.bikram.remember.data.NoteWithItems
import dev.bikram.remember.data.RecurrenceRule
import dev.bikram.remember.data.RecurrenceUnit
import dev.bikram.remember.data.Visibility
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Route-level checks for the web companion API on top of a real [NoteRepository] with in-memory DAOs. */
class WebCompanionApiRoutesTest {
    private val json = Json { ignoreUnknownKeys = true }

    private val daily = RecurrenceRule(unit = RecurrenceUnit.DAY)
    private val nineAm = 1_800_000_000_000L

    @Test
    fun `saving without reminders keeps the recurrence and every reminder`() =
        runBlocking {
            val harness = Harness()
            val reminders =
                listOf(
                    NoteReminder(reminderAt = nineAm, recurrence = daily),
                    NoteReminder(reminderAt = nineAm + 3_600_000L),
                    NoteReminder(reminderAt = nineAm + 7_200_000L),
                )
            harness.store.put(note(1, reminders = reminders))

            val response = harness.put(1, """{"kind":"NOTE","title":"Renamed","body":"edited"}""")

            assertEquals(200, response.statusCode)
            val stored = harness.store.notes.getValue(1)
            assertEquals("Renamed", stored.title)
            assertEquals(reminders, stored.reminders)
            assertEquals(daily, stored.recurrence)
            assertEquals(nineAm, stored.reminderAt)
        }

    @Test
    fun `saving with an explicit empty reminder list clears them`() =
        runBlocking {
            val harness = Harness()
            harness.store.put(note(1, reminders = listOf(NoteReminder(reminderAt = nineAm, recurrence = daily))))

            harness.put(1, """{"kind":"NOTE","title":"t","body":"","reminders":[]}""")

            val stored = harness.store.notes.getValue(1)
            assertTrue(stored.reminders.isEmpty())
            assertNull(stored.reminderAt)
            assertNull(stored.recurrence)
        }

    @Test
    fun `saving can change the visibility and leaving it out keeps it`() =
        runBlocking {
            val harness = Harness()
            harness.store.put(note(1))

            harness.put(1, """{"kind":"NOTE","title":"a","body":"","visibility":"PRIVATE"}""")
            assertEquals(Visibility.PRIVATE, harness.store.notes.getValue(1).visibility)

            harness.put(1, """{"kind":"NOTE","title":"b","body":""}""")
            assertEquals(Visibility.PRIVATE, harness.store.notes.getValue(1).visibility)

            harness.put(1, """{"kind":"NOTE","title":"c","body":"","visibility":"nonsense"}""")
            assertEquals(Visibility.PRIVATE, harness.store.notes.getValue(1).visibility)

            // Secret goes through, after which this browser (locked notes off) no longer sees the note.
            assertEquals(200, harness.put(1, """{"kind":"NOTE","title":"d","body":"","visibility":"SECRET"}""").statusCode)
            assertEquals(Visibility.SECRET, harness.store.notes.getValue(1).visibility)
            assertEquals(404, harness.get("/api/notes/1").statusCode)
        }

    @Test
    fun `saving a stale copy is rejected but a current one goes through`() =
        runBlocking {
            val harness = Harness()
            harness.store.put(note(1, updatedAt = 5_000L))

            val stale = harness.put(1, """{"kind":"NOTE","title":"mine","baseUpdatedAt":4000}""")
            assertEquals(409, stale.statusCode)
            assertEquals("t1", harness.store.notes.getValue(1).title)

            val current = harness.put(1, """{"kind":"NOTE","title":"mine","baseUpdatedAt":5000}""")
            assertEquals(200, current.statusCode)
            assertEquals("mine", harness.store.notes.getValue(1).title)
        }

    @Test
    fun `archived and trashed notes are read-only like on the phone, and unarchiving reopens them`() =
        runBlocking {
            val harness = Harness()
            harness.store.put(note(1, archived = true))
            harness.store.put(note(2, trashed = true))
            harness.store.put(note(3, kind = NoteKind.LIST, archived = true))
            harness.store.putItem(item(10, noteId = 3, sortOrder = 1.0))

            val archived = harness.put(1, """{"kind":"NOTE","title":"mine","body":"x"}""")
            assertEquals(403, archived.statusCode)
            assertTrue(archived.text().contains("Unarchive"))
            val trashed = harness.put(2, """{"kind":"NOTE","title":"mine","body":"x"}""")
            assertEquals(403, trashed.statusCode)
            assertTrue(trashed.text().contains("Restore"))
            assertEquals("t1", harness.store.notes.getValue(1).title)
            assertEquals("t2", harness.store.notes.getValue(2).title)

            // Ticking a checklist row is a content change too.
            assertEquals(403, harness.post("/api/notes/3/checklist/10/toggle", "{}").statusCode)
            assertEquals(listOf(false), harness.store.itemStates())

            // The way back stays open (moving between shelves is not an edit), and then saving works again.
            assertEquals(200, harness.post("/api/notes/batch", """{"ids":[1],"action":"unarchive"}""").statusCode)
            assertEquals(200, harness.put(1, """{"kind":"NOTE","title":"mine","body":"x"}""").statusCode)
            assertEquals("mine", harness.store.notes.getValue(1).title)
        }

    @Test
    fun `editing a completed note leaves it in Done`() =
        runBlocking {
            val harness = Harness()
            harness.store.put(note(1, completedAt = 9_000L))

            harness.put(1, """{"kind":"NOTE","title":"retitled","body":""}""")

            val stored = harness.store.notes.getValue(1)
            assertEquals("retitled", stored.title)
            assertEquals(9_000L, stored.completedAt)
        }

    @Test
    fun `emptying the trash spares hidden locked notes`() =
        runBlocking {
            val harness = Harness()
            harness.store.put(note(2, trashed = true))
            harness.store.put(note(3, trashed = true, locked = true))

            val response = harness.post("/api/trash/empty", "{}")

            assertEquals(200, response.statusCode)
            assertFalse(harness.store.notes.containsKey(2))
            assertTrue("hidden note must survive", harness.store.notes.containsKey(3))
        }

    @Test
    fun `hidden notes look missing and their tags stay out of the sidebar`() =
        runBlocking {
            val harness = Harness()
            harness.store.put(note(1, tags = listOf("work")))
            harness.store.put(note(4, tags = listOf("secret-project"), visibility = Visibility.SECRET))

            assertEquals(404, harness.get("/api/notes/4").statusCode)

            val list = harness.get("/api/notes")
            assertEquals(200, list.statusCode)
            val parsed = json.decodeFromString<WebNotesResponse>(list.text())
            assertEquals(listOf(1L), parsed.notes.map { it.id })
            assertEquals(listOf("work"), parsed.tags)
            // Colours are only resolved for tags the browser can see, and are always "#RRGGBB".
            assertEquals(setOf("work"), parsed.tagColors.keys)
            assertTrue(parsed.tagColors.getValue("work").matches(Regex("#[0-9A-F]{6}")))
        }

    @Test
    fun `batch done on a recurring note hands back an undo that restores it exactly`() =
        runBlocking {
            val harness = Harness(clock = { nineAm + 1_000L })
            harness.store.put(note(1, reminders = listOf(NoteReminder(reminderAt = nineAm, recurrence = daily))))
            val before = harness.store.notes.getValue(1)

            val done = harness.post("/api/notes/batch", """{"ids":[1],"action":"done"}""")
            val doneBody = json.decodeFromString<WebBatchResponse>(done.text())

            assertEquals(listOf(1L), doneBody.ids)
            assertTrue("recurring note rolls forward", harness.store.notes.getValue(1).reminderAt!! > nineAm)
            val undo = doneBody.undo ?: error("done should hand back an undo")
            assertEquals("undone", undo.action)

            val undone = harness.post("/api/notes/batch", json.encodeToString(undo))

            assertEquals(200, undone.statusCode)
            val restored = harness.store.notes.getValue(1)
            assertEquals(before.reminderAt, restored.reminderAt)
            assertEquals(before.recurrence, restored.recurrence)
            assertNull(restored.completedAt)
        }

    @Test
    fun `batch archive only reports and undoes notes that actually changed`() =
        runBlocking {
            val harness = Harness()
            harness.store.put(note(1))
            harness.store.put(note(2, archived = true))

            val response = harness.post("/api/notes/batch", """{"ids":[1,2],"action":"archive"}""")
            val body = json.decodeFromString<WebBatchResponse>(response.text())

            assertEquals(listOf(1L), body.ids)
            assertEquals("unarchive", body.undo?.action)
            assertEquals(listOf(1L), body.undo?.ids)
            assertTrue(harness.store.notes.getValue(1).archived)
        }

    @Test
    fun `batch delete only touches notes already in the trash`() =
        runBlocking {
            val harness = Harness()
            harness.store.put(note(1))
            harness.store.put(note(2, trashed = true))

            harness.post("/api/notes/batch", """{"ids":[1,2],"action":"delete"}""")

            assertTrue(harness.store.notes.containsKey(1))
            assertFalse(harness.store.notes.containsKey(2))
        }

    @Test
    fun `wrong pins lock the auth endpoint and it recovers later`() =
        runBlocking {
            var now = 1_000_000L
            val harness = Harness(clock = { now })

            repeat(4) { assertEquals(401, harness.auth("000000").statusCode) }
            val locked = harness.auth("000000")
            assertEquals(429, locked.statusCode)
            assertEquals("30", locked.extraHeaders["Retry-After"])

            // Even the right PIN is refused while locked.
            assertEquals(429, harness.auth("123456").statusCode)

            now += 31_000L
            val ok = harness.auth("123456")
            assertEquals(200, ok.statusCode)
            assertTrue(ok.text().contains(TOKEN))
        }

    @Test
    fun `ticking a parent item ticks its children and unticking a child unticks the parent`() =
        runBlocking {
            val harness = Harness()
            harness.store.put(note(1, kind = NoteKind.LIST))
            harness.store.putItem(item(10, noteId = 1, sortOrder = 1.0))
            harness.store.putItem(item(11, noteId = 1, sortOrder = 2.0, parentId = 10))
            harness.store.putItem(item(12, noteId = 1, sortOrder = 3.0, parentId = 10))

            harness.post("/api/notes/1/checklist/10/toggle", "{}")
            assertEquals(listOf(true, true, true), harness.store.itemStates())

            harness.post("/api/notes/1/checklist/11/toggle", "{}")
            assertEquals(listOf(false, false, true), harness.store.itemStates())
        }

    @Test
    fun `turning a checklist into a note keeps its items as markdown`() =
        runBlocking {
            val harness = Harness()
            harness.store.put(note(1, kind = NoteKind.LIST))
            harness.store.putItem(item(10, noteId = 1, sortOrder = 1.0, text = "milk"))
            harness.store.putItem(item(11, noteId = 1, sortOrder = 2.0, text = "eggs", checked = true))

            val response = harness.put(1, """{"kind":"NOTE","title":"Shopping","body":""}""")

            assertEquals(200, response.statusCode)
            assertEquals("- [ ] milk\n- [x] eggs", harness.store.notes.getValue(1).body)
            assertEquals(NoteKind.NOTE, harness.store.notes.getValue(1).kind)
        }

    @Test
    fun `turning a plain list note into a checklist keeps its lines as items`() =
        runBlocking {
            val harness = Harness()
            harness.store.put(note(1, body = "- milk\n- eggs"))

            val response = harness.put(1, """{"kind":"LIST","title":"Shopping","body":"- milk\n- eggs"}""")

            assertEquals(200, response.statusCode)
            assertEquals(listOf("milk", "eggs"), harness.store.items.values.map { it.text })
        }

    @Test
    fun `the list carries the phone's accent colour and each note's icon`() =
        runBlocking {
            val harness = Harness(accent = "#123456")
            harness.store.put(note(1, iconKey = "emoji:🎉"))
            harness.store.put(note(2, kind = NoteKind.LIST))
            harness.store.put(note(3))

            val parsed = json.decodeFromString<WebNotesResponse>(harness.get("/api/notes").text())

            assertEquals("#123456", parsed.accent)
            val icons = parsed.notes.associate { it.id to it.icon }
            assertEquals(WebIconDto(type = "emoji", value = "🎉"), icons[1L])
            assertEquals(WebIconDto(type = "symbol", value = "checklist", placeholder = true), icons[2L])
            assertEquals(WebIconDto(type = "symbol", value = "feed", placeholder = true), icons[3L])
        }

    @Test
    fun `formatted clipboard html comes back as the phone's markdown`() =
        runBlocking {
            val harness = Harness()
            val html = "<!--StartFragment--><h2>What's new</h2><ul><li>Faster <b>sync</b></li><li>Fix <code>crash</code></li></ul><!--EndFragment-->"

            val response = harness.post("/api/convert/html", json.encodeToString(WebHtmlRequest(html = html)))

            assertEquals(200, response.statusCode)
            val markdown = json.decodeFromString<WebMarkdownResponse>(response.text()).markdown
            assertTrue(markdown, markdown.contains("## What's new"))
            assertTrue(markdown, markdown.contains("- Faster **sync**"))
            assertTrue(markdown, markdown.contains("- Fix `crash`"))
        }

    @Test
    fun `the accent follows the phone's colour source`() {
        // Material You: the wallpaper's primary, exactly as the phone resolves it.
        val materialYou = ThemeState(colorSource = ColorSource.MATERIAL_YOU)
        assertEquals("#123456", webAccentHex(materialYou) { Color(0xFF123456) })
        // Without wallpaper colours (before Android 12) the phone falls back to its default seed.
        assertTrue(webAccentHex(materialYou) { null }.matches(Regex("#[0-9A-F]{6}")))
        // A fixed colour source never asks for the wallpaper.
        val fixed = ThemeState(colorSource = ColorSource.DEFAULT)
        assertTrue(webAccentHex(fixed) { error("not needed") }.matches(Regex("#[0-9A-F]{6}")))
    }

    // -- harness ------------------------------------------------------------------------------

    private inner class Harness(
        clock: () -> Long = { 10_000L },
        accent: String? = null,
    ) {
        val store = InMemoryStore()
        private val repository =
            NoteRepository(
                noteDao = FakeNoteDao(store),
                itemDao = FakeChecklistItemDao(store),
                attachmentDao = FakeAttachmentDao(),
                clock = clock,
            )
        private val api =
            WebCompanionApi(
                noteRepository = repository,
                credentialsProvider = { WebCompanionPrefsState(pin = "123456", sessionToken = TOKEN, includeSecretNotes = false) },
                assetReader = { null },
                mediaReader = { null },
                accentProvider = { accent },
                clock = clock,
            )

        fun get(path: String): HttpResponse = call("GET", path, "")

        fun post(
            path: String,
            body: String,
        ): HttpResponse = call("POST", path, body)

        fun put(
            id: Long,
            body: String,
        ): HttpResponse = call("PUT", "/api/notes/$id", body)

        fun auth(pin: String): HttpResponse = call("POST", "/api/auth", """{"pin":"$pin"}""", authorized = false)

        private fun call(
            method: String,
            path: String,
            body: String,
            authorized: Boolean = true,
        ): HttpResponse =
            runBlocking {
                api.handle(
                    HttpRequest(
                        method = method,
                        path = path,
                        queryParams = emptyMap(),
                        headers = if (authorized) mapOf("authorization" to "Bearer $TOKEN") else emptyMap(),
                        body = body.toByteArray(),
                    ),
                )
            }
    }

    private fun HttpResponse.text(): String = body.toString(Charsets.UTF_8)

    private fun note(
        id: Long,
        kind: NoteKind = NoteKind.NOTE,
        body: String = "",
        updatedAt: Long = 1_000L,
        trashed: Boolean = false,
        archived: Boolean = false,
        locked: Boolean = false,
        visibility: Visibility = Visibility.DEFAULT,
        completedAt: Long? = null,
        tags: List<String> = emptyList(),
        reminders: List<NoteReminder> = emptyList(),
        iconKey: String? = null,
    ): NoteEntity {
        val soonest = reminders.minByOrNull { it.reminderAt }
        return NoteEntity(
            id = id,
            kind = kind,
            title = "t$id",
            body = body,
            colorIndex = 0,
            starred = false,
            trashed = trashed,
            archived = archived,
            createdAt = 0L,
            updatedAt = updatedAt,
            locked = locked,
            visibility = visibility,
            completedAt = completedAt,
            iconKey = iconKey,
            tags = tags,
            reminders = reminders,
            reminderAt = soonest?.reminderAt,
            recurrence = soonest?.recurrence,
        )
    }

    private fun item(
        id: Long,
        noteId: Long,
        sortOrder: Double,
        parentId: Long? = null,
        text: String = "item$id",
        checked: Boolean = false,
    ) = ChecklistItemEntity(
        id = id,
        noteId = noteId,
        text = text,
        checked = checked,
        sortOrder = sortOrder,
        parentId = parentId,
        depth = if (parentId != null) 1 else 0,
    )

    private class InMemoryStore {
        val notes = linkedMapOf<Long, NoteEntity>()
        val items = linkedMapOf<Long, ChecklistItemEntity>()
        private var nextItemId = 1_000L

        fun put(note: NoteEntity) {
            notes[note.id] = note
        }

        fun putItem(item: ChecklistItemEntity) {
            items[item.id] = item
        }

        fun nextItemId(): Long = nextItemId++

        fun itemStates(): List<Boolean> = items.values.sortedBy { it.sortOrder }.map { it.checked }

        fun withItems(note: NoteEntity) = NoteWithItems(note, items.values.filter { it.noteId == note.id }.sortedBy { it.sortOrder })
    }

    private class FakeNoteDao(
        private val store: InMemoryStore,
    ) : NoteDao {
        private fun active() = store.notes.values.filter { !it.trashed && !it.archived }

        override fun observeActive(): Flow<List<NoteWithItems>> = flowOf(active().map(store::withItems))

        override fun observeTrashed(): Flow<List<NoteWithItems>> = flowOf(store.notes.values.filter { it.trashed }.map(store::withItems))

        override fun observeArchived(): Flow<List<NoteWithItems>> = flowOf(store.notes.values.filter { it.archived && !it.trashed }.map(store::withItems))

        override fun observe(id: Long): Flow<NoteWithItems?> = flowOf(store.notes[id]?.let(store::withItems))

        override suspend fun get(id: Long): NoteWithItems? = store.notes[id]?.let(store::withItems)

        override suspend fun allNotes(): List<NoteWithItems> = store.notes.values.map(store::withItems)

        override suspend fun activeRemindersUntil(untilMillis: Long): List<NoteWithItems> =
            active()
                .filter { it.completedAt == null && (it.reminderAt ?: Long.MAX_VALUE) <= untilMillis }
                .map(store::withItems)

        override suspend fun activeStarred(): List<NoteWithItems> = active().filter { it.starred && it.completedAt == null }.map(store::withItems)

        override fun searchNotes(ftsQuery: String): Flow<List<NoteWithItems>> = flowOf(emptyList())

        override fun searchArchived(ftsQuery: String): Flow<List<NoteWithItems>> = flowOf(emptyList())

        override fun searchTrashed(ftsQuery: String): Flow<List<NoteWithItems>> = flowOf(emptyList())

        override suspend fun insert(note: NoteEntity): Long {
            val id = if (note.id == 0L) (store.notes.keys.maxOrNull() ?: 0L) + 1 else note.id
            store.notes[id] = note.copy(id = id)
            return id
        }

        override suspend fun update(note: NoteEntity) {
            store.notes[note.id] = note
        }

        override suspend fun setStarred(
            id: Long,
            starred: Boolean,
            updatedAt: Long,
        ) {
            store.notes[id]?.let { store.notes[id] = it.copy(starred = starred, updatedAt = updatedAt) }
        }

        override suspend fun updateTagCache(
            id: Long,
            tags: List<String>,
        ) = Unit

        override suspend fun setTrashed(
            id: Long,
            trashed: Boolean,
            updatedAt: Long,
        ) {
            store.notes[id]?.let { store.notes[id] = it.copy(trashed = trashed, trashedAt = if (trashed) updatedAt else null) }
        }

        override suspend fun setArchived(
            id: Long,
            archived: Boolean,
            updatedAt: Long,
        ) {
            store.notes[id]?.let { store.notes[id] = it.copy(archived = archived) }
        }

        override suspend fun deleteById(id: Long) {
            store.notes.remove(id)
            store.items.values.removeAll { it.noteId == id }
        }

        override suspend fun allNoteIds(): List<Long> = store.notes.keys.toList()

        override suspend fun noteTagCaches(): List<NoteTagCacheRow> = emptyList()

        override suspend fun noteTagLinks(): List<NoteTagLink> = emptyList()

        override suspend fun countPictureUri(uri: String): Int = 0

        override suspend fun trashedNoteIds(): List<Long> = store.notes.values.filter { it.trashed }.map { it.id }

        override suspend fun archivedNoteIds(): List<Long> = store.notes.values.filter { it.archived }.map { it.id }

        override suspend fun trashedNoteIdsOlderThan(cutoff: Long): List<Long> = emptyList()

        override suspend fun deleteAllNotes() = store.notes.clear()

        override suspend fun emptyTrash() {
            store.notes.values.removeAll { it.trashed }
        }

        override suspend fun deleteTrashedOlderThan(cutoff: Long) = Unit
    }

    private class FakeChecklistItemDao(
        private val store: InMemoryStore,
    ) : ChecklistItemDao {
        override suspend fun itemsFor(noteId: Long): List<ChecklistItemEntity> = store.items.values.filter { it.noteId == noteId }.sortedBy { it.sortOrder }

        override suspend fun insert(item: ChecklistItemEntity): Long {
            val id = if (item.id == 0L) store.nextItemId() else item.id
            store.items[id] = item.copy(id = id)
            return id
        }

        override suspend fun insertAll(items: List<ChecklistItemEntity>) {
            items.forEach { insert(it) }
        }

        override suspend fun update(item: ChecklistItemEntity) {
            store.items[item.id] = item
        }

        override suspend fun deleteById(id: Long) {
            store.items.remove(id)
        }

        override suspend fun deleteForNote(noteId: Long) {
            store.items.values.removeAll { it.noteId == noteId }
        }
    }

    private class FakeAttachmentDao : AttachmentDao {
        override suspend fun attachmentsFor(noteId: Long): List<NoteAttachmentEntity> = emptyList()

        override suspend fun insert(attachment: NoteAttachmentEntity): Long = attachment.id

        override suspend fun insertAll(attachments: List<NoteAttachmentEntity>) = Unit

        override suspend fun getById(id: Long): NoteAttachmentEntity? = null

        override suspend fun countByUri(uri: String): Int = 0

        override suspend fun deleteById(id: Long) = Unit

        override suspend fun deleteForNote(noteId: Long) = Unit
    }

    private companion object {
        const val TOKEN = "test-session-token"
    }
}
