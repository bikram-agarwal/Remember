package dev.bikram.remember.webcompanion

import dev.bikram.remember.data.ChecklistItemEntity
import dev.bikram.remember.data.Importance
import dev.bikram.remember.data.NoteEntity
import dev.bikram.remember.data.NoteKind
import dev.bikram.remember.data.NoteOptions
import dev.bikram.remember.data.NoteReminder
import dev.bikram.remember.data.NoteRepository
import dev.bikram.remember.data.NoteWithItems
import dev.bikram.remember.data.PersistableChecklistItem
import dev.bikram.remember.data.RecurrenceRule
import dev.bikram.remember.data.ViewOptions
import dev.bikram.remember.data.Visibility
import dev.bikram.remember.data.getActiveReminders
import dev.bikram.remember.data.pinned
import dev.bikram.remember.ui.home.HomeListItem
import dev.bikram.remember.ui.home.arrangeItems
import dev.bikram.remember.ui.home.sortNotes
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.MessageDigest
import java.util.Locale

@Serializable
data class WebAuthRequest(
    val pin: String = "",
)

@Serializable
data class WebAuthResponse(
    val token: String,
    val appName: String = "Remember",
)

@Serializable
data class WebChecklistItemDto(
    val id: Long = 0,
    val text: String = "",
    val details: String = "",
    val checked: Boolean = false,
    val sortOrder: Double = 0.0,
    val parentId: Long? = null,
    val depth: Int = 0,
)

@Serializable
data class WebAttachmentDto(
    val id: Long,
    val displayName: String,
    val mimeType: String? = null,
)

@Serializable
data class WebReminderDto(
    val reminderAt: Long,
    val recurrence: RecurrenceRule? = null,
    val originalReminderAt: Long? = null,
)

@Serializable
data class WebNoteDto(
    val id: Long,
    val kind: String,
    val title: String,
    val body: String,
    val colorIndex: Int,
    val starred: Boolean,
    val pinned: Boolean,
    val pinnedAt: Long? = null,
    val archived: Boolean,
    val trashed: Boolean,
    val trashedAt: Long? = null,
    val completedAt: Long? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val reminderAt: Long? = null,
    val importance: String,
    val visibility: String,
    val hasPicture: Boolean,
    val locked: Boolean,
    val tags: List<String>,
    val reminders: List<WebReminderDto>,
    val items: List<WebChecklistItemDto>,
    val attachments: List<WebAttachmentDto>,
)

@Serializable
data class WebNoteSectionDto(
    val key: String,
    val label: String,
    val noteIds: List<Long>,
)

@Serializable
data class WebNotesResponse(
    val notes: List<WebNoteDto>,
    val sections: List<WebNoteSectionDto> = emptyList(),
    val tags: List<String>,
    val serverTime: Long,
)

@Serializable
data class WebSaveNoteRequest(
    val kind: String = NoteKind.NOTE.name,
    val title: String = "",
    val body: String = "",
    val colorIndex: Int = 0,
    val tags: List<String> = emptyList(),
    val importance: String = Importance.DEFAULT.name,
    val reminderAt: Long? = null,
    val recurrence: RecurrenceRule? = null,
    val reminders: List<WebReminderDto>? = null,
    val items: List<WebChecklistItemDto> = emptyList(),
)

@Serializable
data class WebToggleFlagRequest(
    val value: Boolean,
)

@Serializable
data class WebSnoozeRequest(
    val minutes: Int? = null,
    val snoozedUntil: Long? = null,
)

@Serializable
data class WebStatusResponse(
    val ok: Boolean = true,
    val id: Long? = null,
)

class WebCompanionApi(
    private val noteRepository: NoteRepository,
    private val credentialsProvider: () -> WebCompanionPrefsState,
    private val assetReader: (String) -> ByteArray?,
    private val mediaReader: (String) -> Pair<ByteArray, String>?,
    private val viewOptionsProvider: suspend () -> ViewOptions = { ViewOptions() },
    private val headerLabelResolver: (HomeListItem.Header) -> String = { header -> header.label.ifBlank { header.stableKey } },
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            explicitNulls = false
        }

    fun isAuthorizedToken(token: String?): Boolean {
        val expected = credentialsProvider().sessionToken
        if (expected.isBlank() || token.isNullOrBlank()) return false
        return MessageDigest.isEqual(
            expected.toByteArray(Charsets.UTF_8),
            token.toByteArray(Charsets.UTF_8),
        )
    }

    fun authorizeWebSocketRequest(request: HttpRequest): Boolean {
        if (request.path != "/ws") return false
        val token = request.queryParams["token"] ?: request.bearerToken()
        return isAuthorizedToken(token)
    }

    suspend fun handle(request: HttpRequest): HttpResponse {
        val path = request.path
        if (!path.startsWith("/api/")) {
            return serveStaticAsset(path)
        }
        if (path == "/api/health" && request.method == "GET") {
            return HttpResponse.json("""{"ok":true,"app":"Remember"}""")
        }
        if (path == "/api/auth" && request.method == "POST") {
            return handleAuth(request)
        }

        val token = request.bearerToken() ?: request.queryParams["token"]
        if (!isAuthorizedToken(token)) {
            return HttpResponse.error(401, "Unauthorized")
        }

        return when {
            path == "/api/notes" && request.method == "GET" -> handleListNotes(request)
            path == "/api/notes" && request.method == "POST" -> handleCreateNote(request)
            path == "/api/tags" && request.method == "GET" -> handleListTags()
            path == "/api/trash/empty" && request.method == "POST" -> {
                noteRepository.emptyTrash()
                HttpResponse.json(json.encodeToString(WebStatusResponse(ok = true)))
            }
            path.startsWith("/api/media/hero/") && request.method == "GET" -> {
                val noteId =
                    path.removePrefix("/api/media/hero/").toLongOrNull()
                        ?: return HttpResponse.error(400, "Invalid note id")
                handleHeroMedia(noteId)
            }
            path.startsWith("/api/media/attachment/") && request.method == "GET" -> {
                val segments = path.removePrefix("/api/media/attachment/").split('/')
                val noteId = segments.getOrNull(0)?.toLongOrNull()
                val attachmentId = segments.getOrNull(1)?.toLongOrNull()
                if (noteId == null || attachmentId == null) {
                    return HttpResponse.error(400, "Invalid attachment path")
                }
                handleAttachmentMedia(noteId, attachmentId)
            }
            path.startsWith("/api/notes/") -> handleNoteSubRoute(request, path.removePrefix("/api/notes/"))
            else -> HttpResponse.error(404, "Endpoint not found")
        }
    }

    private fun handleAuth(request: HttpRequest): HttpResponse {
        val authRequest =
            runCatching { json.decodeFromString<WebAuthRequest>(request.bodyText()) }.getOrNull()
                ?: return HttpResponse.error(400, "Invalid JSON")
        val creds = credentialsProvider()
        val submittedPin = authRequest.pin.trim()
        if (creds.pin.isBlank() || creds.sessionToken.isBlank()) {
            return HttpResponse.error(500, "Server credentials not initialized")
        }
        val matches =
            MessageDigest.isEqual(
                creds.pin.toByteArray(Charsets.UTF_8),
                submittedPin.toByteArray(Charsets.UTF_8),
            )
        if (!matches) {
            return HttpResponse.error(401, "Invalid pairing PIN")
        }
        return HttpResponse.json(json.encodeToString(WebAuthResponse(token = creds.sessionToken)))
    }

    private suspend fun handleListNotes(request: HttpRequest): HttpResponse {
        val shelf = request.queryParams["shelf"]?.lowercase(Locale.ROOT) ?: "active"
        val query = request.queryParams["q"]?.trim().orEmpty()
        val includeLocked = credentialsProvider().includeLockedNotes

        val rawNotes =
            when (shelf) {
                "archived" ->
                    if (query.isNotEmpty()) {
                        noteRepository.searchArchivedNotes(query).first()
                    } else {
                        noteRepository.observeArchived().first()
                    }
                "trashed" ->
                    if (query.isNotEmpty()) {
                        noteRepository.searchTrashedNotes(query).first()
                    } else {
                        noteRepository.observeTrashed().first()
                    }
                else ->
                    if (query.isNotEmpty()) {
                        noteRepository.searchNotes(query).first()
                    } else {
                        noteRepository.observeActive().first()
                    }
            }

        val accessibleNotes =
            rawNotes.filter { noteWithItems -> isNoteAccessible(noteWithItems.note, includeLocked) }
        val viewOptions = viewOptionsProvider()
        val sortedNotes = sortNotes(accessibleNotes, viewOptions)
        val sections =
            if (shelf == "active") {
                buildSectionsFromHomeArrangement(arrangeItems(accessibleNotes, viewOptions))
            } else {
                emptyList()
            }
        val visibleNotes = sortedNotes.map { noteWithItems -> noteWithItems.toDto() }

        val tags = noteRepository.observeActiveTagSuggestions().first()
        val payload =
            WebNotesResponse(
                notes = visibleNotes,
                sections = sections,
                tags = tags,
                serverTime = clock(),
            )
        return HttpResponse.json(json.encodeToString(payload))
    }

    private fun buildSectionsFromHomeArrangement(items: List<HomeListItem>): List<WebNoteSectionDto> {
        val result = mutableListOf<WebNoteSectionDto>()
        var currentKey: String? = null
        var currentLabel = ""
        var currentIds = mutableListOf<Long>()

        fun flush() {
            val key = currentKey ?: return
            if (currentIds.isNotEmpty()) {
                result.add(WebNoteSectionDto(key = key, label = currentLabel, noteIds = currentIds.toList()))
            }
        }

        items.forEach { item ->
            when (item) {
                is HomeListItem.Header -> {
                    flush()
                    currentKey = item.stableKey
                    currentLabel = headerLabelResolver(item)
                    currentIds = mutableListOf()
                }
                is HomeListItem.NoteRow -> {
                    if (currentKey == null) {
                        currentKey = item.groupKey
                        currentLabel = ""
                        currentIds = mutableListOf()
                    }
                    currentIds.add(item.note.note.id)
                }
            }
        }
        flush()
        return result
    }

    private suspend fun handleListTags(): HttpResponse {
        val tags = noteRepository.observeActiveTagSuggestions().first()
        return HttpResponse.json(json.encodeToString(tags))
    }

    private suspend fun handleCreateNote(request: HttpRequest): HttpResponse {
        val body =
            runCatching { json.decodeFromString<WebSaveNoteRequest>(request.bodyText()) }.getOrNull()
                ?: return HttpResponse.error(400, "Invalid JSON")
        val kind = parseNoteKind(body.kind)
        val options = buildNoteOptions(body, existing = null)
        val newId =
            when (kind) {
                NoteKind.NOTE ->
                    noteRepository.createNote(
                        title = body.title,
                        body = body.body,
                        colorIndex = body.colorIndex,
                        options = options,
                    )
                NoteKind.LIST ->
                    noteRepository.createListWithItems(
                        title = body.title,
                        colorIndex = body.colorIndex,
                        items = toPersistableItems(body.items),
                        options = options,
                    )
            }
        val created = noteRepository.get(newId)
        return if (created != null) {
            HttpResponse.json(json.encodeToString(created.toDto()), statusCode = 201)
        } else {
            HttpResponse.json(json.encodeToString(WebStatusResponse(ok = true, id = newId)), statusCode = 201)
        }
    }

    private suspend fun handleNoteSubRoute(
        request: HttpRequest,
        subPath: String,
    ): HttpResponse {
        val segments = subPath.split('/').filter { it.isNotEmpty() }
        val noteId = segments.firstOrNull()?.toLongOrNull() ?: return HttpResponse.error(400, "Invalid note id")
        val existing = noteRepository.get(noteId) ?: return HttpResponse.error(404, "Note not found")
        if (!isNoteAccessible(existing.note, credentialsProvider().includeLockedNotes)) {
            return HttpResponse.error(403, "Locked or secret note is hidden from web companion")
        }

        if (segments.size == 1) {
            return when (request.method) {
                "GET" -> HttpResponse.json(json.encodeToString(existing.toDto()))
                "PUT" -> handleUpdateNote(request, existing)
                "DELETE" -> {
                    noteRepository.deleteForever(noteId)
                    HttpResponse.json(json.encodeToString(WebStatusResponse(ok = true, id = noteId)))
                }
                else -> HttpResponse.error(405, "Method not allowed")
            }
        }

        val action = segments[1]
        if (request.method != "POST") return HttpResponse.error(405, "Method not allowed")

        return when (action) {
            "pin" -> {
                val payload = parseFlag(request) ?: return HttpResponse.error(400, "Invalid JSON")
                noteRepository.setPinned(noteId, payload.value)
                HttpResponse.json(json.encodeToString(WebStatusResponse(ok = true, id = noteId)))
            }
            "star" -> {
                val payload = parseFlag(request) ?: return HttpResponse.error(400, "Invalid JSON")
                noteRepository.setStarred(noteId, payload.value)
                HttpResponse.json(json.encodeToString(WebStatusResponse(ok = true, id = noteId)))
            }
            "complete" -> {
                val payload = parseFlag(request) ?: return HttpResponse.error(400, "Invalid JSON")
                if (payload.value) {
                    noteRepository.markCompleted(noteId)
                } else {
                    noteRepository.markIncomplete(noteId)
                }
                HttpResponse.json(json.encodeToString(WebStatusResponse(ok = true, id = noteId)))
            }
            "archive" -> {
                val payload = parseFlag(request) ?: return HttpResponse.error(400, "Invalid JSON")
                if (payload.value) {
                    noteRepository.archiveNote(noteId)
                } else {
                    noteRepository.unarchiveNote(noteId)
                }
                HttpResponse.json(json.encodeToString(WebStatusResponse(ok = true, id = noteId)))
            }
            "trash" -> {
                val payload = parseFlag(request) ?: return HttpResponse.error(400, "Invalid JSON")
                if (payload.value) {
                    noteRepository.moveToTrash(noteId)
                } else {
                    noteRepository.restoreFromTrash(noteId)
                }
                HttpResponse.json(json.encodeToString(WebStatusResponse(ok = true, id = noteId)))
            }
            "snooze" -> {
                val payload =
                    runCatching { json.decodeFromString<WebSnoozeRequest>(request.bodyText()) }.getOrNull()
                        ?: return HttpResponse.error(400, "Invalid JSON")
                val targetTime =
                    payload.snoozedUntil
                        ?: payload.minutes?.let { minutes -> clock() + minutes.coerceAtLeast(1) * 60_000L }
                        ?: return HttpResponse.error(400, "Missing minutes or snoozedUntil")
                noteRepository.snoozeSoonestReminder(noteId, targetTime)
                HttpResponse.json(json.encodeToString(WebStatusResponse(ok = true, id = noteId)))
            }
            "checklist" -> {
                val itemId = segments.getOrNull(2)?.toLongOrNull()
                val verb = segments.getOrNull(3)
                if (itemId == null || verb != "toggle") {
                    return HttpResponse.error(404, "Endpoint not found")
                }
                val item =
                    existing.items.firstOrNull { candidate -> candidate.id == itemId }
                        ?: return HttpResponse.error(404, "Checklist item not found")
                noteRepository.toggleItemChecked(item)
                HttpResponse.json(json.encodeToString(WebStatusResponse(ok = true, id = noteId)))
            }
            else -> HttpResponse.error(404, "Unknown action")
        }
    }

    private suspend fun handleUpdateNote(
        request: HttpRequest,
        existing: NoteWithItems,
    ): HttpResponse {
        val body =
            runCatching { json.decodeFromString<WebSaveNoteRequest>(request.bodyText()) }.getOrNull()
                ?: return HttpResponse.error(400, "Invalid JSON")
        val targetKind = parseNoteKind(body.kind)
        val options = buildNoteOptions(body, existing = existing.note)
        val noteId = existing.note.id

        when {
            existing.note.kind == NoteKind.NOTE && targetKind == NoteKind.LIST -> {
                noteRepository.convertNoteToList(
                    id = noteId,
                    title = body.title,
                    items = toPersistableItems(body.items),
                    options = options,
                )
            }
            existing.note.kind == NoteKind.LIST && targetKind == NoteKind.NOTE -> {
                noteRepository.convertListToNote(
                    id = noteId,
                    title = body.title,
                    body = body.body,
                    options = options,
                )
            }
            targetKind == NoteKind.NOTE -> {
                noteRepository.updateNote(
                    id = noteId,
                    title = body.title,
                    body = body.body,
                    colorIndex = body.colorIndex,
                    options = options,
                )
            }
            else -> {
                noteRepository.updateList(
                    id = noteId,
                    title = body.title,
                    colorIndex = body.colorIndex,
                    items = toPersistableItems(body.items),
                    options = options,
                )
            }
        }
        val updated = noteRepository.get(noteId) ?: return HttpResponse.error(404, "Note not found")
        return HttpResponse.json(json.encodeToString(updated.toDto()))
    }

    private suspend fun handleHeroMedia(noteId: Long): HttpResponse {
        val existing = noteRepository.get(noteId) ?: return HttpResponse.error(404, "Note not found")
        if (!isNoteAccessible(existing.note, credentialsProvider().includeLockedNotes)) {
            return HttpResponse.error(403, "Forbidden")
        }
        val uriString = existing.note.pictureUri ?: return HttpResponse.error(404, "No hero image")
        val media = mediaReader(uriString) ?: return HttpResponse.error(404, "Media unavailable")
        return HttpResponse.bytes(media.first, media.second, cacheControl = "private, max-age=300")
    }

    private suspend fun handleAttachmentMedia(
        noteId: Long,
        attachmentId: Long,
    ): HttpResponse {
        val existing = noteRepository.get(noteId) ?: return HttpResponse.error(404, "Note not found")
        if (!isNoteAccessible(existing.note, credentialsProvider().includeLockedNotes)) {
            return HttpResponse.error(403, "Forbidden")
        }
        val attachment =
            existing.attachments.firstOrNull { candidate -> candidate.id == attachmentId }
                ?: return HttpResponse.error(404, "Attachment not found")
        val media = mediaReader(attachment.uri) ?: return HttpResponse.error(404, "Attachment unavailable")
        val contentType = attachment.mimeType ?: media.second
        return HttpResponse.bytes(media.first, contentType, cacheControl = "private, max-age=300")
    }

    private fun serveStaticAsset(rawPath: String): HttpResponse {
        val normalized =
            when {
                rawPath == "/" || rawPath.isBlank() -> "index.html"
                rawPath.startsWith("/") -> rawPath.substring(1)
                else -> rawPath
            }
        if (normalized.contains("..") || normalized.contains('\\')) {
            return HttpResponse.error(403, "Forbidden")
        }
        val bytes = assetReader(normalized) ?: return HttpResponse.error(404, "Not found")
        return HttpResponse.bytes(bytes, mimeTypeForPath(normalized), cacheControl = "no-cache")
    }

    private fun parseFlag(request: HttpRequest): WebToggleFlagRequest? = runCatching { json.decodeFromString<WebToggleFlagRequest>(request.bodyText()) }.getOrNull()

    private fun parseNoteKind(raw: String): NoteKind = runCatching { NoteKind.valueOf(raw.uppercase(Locale.ROOT)) }.getOrDefault(NoteKind.NOTE)

    private fun parseImportance(raw: String): Importance = runCatching { Importance.valueOf(raw.uppercase(Locale.ROOT)) }.getOrDefault(Importance.DEFAULT)

    private fun buildNoteOptions(
        request: WebSaveNoteRequest,
        existing: NoteEntity?,
    ): NoteOptions {
        val reminderList =
            when {
                request.reminders != null ->
                    request.reminders.map { reminder ->
                        NoteReminder(
                            reminderAt = reminder.reminderAt,
                            recurrence = reminder.recurrence,
                            originalReminderAt = reminder.originalReminderAt,
                        )
                    }
                request.reminderAt != null ->
                    listOf(
                        NoteReminder(
                            reminderAt = request.reminderAt,
                            recurrence = request.recurrence,
                        ),
                    )
                else -> emptyList()
            }
        val primaryReminder = reminderList.minByOrNull { reminder -> reminder.reminderAt }
        return NoteOptions(
            reminderAt = primaryReminder?.reminderAt,
            importance = parseImportance(request.importance),
            visibility = existing?.visibility ?: Visibility.DEFAULT,
            pictureUri = existing?.pictureUri,
            pictureHeroFraming = existing?.pictureHeroFraming,
            locked = existing?.locked ?: false,
            iconKey = existing?.iconKey,
            actions = existing?.actions ?: emptyList(),
            tags =
                request.tags
                    .map { tag -> tag.trim() }
                    .filter { tag -> tag.isNotEmpty() }
                    .distinct(),
            recurrence = primaryReminder?.recurrence,
            reminders = reminderList,
        )
    }

    private fun toPersistableItems(items: List<WebChecklistItemDto>): List<PersistableChecklistItem> {
        var nextDraftKey = -1L
        return items.mapIndexed { index, item ->
            val key = if (item.id != 0L) item.id else nextDraftKey--
            PersistableChecklistItem(
                localKey = key,
                text = item.text,
                details = item.details,
                checked = item.checked,
                sortOrder = if (item.sortOrder > 0.0) item.sortOrder else (index + 1).toDouble(),
                parentLocalKey = item.parentId,
                depth = if (item.parentId != null) 1 else item.depth.coerceIn(0, 1),
            )
        }
    }

    companion object {
        internal fun isNoteAccessible(
            note: NoteEntity,
            includeLocked: Boolean,
        ): Boolean {
            if (includeLocked) return true
            return !note.locked && note.visibility != Visibility.SECRET
        }

        internal fun mimeTypeForPath(path: String): String =
            when {
                path.endsWith(".html") -> "text/html; charset=utf-8"
                path.endsWith(".css") -> "text/css; charset=utf-8"
                path.endsWith(".js") -> "application/javascript; charset=utf-8"
                path.endsWith(".webmanifest") || path.endsWith(".json") -> "application/manifest+json; charset=utf-8"
                path.endsWith(".svg") -> "image/svg+xml"
                path.endsWith(".png") -> "image/png"
                path.endsWith(".webp") -> "image/webp"
                path.endsWith(".ico") -> "image/x-icon"
                else -> "application/octet-stream"
            }
    }
}

private fun NoteWithItems.toDto(): WebNoteDto {
    val activeReminders = note.getActiveReminders()
    return WebNoteDto(
        id = note.id,
        kind = note.kind.name,
        title = note.title,
        body = note.body,
        colorIndex = note.colorIndex,
        starred = note.starred,
        pinned = note.pinned,
        pinnedAt = note.pinnedAt,
        archived = note.archived,
        trashed = note.trashed,
        trashedAt = note.trashedAt,
        completedAt = note.completedAt,
        createdAt = note.createdAt,
        updatedAt = note.updatedAt,
        reminderAt = note.reminderAt,
        importance = note.importance.name,
        visibility = note.visibility.name,
        hasPicture = !note.pictureUri.isNullOrBlank(),
        locked = note.locked,
        tags = note.tags,
        reminders =
            activeReminders.map { reminder ->
                WebReminderDto(
                    reminderAt = reminder.reminderAt,
                    recurrence = reminder.recurrence,
                    originalReminderAt = reminder.originalReminderAt,
                )
            },
        items =
            items
                .sortedBy { item -> item.sortOrder }
                .map { item -> item.toDto() },
        attachments =
            attachments.map { attachment ->
                WebAttachmentDto(
                    id = attachment.id,
                    displayName = attachment.displayName,
                    mimeType = attachment.mimeType,
                )
            },
    )
}

private fun ChecklistItemEntity.toDto(): WebChecklistItemDto =
    WebChecklistItemDto(
        id = id,
        text = text,
        details = details,
        checked = checked,
        sortOrder = sortOrder,
        parentId = parentId,
        depth = depth,
    )
