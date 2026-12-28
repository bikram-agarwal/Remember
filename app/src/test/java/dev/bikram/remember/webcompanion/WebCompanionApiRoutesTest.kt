package dev.bikram.remember.webcompanion

import androidx.compose.ui.graphics.Color
import dev.bikram.remember.data.ActionType
import dev.bikram.remember.data.AttachmentDao
import dev.bikram.remember.data.ChecklistItemDao
import dev.bikram.remember.data.ChecklistItemEntity
import dev.bikram.remember.data.ColorSource
import dev.bikram.remember.data.MediaCopyResult
import dev.bikram.remember.data.NoteAction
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
import dev.bikram.remember.data.ThemeMode
import dev.bikram.remember.data.ThemeState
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
import java.io.File

/**
 * Route-level checks for the web companion API on top of a real [NoteRepository] with in-memory DAOs.
 *
 * One class on purpose: the harness, store and fake DAOs every route test shares are private members of it.
 */
@Suppress("LargeClass")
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
    fun `a note's notification actions are listed, and a shortcut's intent is not`() =
        runBlocking {
            val harness = Harness()
            harness.store.put(
                note(
                    1,
                    actions =
                        listOf(
                            NoteAction(ActionType.CALL_NUMBER, "Call Mom", "+1 555 0100", extra = "Mom"),
                            NoteAction(ActionType.OPEN_SHORTCUT, "Open tickets", "intent:#Intent;secret;end", extra = "Tickets"),
                        ),
                ),
            )

            val dto = json.decodeFromString<WebNoteDto>(harness.get("/api/notes/1").text())

            // The shortcut's intent stays on the phone; only a link to its picture goes out (a call with no saved avatar has none).
            assertEquals(
                listOf(
                    WebActionDto("CALL_NUMBER", "Call Mom", "+1 555 0100", "Mom"),
                    WebActionDto("OPEN_SHORTCUT", "Open tickets", "", "Tickets"),
                ),
                dto.actions.map { it.copy(iconUrl = null) },
            )
            assertNull(dto.actions[0].iconUrl)
            assertTrue(dto.actions[1].iconUrl!!.startsWith("/api/media/action-icon/1/1?exp="))
            assertTrue(dto.actions.none { "secret" in it.details })
        }

    @Test
    fun `saving without actions keeps the note's action, contact name and icon`() =
        runBlocking {
            val harness = Harness()
            val action = NoteAction(ActionType.CALL_NUMBER, "Call Mom", "+1 555 0100", extra = "Mom", iconData = "icon")
            harness.store.put(note(1, actions = listOf(action)))

            assertEquals(200, harness.put(1, """{"kind":"NOTE","title":"Renamed","body":""}""").statusCode)

            assertEquals(
                listOf(action),
                harness.store.notes
                    .getValue(1)
                    .actions,
            )
        }

    @Test
    fun `a typed-in number is saved exactly as typed and an explicit empty list removes the action`() =
        runBlocking {
            val harness = Harness()
            harness.store.put(note(1))

            val set =
                harness.put(
                    1,
                    """{"kind":"NOTE","title":"t","actions":[{"type":"CALL_NUMBER","title":" Call the dentist ","details":" 555-0100 ext. 12 "}]}""",
                )

            assertEquals(200, set.statusCode)
            assertEquals(
                listOf(NoteAction(ActionType.CALL_NUMBER, "Call the dentist", "555-0100 ext. 12", extra = null, iconData = null)),
                harness.store.notes
                    .getValue(1)
                    .actions,
            )

            assertEquals(200, harness.put(1, """{"kind":"NOTE","title":"t","actions":[]}""").statusCode)
            assertTrue(
                harness.store.notes
                    .getValue(1)
                    .actions
                    .isEmpty(),
            )
        }

    @Test
    fun `relabelling an action keeps its contact name and icon but a new target drops them`() =
        runBlocking {
            val harness = Harness()
            harness.store.put(note(1, actions = listOf(NoteAction(ActionType.CALL_NUMBER, "Call Mom", "+1 555 0100", extra = "Mom", iconData = "icon"))))

            harness.put(1, """{"kind":"NOTE","title":"t","actions":[{"type":"CALL_NUMBER","title":"Call Mama","details":"+1 555 0100"}]}""")
            assertEquals(
                listOf(NoteAction(ActionType.CALL_NUMBER, "Call Mama", "+1 555 0100", extra = "Mom", iconData = "icon")),
                harness.store.notes
                    .getValue(1)
                    .actions,
            )

            harness.put(1, """{"kind":"NOTE","title":"t","actions":[{"type":"CALL_NUMBER","title":"Call Mama","details":"+1 555 0199"}]}""")
            assertEquals(
                listOf(NoteAction(ActionType.CALL_NUMBER, "Call Mama", "+1 555 0199", extra = null, iconData = null)),
                harness.store.notes
                    .getValue(1)
                    .actions,
            )
        }

    @Test
    fun `an action that acts on the note itself ignores any target sent with it`() =
        runBlocking {
            val harness = Harness()
            harness.store.put(note(1))

            harness.put(1, """{"kind":"NOTE","title":"t","actions":[{"type":"COPY_TO_CLIPBOARD","title":"Copy","details":"ignored"}]}""")

            assertEquals(
                listOf(NoteAction(ActionType.COPY_TO_CLIPBOARD, "Copy", "")),
                harness.store.notes
                    .getValue(1)
                    .actions,
            )
        }

    @Test
    fun `open app and open shortcut can be kept and relabelled but never created or retargeted`() =
        runBlocking {
            val harness = Harness()
            val app = NoteAction(ActionType.OPEN_APP, "Open Chrome", "com.android.chrome", extra = "Chrome", iconData = "icon")
            harness.store.put(note(1, actions = listOf(app)))
            harness.store.put(note(2))

            // Relabelled: the phone's package, name and icon stay.
            val relabel = harness.put(1, """{"kind":"NOTE","title":"t","actions":[{"type":"OPEN_APP","title":"Browser","details":"evil.package"}]}""")
            assertEquals(200, relabel.statusCode)
            assertEquals(
                listOf(app.copy(title = "Browser")),
                harness.store.notes
                    .getValue(1)
                    .actions,
            )

            // Created on a note that has none, or pointed at the other kind: refused, nothing changes.
            assertEquals(400, harness.put(2, """{"kind":"NOTE","title":"t","actions":[{"type":"OPEN_APP","title":"x","details":"a.b"}]}""").statusCode)
            assertEquals(400, harness.put(1, """{"kind":"NOTE","title":"t","actions":[{"type":"OPEN_SHORTCUT","title":"x"}]}""").statusCode)
            assertEquals(400, harness.post("/api/notes", """{"kind":"NOTE","title":"t","actions":[{"type":"OPEN_APP","title":"x","details":"a.b"}]}""").statusCode)
            assertTrue(
                harness.store.notes
                    .getValue(2)
                    .actions
                    .isEmpty(),
            )
            assertEquals(
                listOf(app.copy(title = "Browser")),
                harness.store.notes
                    .getValue(1)
                    .actions,
            )
        }

    @Test
    fun `an action the phone would not accept is refused and the note is left alone`() =
        runBlocking {
            val harness = Harness()
            harness.store.put(note(1))
            val rejected =
                listOf(
                    """{"type":"NOT_A_TYPE","title":"x","details":"y"}""",
                    """{"type":"CALL_NUMBER","title":"","details":"555 0100"}""",
                    """{"type":"CALL_NUMBER","title":"Call","details":""}""",
                    """{"type":"CALL_NUMBER","title":"Call","details":"Mom"}""",
                    """{"type":"SEND_MESSAGE","title":"Text","details":"call me maybe"}""",
                    """{"type":"SEND_EMAIL","title":"Mail","details":"not-an-email"}""",
                    """{"type":"OPEN_LINK","title":"Open","details":" "}""",
                )

            rejected.forEach { action ->
                val response = harness.put(1, """{"kind":"NOTE","title":"changed","actions":[$action]}""")
                assertEquals(action, 400, response.statusCode)
            }
            val stored = harness.store.notes.getValue(1)
            assertEquals("t1", stored.title)
            assertTrue(stored.actions.isEmpty())
        }

    @Test
    fun `every kind of action the browser may set is accepted`() =
        runBlocking {
            val harness = Harness()
            harness.store.put(note(1))
            val accepted =
                listOf(
                    """{"type":"SEND_MESSAGE","title":"Text","details":"+44 20 7946 0958"}""" to ActionType.SEND_MESSAGE,
                    """{"type":"SEND_EMAIL","title":"Mail","details":"me@example.org"}""" to ActionType.SEND_EMAIL,
                    """{"type":"GET_DIRECTIONS","title":"Go","details":"1 Main St, Springfield"}""" to ActionType.GET_DIRECTIONS,
                    """{"type":"OPEN_LINK","title":"Open","details":"example.org/page"}""" to ActionType.OPEN_LINK,
                    """{"type":"SHARE_CONTENT","title":"Share"}""" to ActionType.SHARE_CONTENT,
                    """{"type":"MARK_AS_DONE","title":"Done"}""" to ActionType.MARK_AS_DONE,
                    """{"type":"SNOOZE","title":"Later"}""" to ActionType.SNOOZE,
                )

            accepted.forEach { (action, type) ->
                assertEquals(action, 200, harness.put(1, """{"kind":"NOTE","title":"t","actions":[$action]}""").statusCode)
                assertEquals(
                    type,
                    harness.store.notes
                        .getValue(1)
                        .actions
                        .single()
                        .type,
                )
            }
        }

    @Test
    fun `only the first action is kept, as on the phone`() =
        runBlocking {
            val harness = Harness()
            harness.store.put(note(1))

            harness.put(
                1,
                """{"kind":"NOTE","title":"t","actions":[{"type":"SNOOZE","title":"Later"},{"type":"MARK_AS_DONE","title":"Done"}]}""",
            )

            assertEquals(
                listOf(NoteAction(ActionType.SNOOZE, "Later", "")),
                harness.store.notes
                    .getValue(1)
                    .actions,
            )
        }

    @Test
    fun `saving can change the visibility and leaving it out keeps it`() =
        runBlocking {
            val harness = Harness()
            harness.store.put(note(1))

            harness.put(1, """{"kind":"NOTE","title":"a","body":"","visibility":"PRIVATE"}""")
            assertEquals(
                Visibility.PRIVATE,
                harness.store.notes
                    .getValue(1)
                    .visibility,
            )

            harness.put(1, """{"kind":"NOTE","title":"b","body":""}""")
            assertEquals(
                Visibility.PRIVATE,
                harness.store.notes
                    .getValue(1)
                    .visibility,
            )

            harness.put(1, """{"kind":"NOTE","title":"c","body":"","visibility":"nonsense"}""")
            assertEquals(
                Visibility.PRIVATE,
                harness.store.notes
                    .getValue(1)
                    .visibility,
            )

            // Secret goes through, after which this browser (locked notes off) no longer sees the note.
            assertEquals(200, harness.put(1, """{"kind":"NOTE","title":"d","body":"","visibility":"SECRET"}""").statusCode)
            assertEquals(
                Visibility.SECRET,
                harness.store.notes
                    .getValue(1)
                    .visibility,
            )
            assertEquals(404, harness.get("/api/notes/1").statusCode)
        }

    @Test
    fun `saving a stale copy is rejected but a current one goes through`() =
        runBlocking {
            val harness = Harness()
            harness.store.put(note(1, updatedAt = 5_000L))

            val stale = harness.put(1, """{"kind":"NOTE","title":"mine","baseUpdatedAt":4000}""")
            assertEquals(409, stale.statusCode)
            assertEquals(
                "t1",
                harness.store.notes
                    .getValue(1)
                    .title,
            )

            val current = harness.put(1, """{"kind":"NOTE","title":"mine","baseUpdatedAt":5000}""")
            assertEquals(200, current.statusCode)
            assertEquals(
                "mine",
                harness.store.notes
                    .getValue(1)
                    .title,
            )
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
            assertEquals(
                "t1",
                harness.store.notes
                    .getValue(1)
                    .title,
            )
            assertEquals(
                "t2",
                harness.store.notes
                    .getValue(2)
                    .title,
            )

            // Ticking a checklist row is a content change too.
            assertEquals(403, harness.post("/api/notes/3/checklist/10/toggle", "{}").statusCode)
            assertEquals(listOf(false), harness.store.itemStates())

            // The way back stays open (moving between shelves is not an edit), and then saving works again.
            assertEquals(200, harness.post("/api/notes/batch", """{"ids":[1],"action":"unarchive"}""").statusCode)
            assertEquals(200, harness.put(1, """{"kind":"NOTE","title":"mine","body":"x"}""").statusCode)
            assertEquals(
                "mine",
                harness.store.notes
                    .getValue(1)
                    .title,
            )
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
            assertTrue(
                "recurring note rolls forward",
                harness.store.notes
                    .getValue(1)
                    .reminderAt!! > nineAm,
            )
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
            assertTrue(
                harness.store.notes
                    .getValue(1)
                    .archived,
            )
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
            assertEquals(200, harness.getWithToken("/api/notes", harness.tokenFrom(ok)).statusCode)
        }

    @Test
    fun `pairing gives each browser a token of its own and spends the PIN`() =
        runBlocking {
            val harness = Harness()
            val firefox = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0"

            val first = harness.auth("123456", userAgent = firefox)
            assertEquals(200, first.statusCode)
            val token = harness.tokenFrom(first)
            assertTrue(token != TOKEN)
            assertEquals(200, harness.getWithToken("/api/notes", token).statusCode)
            assertEquals(
                "Firefox on Windows",
                harness.sessions.list
                    .first { it.tokenHash == WebSessions.hashToken(token) }
                    .label,
            )

            // The PIN just got used up: the same one is refused, the new one works.
            assertEquals(401, harness.auth("123456").statusCode)
            assertEquals(200, harness.auth(harness.sessions.pin).statusCode)
            assertEquals(3, harness.sessions.list.size)
            // Nothing readable is stored: only hashes.
            assertTrue(harness.sessions.list.none { it.tokenHash == token })
        }

    @Test
    fun `the token is only accepted in the Authorization header, never in the URL`() =
        runBlocking {
            val harness = Harness()

            assertEquals(200, harness.getWithToken("/api/notes", TOKEN).statusCode)
            assertEquals(401, harness.getWithToken("/api/notes", null, query = mapOf("token" to TOKEN)).statusCode)
            assertEquals(401, harness.getWithToken("/api/notes", "not-a-token").statusCode)
        }

    @Test
    fun `signing a browser out ends that one and leaves the others`() =
        runBlocking {
            val harness = Harness()
            val other = harness.tokenFrom(harness.auth("123456"))

            assertEquals(200, harness.getWithToken("/api/logout", other, method = "POST").statusCode)

            assertEquals(401, harness.getWithToken("/api/notes", other).statusCode)
            assertEquals(200, harness.getWithToken("/api/notes", TOKEN).statusCode)
        }

    @Test
    fun `a browser unused for a month has to pair again, and using it keeps it paired`() =
        runBlocking {
            val day = 24 * 60 * 60 * 1000L
            var now = 10_000L
            val harness = Harness(clock = { now })

            now += 20 * day
            assertEquals(200, harness.getWithToken("/api/notes", TOKEN).statusCode)
            now += 20 * day // 40 days after pairing, but only 20 since it was last used
            assertEquals(200, harness.getWithToken("/api/notes", TOKEN).statusCode)

            now += 31 * day
            assertEquals(401, harness.getWithToken("/api/notes", TOKEN).statusCode)
        }

    @Test
    fun `last used is only written about once a minute`() =
        runBlocking {
            var now = 10_000L
            val harness = Harness(clock = { now })

            repeat(5) { harness.getWithToken("/api/notes", TOKEN) }
            assertEquals(0, harness.sessions.touches)

            now += 61_000L
            repeat(5) { harness.getWithToken("/api/notes", TOKEN) }
            assertEquals(1, harness.sessions.touches)
        }

    @Test
    fun `a picture opens with its signed link alone, and only that picture`() =
        runBlocking {
            var now = 10_000L
            val harness = Harness(clock = { now }, mediaReader = { byteArrayOf(1, 2, 3) to "image/png" })
            harness.store.put(note(1, pictureUri = "file:///a.png"))
            harness.store.put(note(2, pictureUri = "file:///b.png"))

            val listed = json.decodeFromString<WebNotesResponse>(harness.get("/api/notes").text())
            val link = listed.notes.first { it.id == 1L }.heroUrl!!
            assertTrue(link.startsWith("/api/media/hero/1?exp="))
            val (path, query) = link.split('?')
            val params = query.split('&').associate { it.substringBefore('=') to it.substringAfter('=') }

            // No Authorization header at all: the signature is the only credential.
            assertEquals(200, harness.getWithToken(path, null, query = params).statusCode)
            // Tampered, wrong picture, a link on another route, and an expired one are all refused.
            assertEquals(401, harness.getWithToken(path, null, query = params + ("sig" to "x" + params.getValue("sig"))).statusCode)
            assertEquals(401, harness.getWithToken("/api/media/hero/2", null, query = params).statusCode)
            assertEquals(401, harness.getWithToken("/api/notes", null, query = params).statusCode)

            // Listing again within the hour gives the very same link, so the browser can keep the picture cached.
            now += 30 * 60 * 1000L
            val relisted = json.decodeFromString<WebNotesResponse>(harness.get("/api/notes").text())
            assertEquals(link, relisted.notes.first { it.id == 1L }.heroUrl)
            assertEquals(200, harness.getWithToken(path, null, query = params).statusCode)

            now += 3 * 60 * 60 * 1000L
            assertEquals(401, harness.getWithToken(path, null, query = params).statusCode)
        }

    @Test
    fun `an action's picture is offered with a signed link and served as the phone draws it`() =
        runBlocking {
            val avatar = byteArrayOf(9, 8, 7)
            val harness =
                Harness(
                    actionIcon = { action -> avatar.takeIf { action.type != ActionType.OPEN_SHORTCUT } },
                )
            harness.store.put(
                note(
                    1,
                    actions = listOf(NoteAction(ActionType.CALL_NUMBER, "Call Mom", "+15550100", extra = "Mom", iconData = "AAAA")),
                ),
            )
            // No avatar saved for the number, nothing to link; an app and a shortcut can be drawn from the phone.
            harness.store.put(note(2, actions = listOf(NoteAction(ActionType.CALL_NUMBER, "Call", "+15550101"))))
            harness.store.put(note(3, actions = listOf(NoteAction(ActionType.OPEN_APP, "Open Chrome", "com.android.chrome", extra = "Chrome"))))
            harness.store.put(note(4, actions = listOf(NoteAction(ActionType.OPEN_SHORTCUT, "Open tickets", "intent:#Intent;end"))))
            harness.store.put(note(5, actions = listOf(NoteAction(ActionType.OPEN_LINK, "Open", "https://example.com"))))

            val listed = json.decodeFromString<WebNotesResponse>(harness.get("/api/notes").text()).notes.associateBy { it.id }

            fun iconOf(id: Long): String? {
                val actions = listed.getValue(id).actions
                return actions.single().iconUrl
            }
            val link = iconOf(1)!!
            assertTrue(link.startsWith("/api/media/action-icon/1/0?exp="))
            assertNull(iconOf(2))
            assertTrue(iconOf(3)!!.startsWith("/api/media/action-icon/3/0?exp="))
            assertTrue(iconOf(4)!!.startsWith("/api/media/action-icon/4/0?exp="))
            assertNull(iconOf(5))

            val (path, query) = link.split('?')
            val params = query.split('&').associate { it.substringBefore('=') to it.substringAfter('=') }
            // The signed link alone opens it, as a picture that can't run script.
            val served = harness.getWithToken(path, null, query = params)
            assertEquals(200, served.statusCode)
            assertEquals("image/png", served.contentType)
            assertEquals(avatar.toList(), served.body.toList())
            assertEquals("sandbox", served.extraHeaders["Content-Security-Policy"])
            assertEquals(401, harness.getWithToken(path, null, query = params + ("sig" to "x" + params.getValue("sig"))).statusCode)
            assertEquals(401, harness.getWithToken("/api/media/action-icon/3/0", null, query = params).statusCode)

            // When the phone can't find the picture, the page is told so and keeps its symbol.
            val shortcut = iconOf(4)!!.split('?')
            val shortcutParams = shortcut[1].split('&').associate { it.substringBefore('=') to it.substringAfter('=') }
            assertEquals(404, harness.getWithToken(shortcut[0], null, query = shortcutParams).statusCode)
        }

    @Test
    fun `a hidden note's action picture is not served`() =
        runBlocking {
            val harness = Harness(actionIcon = { byteArrayOf(1) })
            harness.store.put(
                note(1, locked = true, actions = listOf(NoteAction(ActionType.CALL_NUMBER, "Call", "+15550100", iconData = "AAAA"))),
            )
            val signed = harness.mediaSigner.sign("/api/media/action-icon/1/0")
            val (path, query) = signed.split('?')
            val params = query.split('&').associate { it.substringBefore('=') to it.substringAfter('=') }
            assertEquals(404, harness.getWithToken(path, null, query = params).statusCode)
        }

    @Test
    fun `a cover's framing from the phone is passed on, and nothing else is invented`() =
        runBlocking {
            val harness = Harness()
            harness.store.put(note(1, pictureUri = "file:///a.png").copy(pictureHeroFraming = """{"v":1,"fx":0.25,"fy":0.75,"z":2.5}"""))
            harness.store.put(note(2, pictureUri = "file:///b.png"))
            harness.store.put(note(3, pictureUri = "file:///c.png").copy(pictureHeroFraming = "not json"))
            // Out-of-range values are brought back in range the way the phone does, and a framing with no picture is never shown.
            harness.store.put(note(4, pictureUri = "file:///d.png").copy(pictureHeroFraming = """{"v":1,"fx":3,"fy":-1,"z":99}"""))
            harness.store.put(note(5).copy(pictureHeroFraming = """{"v":1,"fx":0.1,"fy":0.1,"z":2.0}"""))

            val listed = json.decodeFromString<WebNotesResponse>(harness.get("/api/notes").text()).notes.associateBy { it.id }
            assertEquals(WebHeroFramingDto(x = 0.25f, y = 0.75f, zoom = 2.5f), listed.getValue(1).heroFraming)
            assertNull(listed.getValue(2).heroFraming)
            assertNull(listed.getValue(3).heroFraming)
            assertEquals(WebHeroFramingDto(x = 1f, y = 0f, zoom = 8f), listed.getValue(4).heroFraming)
            assertNull(listed.getValue(5).heroFraming)
        }

    @Test
    fun `a socket ticket opens one connection, briefly`() =
        runBlocking {
            var now = 10_000L
            val harness = Harness(clock = { now })

            fun ticket() = json.decodeFromString<WebTicketResponse>(harness.getWithToken("/api/ws-ticket", TOKEN, method = "POST").text()).ticket

            val first = ticket()
            assertTrue(harness.socketAllowed(query = mapOf("ticket" to first)))
            assertFalse(harness.socketAllowed(query = mapOf("ticket" to first))) // already used

            val stale = ticket()
            now += WebSocketTickets.TTL_MS + 1
            assertFalse(harness.socketAllowed(query = mapOf("ticket" to stale)))

            assertFalse(harness.socketAllowed(query = mapOf("token" to TOKEN))) // the token in a URL is no credential
            assertTrue(harness.socketAllowed(headers = mapOf("authorization" to "Bearer $TOKEN")))
            assertEquals(401, harness.getWithToken("/api/ws-ticket", null, method = "POST").statusCode)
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
            assertEquals(
                "- [ ] milk\n- [x] eggs",
                harness.store.notes
                    .getValue(1)
                    .body,
            )
            assertEquals(
                NoteKind.NOTE,
                harness.store.notes
                    .getValue(1)
                    .kind,
            )
        }

    @Test
    fun `turning a plain list note into a checklist keeps its lines as items`() =
        runBlocking {
            val harness = Harness()
            harness.store.put(note(1, body = "- milk\n- eggs"))

            val response = harness.put(1, """{"kind":"LIST","title":"Shopping","body":"- milk\n- eggs"}""")

            assertEquals(200, response.statusCode)
            assertEquals(
                listOf("milk", "eggs"),
                harness.store.items.values
                    .map { it.text },
            )
        }

    @Test
    fun `the list carries the phone's accent colour and each note's icon`() =
        runBlocking {
            val harness = Harness(accent = "#123456")
            harness.store.put(note(1, iconKey = "emoji:🎉"))
            harness.store.put(note(2, kind = NoteKind.LIST))
            harness.store.put(note(3))
            harness.store.put(note(4, iconKey = "drawable:ic_brand_netflix"))

            val parsed = json.decodeFromString<WebNotesResponse>(harness.get("/api/notes").text())

            assertEquals("#123456", parsed.accent)
            val icons = parsed.notes.associate { it.id to it.icon }
            assertEquals(WebIconDto(type = "emoji", value = "🎉"), icons[1L])
            assertEquals(WebIconDto(type = "symbol", value = "checklist", placeholder = true), icons[2L])
            assertEquals(WebIconDto(type = "symbol", value = "feed", placeholder = true), icons[3L])
            // A bundled brand image is drawn by the page from the PNG the phone serves, not swapped for the default.
            assertEquals(WebIconDto(type = "image", value = "ic_brand_netflix"), icons[4L])
        }

    @Test
    fun `saving without an icon keeps the note's icon, an empty one goes back to the default`() =
        runBlocking {
            val harness = Harness()
            harness.store.put(note(1, iconKey = "emoji:🎉"))

            assertEquals(200, harness.put(1, """{"kind":"NOTE","title":"a","body":""}""").statusCode)
            assertEquals("emoji:🎉", harness.stored(1).iconKey)

            assertEquals(200, harness.put(1, """{"kind":"NOTE","title":"a","body":"","icon":""}""").statusCode)
            assertNull(harness.stored(1).iconKey)
        }

    @Test
    fun `a note takes any icon the phone's picker could store`() =
        runBlocking {
            val harness = Harness()
            harness.store.put(note(1))

            listOf("emoji:🙂", "emoji:🇮🇳", "symbol_filled:note", "symbol_outlined:note", "drawable:ic_brand_netflix").forEach { icon ->
                assertEquals(icon, 200, harness.put(1, """{"kind":"NOTE","title":"a","body":"","icon":"$icon"}""").statusCode)
                assertEquals(icon, harness.stored(1).iconKey)
            }

            // A new note can be created with one too.
            val created = harness.post("/api/notes", """{"kind":"NOTE","title":"new","body":"","icon":"emoji:🚀"}""")
            assertEquals(201, created.statusCode)
            assertEquals("emoji:🚀", json.decodeFromString<WebNoteDto>(created.text()).let { harness.stored(it.id).iconKey })
        }

    @Test
    fun `an icon the phone's picker could never store is refused and the note is left alone`() =
        runBlocking {
            val harness = Harness()
            harness.store.put(note(1, iconKey = "emoji:🎉"))

            listOf("emoji:two😀😀", "emoji:", "emoji:abc", "symbol:not_a_real_symbol", "drawable:ic_launcher", "drawable:../etc/passwd", "javascript:alert(1)", "feed").forEach { icon ->
                val response = harness.put(1, """{"kind":"NOTE","title":"changed","body":"","icon":"$icon"}""")
                assertEquals(icon, 400, response.statusCode)
            }
            assertEquals("emoji:🎉", harness.stored(1).iconKey)
            assertEquals("t1", harness.stored(1).title)
            assertEquals(400, harness.post("/api/notes", """{"kind":"NOTE","title":"new","body":"","icon":"nonsense"}""").statusCode)
            assertEquals(1, harness.storedNotes().size)
        }

    @Test
    fun `the icon grid comes from the phone, for a paired browser only`() =
        runBlocking {
            val seen = mutableListOf<String>()
            val listing = WebIconListingDto(listOf(WebIconCategoryDto("Matches", listOf(WebIconChoiceDto(key = "symbol:note", label = "Note", symbol = "note")))))
            val harness =
                Harness(
                    iconListing = { query ->
                        seen += query
                        listing
                    },
                )

            val everything = harness.get("/api/icons")
            assertEquals(200, everything.statusCode)
            assertEquals(listing, json.decodeFromString<WebIconListingDto>(everything.text()))
            val searched = harness.getWithToken("/api/icons", token = TOKEN, query = mapOf("q" to "note"))
            assertEquals(listing, json.decodeFromString<WebIconListingDto>(searched.text()))
            assertEquals(listOf("", "note"), seen)

            assertEquals(401, harness.getWithToken("/api/icons", token = null).statusCode)
            assertEquals(401, harness.getWithToken("/api/icons", token = "not-a-token").statusCode)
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

    @Test
    fun `the list tells the page whether the phone uses pure black`() =
        runBlocking {
            assertTrue(json.decodeFromString<WebNotesResponse>(Harness(pureBlack = true).get("/api/notes").text()).pureBlack)
            assertFalse(json.decodeFromString<WebNotesResponse>(Harness().get("/api/notes").text()).pureBlack)
        }

    @Test
    fun `the list tells the page whether the phone uses liquid glass`() =
        runBlocking {
            assertTrue(json.decodeFromString<WebNotesResponse>(Harness(liquidGlass = true).get("/api/notes").text()).liquidGlass)
            assertFalse(json.decodeFromString<WebNotesResponse>(Harness().get("/api/notes").text()).liquidGlass)
        }

    @Test
    fun `pure black follows the phone's switch and is never on in Light mode`() {
        // On, in the modes where the phone itself can be dark (the page decides for itself when it is dark).
        assertTrue(webPureBlack(ThemeState(themeMode = ThemeMode.DARK, useBlackTheme = true)))
        assertTrue(webPureBlack(ThemeState(themeMode = ThemeMode.SYSTEM, useBlackTheme = true)))
        // Off when the switch is off...
        assertFalse(webPureBlack(ThemeState(themeMode = ThemeMode.DARK, useBlackTheme = false)))
        // ...and in Light mode, where the phone hides the switch and ignores whatever it was left at.
        assertFalse(webPureBlack(ThemeState(themeMode = ThemeMode.LIGHT, useBlackTheme = true)))
    }

    @Test
    fun `a picture uploaded from the browser becomes the note's cover, with a crop of its own`() =
        runBlocking {
            val media = FakeMediaStore()
            val harness = Harness(mediaStore = media)
            harness.store.put(note(1, pictureUri = "file:///old.jpg").copy(pictureHeroFraming = """{"v":1,"fx":0.2,"fy":0.2,"z":2.0}"""))
            val before = json.decodeFromString<WebNoteDto>(harness.get("/api/notes/1").text())

            val response = harness.upload("PUT", "/api/notes/1/hero", byteArrayOf(1, 2, 3), mapOf("content-type" to "image/png"))

            assertEquals(200, response.statusCode)
            val updated = json.decodeFromString<WebNoteDto>(response.text())
            assertTrue(updated.hasPicture)
            val sentHero = media.heroes.single()
            assertEquals(listOf<Byte>(1, 2, 3), sentHero.bytes.toList())
            assertEquals("image/png", sentHero.mimeType)
            assertEquals("file:///stored/hero-1.jpg", harness.stored(1).pictureUri)
            // The old picture's crop would be wrong for a different picture.
            assertNull(harness.stored(1).pictureHeroFraming)
            // The link changes with the picture, so the browser doesn't keep showing the cached old one.
            assertTrue(updated.heroUrl != before.heroUrl)
            assertTrue(updated.heroUrl!!.contains("&v="))
        }

    @Test
    fun `taking the cover off clears it and its crop`() =
        runBlocking {
            val harness = Harness(mediaStore = FakeMediaStore())
            harness.store.put(note(1, pictureUri = "file:///old.jpg").copy(pictureHeroFraming = """{"v":1,"fx":0.2,"fy":0.2,"z":2.0}"""))

            val response = harness.delete("/api/notes/1/hero")

            assertEquals(200, response.statusCode)
            assertFalse(json.decodeFromString<WebNoteDto>(response.text()).hasPicture)
            assertNull(harness.stored(1).pictureUri)
            assertNull(harness.stored(1).pictureHeroFraming)
            // Again, with nothing there to take off: still fine.
            assertEquals(200, harness.delete("/api/notes/1/hero").statusCode)
        }

    @Test
    fun `an upload that isn't a picture, or is for a note that can't take it, changes nothing`() =
        runBlocking {
            val media = FakeMediaStore(picture = false)
            val harness = Harness(mediaStore = media)
            harness.store.put(note(1))
            harness.store.put(note(2, archived = true))
            harness.store.put(note(3, trashed = true))
            harness.store.put(note(4, locked = true))
            val png = mapOf("content-type" to "image/png")

            assertEquals(415, harness.upload("PUT", "/api/notes/1/hero", byteArrayOf(1), png).statusCode)
            media.picture = true
            // Archived and trashed notes are read-only, as on the phone.
            assertEquals(403, harness.upload("PUT", "/api/notes/2/hero", byteArrayOf(1), png).statusCode)
            assertEquals(403, harness.upload("PUT", "/api/notes/3/hero", byteArrayOf(1), png).statusCode)
            assertEquals(403, harness.delete("/api/notes/2/hero").statusCode)
            // A hidden note answers like a missing one.
            assertEquals(404, harness.upload("PUT", "/api/notes/4/hero", byteArrayOf(1), png).statusCode)
            assertEquals(404, harness.upload("PUT", "/api/notes/99/hero", byteArrayOf(1), png).statusCode)
            // Saving can fail too (disk full): reported, nothing changes.
            media.fails = true
            assertEquals(500, harness.upload("PUT", "/api/notes/1/hero", byteArrayOf(1), png).statusCode)

            assertTrue(media.heroes.isEmpty())
            assertTrue(harness.storedNotes().all { it.pictureUri == null })
        }

    @Test
    fun `a file uploaded from the browser is attached under a clean name, and can be removed again`() =
        runBlocking {
            val media = FakeMediaStore()
            val harness = Harness(mediaStore = media)
            harness.store.put(note(1))
            harness.store.put(note(2))
            harness.store.putAttachment(NoteAttachmentEntity(id = 77, noteId = 2, uri = "file:///other", displayName = "other.txt"))

            val response =
                harness.upload(
                    "POST",
                    "/api/notes/1/attachments",
                    "hello".toByteArray(),
                    // "../evil/é report+1.pdf", percent-encoded the way the page sends it.
                    mapOf("content-type" to "application/pdf; charset=binary", "x-file-name" to "..%2Fevil%2F%C3%A9%20report+1.pdf"),
                )

            assertEquals(201, response.statusCode)
            val attachment = json.decodeFromString<WebNoteDto>(response.text()).attachments.single()
            // Path pieces and the leading dots are gone; the + is a plus, not a space.
            assertEquals("evilé report+1.pdf", attachment.displayName)
            assertEquals("application/pdf", attachment.mimeType)
            val sentFile = media.attachments.single()
            assertEquals("hello", sentFile.bytes.toString(Charsets.UTF_8))

            // A file with no name at all still gets one.
            val unnamed = harness.upload("POST", "/api/notes/1/attachments", byteArrayOf(9))
            assertEquals(
                listOf("evilé report+1.pdf", "attachment"),
                json.decodeFromString<WebNoteDto>(unnamed.text()).attachments.map { it.displayName },
            )

            // Another note's attachment can't be removed through this one; this note's own can.
            assertEquals(404, harness.delete("/api/notes/1/attachments/77").statusCode)
            assertEquals(1, harness.storedAttachments().count { it.noteId == 2L })
            assertEquals(200, harness.delete("/api/notes/1/attachments/${attachment.id}").statusCode)
            assertEquals(listOf("attachment"), json.decodeFromString<WebNoteDto>(harness.get("/api/notes/1").text()).attachments.map { it.displayName })
        }

    @Test
    fun `attachments can't be added to or removed from an archived or trashed note`() =
        runBlocking {
            val harness = Harness(mediaStore = FakeMediaStore())
            harness.store.put(note(1, archived = true))
            harness.store.put(note(2, trashed = true))
            harness.store.putAttachment(NoteAttachmentEntity(id = 5, noteId = 1, uri = "file:///a", displayName = "a.txt"))

            assertEquals(403, harness.upload("POST", "/api/notes/1/attachments", byteArrayOf(1)).statusCode)
            assertEquals(403, harness.upload("POST", "/api/notes/2/attachments", byteArrayOf(1)).statusCode)
            assertEquals(403, harness.delete("/api/notes/1/attachments/5").statusCode)
            assertEquals(1, harness.store.attachments.size)
        }

    @Test
    fun `the server only spools a file upload from a paired browser, and only up to the limit`() {
        val harness = Harness(mediaStore = FakeMediaStore())

        fun length(bytes: Long) = mapOf("content-length" to bytes.toString())

        // Ordinary JSON requests are read into memory as before, whatever the route.
        assertEquals(BodyPolicy.InMemory, harness.policy("PUT", "/api/notes/1", length(500)))
        assertEquals(BodyPolicy.InMemory, harness.policy("POST", "/api/notes", length(500)))
        assertEquals(BodyPolicy.InMemory, harness.policy("DELETE", "/api/notes/1/hero"))
        assertEquals(BodyPolicy.InMemory, harness.policy("GET", "/api/notes/1/attachments"))

        // The two upload routes spool, up to the limit.
        assertEquals(BodyPolicy.Spool(WebCompanionApi.MAX_UPLOAD_BYTES), harness.policy("PUT", "/api/notes/1/hero", length(1_000)))
        assertEquals(BodyPolicy.Spool(WebCompanionApi.MAX_UPLOAD_BYTES), harness.policy("POST", "/api/notes/1/attachments", length(WebCompanionApi.MAX_UPLOAD_BYTES)))

        // Turned away before a byte is read: not signed in, nothing to read, too big.
        val signedOut = harness.policy("PUT", "/api/notes/1/hero", length(1_000), token = null) as BodyPolicy.Refuse
        assertEquals(401, signedOut.response.statusCode)
        assertEquals(400, (harness.policy("PUT", "/api/notes/1/hero") as BodyPolicy.Refuse).response.statusCode)
        assertEquals(400, (harness.policy("PUT", "/api/notes/1/hero", length(0)) as BodyPolicy.Refuse).response.statusCode)
        val tooBig = harness.policy("POST", "/api/notes/1/attachments", length(WebCompanionApi.MAX_UPLOAD_BYTES + 1)) as BodyPolicy.Refuse
        assertEquals(413, tooBig.response.statusCode)
        assertTrue(tooBig.response.text().contains("25 MB"))
    }

    @Test
    fun `uploading is left out when the phone has nowhere to put the file, and the limit is told to the page`() =
        runBlocking {
            val harness = Harness()
            harness.store.put(note(1))

            assertEquals(404, harness.upload("PUT", "/api/notes/1/hero", byteArrayOf(1)).statusCode)
            assertEquals(404, harness.upload("POST", "/api/notes/1/attachments", byteArrayOf(1)).statusCode)
            assertEquals(WebCompanionApi.MAX_UPLOAD_BYTES, json.decodeFromString<WebNotesResponse>(harness.get("/api/notes").text()).maxUploadBytes)
        }

    @Test
    fun `a browser pairs by QR code once the owner taps Connect`() =
        runBlocking {
            val harness = Harness()
            val edge = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/120.0 Safari/537.36 Edg/120.0"

            val asked = json.decodeFromString<WebPairRequestResponse>(harness.pairRequest(userAgent = edge, peer = "192.168.1.20").text())
            assertEquals(asked.id, PairingLink.parse(asked.link))
            assertEquals("remember://pair?id=${asked.id}", asked.link)
            assertTrue(asked.code.matches(Regex("\\d{4}")))
            assertEquals("pending", harness.pairStatusOf(asked).status)
            assertEquals(1, harness.sessions.list.size)

            // The phone opens the link: it shows who is asking, and from where.
            harness.pairingRequests.open(asked.id)
            val prompt = harness.pairingRequests.prompt.value as PairingPrompt.Ask
            assertEquals("Edge on Windows", prompt.browser)
            assertEquals("192.168.1.20", prompt.address)
            assertEquals(asked.code, prompt.code)
            assertEquals("pending", harness.pairStatusOf(asked).status)

            assertTrue(harness.pairingRequests.approve(asked.id))
            val approved = harness.pairStatusOf(asked)
            assertEquals("approved", approved.status)
            val token = checkNotNull(approved.token)
            assertEquals(200, harness.getWithToken("/api/notes", token).statusCode)
            val pairedBrowser = harness.sessions.list.first { session -> session.tokenHash == WebSessions.hashToken(token) }
            assertEquals("Edge on Windows", pairedBrowser.label)
            // Pairing by QR replaces the one-time PIN just like pairing with it, so an overheard PIN is dead.
            assertEquals("222222", harness.sessions.pin)
            // The approval can be collected once.
            assertEquals("expired", harness.pairStatusOf(asked).status)
        }

    @Test
    fun `a declined QR pairing hands out nothing`() =
        runBlocking {
            val harness = Harness()
            val asked = json.decodeFromString<WebPairRequestResponse>(harness.pairRequest().text())

            harness.pairingRequests.open(asked.id)
            harness.pairingRequests.decline(asked.id)

            val answer = harness.pairStatusOf(asked)
            assertEquals("declined", answer.status)
            assertNull(answer.token)
            assertEquals(1, harness.sessions.list.size)
            assertEquals("123456", harness.sessions.pin)
        }

    @Test
    fun `the wrong secret learns nothing and does not spoil the request`() =
        runBlocking {
            val harness = Harness()
            val asked = json.decodeFromString<WebPairRequestResponse>(harness.pairRequest().text())
            harness.pairingRequests.approve(asked.id)

            val thief = json.decodeFromString<WebPairStatusResponse>(harness.pairStatus(asked.id, "0".repeat(32)).text())
            assertEquals("expired", thief.status)
            assertNull(thief.token)

            assertEquals("approved", harness.pairStatusOf(asked).status)
        }

    @Test
    fun `a host that asks again at once is told to wait and then replaces its own request`() =
        runBlocking {
            var now = 10_000L
            val harness = Harness(clock = { now })
            val first = json.decodeFromString<WebPairRequestResponse>(harness.pairRequest(peer = "192.168.1.20").text())

            val tooSoon = harness.pairRequest(peer = "192.168.1.20")
            assertEquals(429, tooSoon.statusCode)
            assertEquals("2", tooSoon.extraHeaders["Retry-After"])
            // Somebody else is not held up by it.
            assertEquals(200, harness.pairRequest(peer = "192.168.1.30").statusCode)

            now += PairingRequests.MIN_INTERVAL_MS
            val second = json.decodeFromString<WebPairRequestResponse>(harness.pairRequest(peer = "192.168.1.20").text())
            assertEquals("expired", harness.pairStatusOf(first).status)
            assertEquals("pending", harness.pairStatusOf(second).status)
        }

    @Test
    fun `a QR request runs out, and the owner can't approve it afterwards`() =
        runBlocking {
            var now = 10_000L
            val harness = Harness(clock = { now })
            val asked = json.decodeFromString<WebPairRequestResponse>(harness.pairRequest().text())

            now += PairingRequests.TTL_MS + 1
            assertEquals("expired", harness.pairStatusOf(asked).status)
            harness.pairingRequests.open(asked.id)
            assertEquals(PairingPrompt.Expired, harness.pairingRequests.prompt.value)
            assertFalse(harness.pairingRequests.approve(asked.id))
        }

    @Test
    fun `the root certificate downloads without signing in, as a file`() =
        runBlocking {
            val pem = "-----BEGIN CERTIFICATE-----\nTUlJ\n-----END CERTIFICATE-----\n"
            val harness = Harness(rootCertificate = pem)

            val response = harness.getWithToken("/ca.crt", token = null)

            assertEquals(200, response.statusCode)
            assertEquals("application/x-x509-ca-cert", response.contentType)
            assertEquals("attachment; filename=\"remember-root-ca.crt\"", response.extraHeaders["Content-Disposition"])
            assertEquals("no-cache", response.extraHeaders["Cache-Control"])
            assertEquals(pem, response.text())
        }

    @Test
    fun `there is no root certificate to download over plain HTTP`() =
        runBlocking {
            val harness = Harness(rootCertificate = null)

            assertEquals(404, harness.getWithToken("/ca.crt", token = null).statusCode)
            assertEquals(404, harness.getWithToken("/ca.crt", token = TOKEN).statusCode)
        }

    @Test
    fun `the root certificate can only be fetched, not posted to`() =
        runBlocking {
            val harness = Harness(rootCertificate = "-----BEGIN CERTIFICATE-----\nTUlJ\n-----END CERTIFICATE-----\n")

            assertEquals(404, harness.getWithToken("/ca.crt", token = null, method = "POST").statusCode)
            assertEquals(404, harness.getWithToken("/ca.crt", token = null, method = "PUT").statusCode)
        }

    @Test
    fun `the About window's links are open to the sign-in page but the version goes to a paired browser only`() =
        runBlocking {
            val about =
                webAboutDto(
                    flavor = "github",
                    version = "3.2.1",
                    githubRepo = "someone/Remember",
                    playStoreUrl = "https://play.example/remember",
                    authorUrl = "https://author.example/",
                    websiteUrl = "https://site.example/",
                    privacyUrl = "https://site.example/privacy/",
                    termsUrl = "https://site.example/terms/",
                    filePipeWebsiteUrl = "https://site.example/filepipe",
                    filePipePlayStoreUrl = "https://play.example/filepipe",
                    obtainXWebsiteUrl = "https://site.example/obtainx",
                )
            val harness = Harness(about = about)

            // The sign-in page has no token (or a stale one): same links, no version, and never a "sign in again".
            listOf(null, "not-a-token").forEach { token ->
                val response = harness.getWithToken("/api/about", token = token)
                assertEquals(200, response.statusCode)
                assertEquals(about.copy(version = null), json.decodeFromString<WebAboutDto>(response.text()))
                assertFalse(response.text(), response.text().contains("3.2.1"))
            }

            val response = harness.getWithToken("/api/about", token = TOKEN)
            assertEquals(200, response.statusCode)
            assertEquals(about, json.decodeFromString<WebAboutDto>(response.text()))
            assertEquals("3.2.1", json.decodeFromString<WebAboutDto>(response.text()).version)
        }

    @Test
    fun `there is no About endpoint when the build gives none, and it cannot be posted to`() =
        runBlocking {
            assertEquals(404, Harness(about = null).getWithToken("/api/about", token = TOKEN).statusCode)
            assertEquals(404, Harness(about = null).getWithToken("/api/about", token = null).statusCode)

            val harness = Harness(about = webAboutDto("github", "1", "a/b", "", "", "", "", "", "", "", ""))
            assertEquals(404, harness.getWithToken("/api/about", token = TOKEN, method = "POST").statusCode)
        }

    @Test
    fun `the phone's quick times go to a paired browser as the phone worked them out`() =
        runBlocking {
            val presets =
                WebPresetsDto(
                    type = WebPresetsDto.TYPE_TIMING,
                    presets =
                        listOf(
                            WebPresetDto(title = "Soon", subtitle = "in ~15 min", at = 10_000L + 15 * 60_000L, icon = "schedule"),
                            WebPresetDto(title = "Next week", subtitle = "", at = 10_000L + 7 * 86_400_000L, icon = "date_range"),
                        ),
                )
            val harness = Harness(presets = { nowMillis -> presets.copy(presets = presets.presets.filter { preset -> preset.at > nowMillis }) })

            val response = harness.getWithToken("/api/presets", token = TOKEN)
            assertEquals(200, response.statusCode)
            val decoded = json.decodeFromString<WebPresetsDto>(response.text())
            assertEquals("TIMING", decoded.type)
            assertEquals(listOf("Soon", "Next week"), decoded.presets.map { preset -> preset.title })
            assertEquals(10_000L + 15 * 60_000L, decoded.presets.first().at)

            // Worked out for the moment of the request, and only for a paired browser.
            assertEquals(401, harness.getWithToken("/api/presets", token = null).statusCode)
            assertEquals(401, harness.getWithToken("/api/presets", token = "not-a-token").statusCode)
        }

    // -- harness ------------------------------------------------------------------------------

    private inner class Harness(
        clock: () -> Long = { 10_000L },
        accent: String? = null,
        pureBlack: Boolean = false,
        liquidGlass: Boolean = false,
        mediaReader: (String) -> Pair<ByteArray, String>? = { null },
        rootCertificate: String? = null,
        about: WebAboutDto? = null,
        mediaStore: WebMediaStore? = null,
        presets: suspend (Long) -> WebPresetsDto = { WebPresetsDto(WebPresetsDto.TYPE_TIMING, emptyList()) },
        actionIcon: suspend (NoteAction) -> ByteArray? = { null },
        iconListing: suspend (String) -> WebIconListingDto = { WebIconListingDto(emptyList()) },
    ) {
        val store = InMemoryStore()
        val pairingRequests = PairingRequests(clock)

        /** The signer behind every media link, so a test can make a link for a note the list leaves out. */
        val mediaSigner = MediaUrlSigner(clock = clock)

        /** The paired browsers: starts with one whose token is [TOKEN], and the PIN is 123456. */
        val sessions = FakeSessions(clock)
        private val repository =
            NoteRepository(
                noteDao = FakeNoteDao(store),
                itemDao = FakeChecklistItemDao(store),
                attachmentDao = FakeAttachmentDao(store),
                clock = clock,
            )
        private val api =
            WebCompanionApi(
                noteRepository = repository,
                credentialsProvider = { sessions.state },
                sessionStore = sessions,
                assetReader = { null },
                mediaReader = mediaReader,
                accentProvider = { accent },
                pureBlackProvider = { pureBlack },
                liquidGlassProvider = { liquidGlass },
                clock = clock,
                pairingRequests = pairingRequests,
                rootCertificateProvider = { rootCertificate },
                aboutProvider = { about },
                mediaStore = mediaStore,
                presetsProvider = presets,
                actionIconProvider = actionIcon,
                iconListingProvider = iconListing,
                mediaSigner = mediaSigner,
            )

        /** An upload as the server hands it over: the body already written to a temporary file (deleted afterwards, as the server does). */
        fun upload(
            method: String,
            path: String,
            bytes: ByteArray,
            headers: Map<String, String> = emptyMap(),
        ): HttpResponse {
            val file = File.createTempFile("upload-test", ".part").also { it.writeBytes(bytes) }
            try {
                return runBlocking {
                    api.handle(
                        HttpRequest(
                            method = method,
                            path = path,
                            queryParams = emptyMap(),
                            headers = headers + mapOf("authorization" to "Bearer $TOKEN", "content-length" to bytes.size.toString()),
                            body = ByteArray(0),
                            bodyFile = file,
                        ),
                    )
                }
            } finally {
                file.delete()
            }
        }

        /** What the server decides to do with a request's body, from its headers alone. */
        fun policy(
            method: String,
            path: String,
            headers: Map<String, String> = emptyMap(),
            token: String? = TOKEN,
        ): BodyPolicy =
            api.bodyPolicy(
                HttpRequest(method, path, emptyMap(), if (token != null) headers + ("authorization" to "Bearer $token") else headers, ByteArray(0)),
            )

        fun delete(path: String): HttpResponse = call("DELETE", path, "")

        fun stored(id: Long): NoteEntity = store.notes.getValue(id)

        fun storedNotes(): List<NoteEntity> = store.notes.values.toList()

        fun storedAttachments(): List<NoteAttachmentEntity> = store.attachments.values.toList()

        fun tokenFrom(response: HttpResponse): String = json.decodeFromString<WebAuthResponse>(response.text()).token

        /** A browser's login page asking for a QR code, from [peer] (what the server saw as the connection's address). */
        fun pairRequest(
            userAgent: String? = null,
            peer: String = "192.168.1.20",
        ): HttpResponse =
            call(
                "POST",
                "/api/pair/request",
                "{}",
                token = null,
                headers = if (userAgent != null) mapOf("user-agent" to userAgent) else emptyMap(),
                peer = peer,
            )

        fun pairStatus(
            id: String,
            secret: String,
        ): HttpResponse = call("POST", "/api/pair/status", """{"id":"$id","secret":"$secret"}""", token = null)

        fun pairStatusOf(asked: WebPairRequestResponse): WebPairStatusResponse = json.decodeFromString<WebPairStatusResponse>(pairStatus(asked.id, asked.secret).text())

        /** A request with exactly this token (or none) and these query parameters. */
        fun getWithToken(
            path: String,
            token: String?,
            method: String = "GET",
            query: Map<String, String> = emptyMap(),
        ): HttpResponse = call(method, path, "", token = token, query = query)

        fun socketAllowed(
            query: Map<String, String> = emptyMap(),
            headers: Map<String, String> = emptyMap(),
        ): Boolean = api.authorizeWebSocketRequest(HttpRequest("GET", "/ws", query, headers, ByteArray(0)))

        fun get(path: String): HttpResponse = call("GET", path, "")

        fun post(
            path: String,
            body: String,
        ): HttpResponse = call("POST", path, body)

        fun put(
            id: Long,
            body: String,
        ): HttpResponse = call("PUT", "/api/notes/$id", body)

        fun auth(
            pin: String,
            userAgent: String? = null,
        ): HttpResponse =
            call(
                "POST",
                "/api/auth",
                """{"pin":"$pin"}""",
                token = null,
                headers = if (userAgent != null) mapOf("user-agent" to userAgent) else emptyMap(),
            )

        private fun call(
            method: String,
            path: String,
            body: String,
            token: String? = TOKEN,
            query: Map<String, String> = emptyMap(),
            headers: Map<String, String> = emptyMap(),
            peer: String = "",
        ): HttpResponse =
            runBlocking {
                api.handle(
                    HttpRequest(
                        method = method,
                        path = path,
                        queryParams = query,
                        headers = if (token != null) headers + ("authorization" to "Bearer $token") else headers,
                        body = body.toByteArray(),
                        peerAddress = peer,
                    ),
                )
            }
    }

    /** Stands in for the phone's saved paired browsers, in memory. */
    private class FakeSessions(
        private val clock: () -> Long,
    ) : WebSessionStore {
        var pin = "123456"
        var list: List<WebSession> = listOf(WebSessions.create(TOKEN, "Test browser", clock()))
        var touches = 0
        private val nextPins = ArrayDeque(listOf("222222", "333333", "444444", "555555"))

        val state: WebCompanionPrefsState get() = WebCompanionPrefsState(pin = pin, sessions = list)

        override suspend fun pair(
            label: String,
            now: Long,
        ): String {
            val token = WebSessions.newToken()
            list = WebSessions.paired(list, WebSessions.create(token, label, now), now)
            pin = nextPins.removeFirst()
            return token
        }

        override suspend fun touch(
            sessionId: String,
            now: Long,
        ) {
            touches++
            list = WebSessions.touched(list, sessionId, now)
        }

        override suspend fun revoke(sessionId: String) {
            list = WebSessions.revoked(list, sessionId)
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
        actions: List<NoteAction> = emptyList(),
        iconKey: String? = null,
        pictureUri: String? = null,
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
            pictureUri = pictureUri,
            tags = tags,
            reminders = reminders,
            actions = actions,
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
        val attachments = linkedMapOf<Long, NoteAttachmentEntity>()
        private var nextItemId = 1_000L
        private var nextAttachmentId = 5_000L

        fun nextAttachmentId(): Long = nextAttachmentId++

        fun putAttachment(attachment: NoteAttachmentEntity) {
            attachments[attachment.id] = attachment
        }

        fun put(note: NoteEntity) {
            notes[note.id] = note
        }

        fun putItem(item: ChecklistItemEntity) {
            items[item.id] = item
        }

        fun nextItemId(): Long = nextItemId++

        fun itemStates(): List<Boolean> = items.values.sortedBy { it.sortOrder }.map { it.checked }

        fun withItems(note: NoteEntity) =
            NoteWithItems(
                note,
                items.values.filter { it.noteId == note.id }.sortedBy { it.sortOrder },
                attachments.values.filter { it.noteId == note.id },
            )
    }

    private class FakeNoteDao(
        private val store: InMemoryStore,
    ) : NoteDao {
        private fun active() = store.notes.values.filter { !it.trashed && !it.archived }

        override fun observeActive(): Flow<List<NoteWithItems>> = flowOf(active().map(store::withItems))

        override fun observeTrashed(): Flow<List<NoteWithItems>> =
            flowOf(
                store.notes.values
                    .filter { it.trashed }
                    .map(store::withItems),
            )

        override fun observeArchived(): Flow<List<NoteWithItems>> =
            flowOf(
                store.notes.values
                    .filter { it.archived && !it.trashed }
                    .map(store::withItems),
            )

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

        override suspend fun trashedNoteIds(): List<Long> =
            store.notes.values
                .filter { it.trashed }
                .map { it.id }

        override suspend fun archivedNoteIds(): List<Long> =
            store.notes.values
                .filter { it.archived }
                .map { it.id }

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
        override suspend fun itemsFor(noteId: Long): List<ChecklistItemEntity> =
            store.items.values
                .filter { it.noteId == noteId }
                .sortedBy { it.sortOrder }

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

    private class FakeAttachmentDao(
        private val store: InMemoryStore,
    ) : AttachmentDao {
        override suspend fun attachmentsFor(noteId: Long): List<NoteAttachmentEntity> = store.attachments.values.filter { it.noteId == noteId }

        override suspend fun insert(attachment: NoteAttachmentEntity): Long {
            val stored = if (attachment.id == 0L) attachment.copy(id = store.nextAttachmentId()) else attachment
            store.attachments[stored.id] = stored
            return stored.id
        }

        override suspend fun insertAll(attachments: List<NoteAttachmentEntity>) {
            attachments.forEach { attachment -> insert(attachment) }
        }

        override suspend fun getById(id: Long): NoteAttachmentEntity? = store.attachments[id]

        override suspend fun countByUri(uri: String): Int = store.attachments.values.count { it.uri == uri }

        override suspend fun deleteById(id: Long) {
            store.attachments.remove(id)
        }

        override suspend fun deleteForNote(noteId: Long) {
            store.attachments.values.removeAll { it.noteId == noteId }
        }
    }

    /** Stands in for the phone's storage: records what it was given instead of copying anything. */
    private class FakeMediaStore(
        var picture: Boolean = true,
        var fails: Boolean = false,
    ) : WebMediaStore {
        class Saved(
            val bytes: ByteArray,
            val name: String?,
            val mimeType: String?,
        )

        val heroes = mutableListOf<Saved>()
        val attachments = mutableListOf<Saved>()

        override fun isPicture(file: File): Boolean = picture

        override suspend fun saveHero(
            file: File,
            mimeType: String?,
        ): String? {
            if (fails) return null
            heroes += Saved(file.readBytes(), null, mimeType)
            return "file:///stored/hero-${heroes.size}.jpg"
        }

        override suspend fun saveAttachment(
            noteId: Long,
            file: File,
            displayName: String,
            mimeType: String?,
        ): MediaCopyResult? {
            if (fails) return null
            attachments += Saved(file.readBytes(), displayName, mimeType)
            return MediaCopyResult("file:///stored/$noteId/$displayName", true, mimeType, displayName)
        }
    }

    private companion object {
        const val TOKEN = "test-session-token"
    }
}
