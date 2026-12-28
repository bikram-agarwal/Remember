package dev.bikram.remember.webcompanion

import androidx.compose.ui.graphics.toArgb
import dev.bikram.remember.data.ActionType
import dev.bikram.remember.data.ChecklistItemEntity
import dev.bikram.remember.data.ContentLimits
import dev.bikram.remember.data.GroupBy
import dev.bikram.remember.data.Importance
import dev.bikram.remember.data.NoteAction
import dev.bikram.remember.data.NoteCompletionSnapshot
import dev.bikram.remember.data.NoteEntity
import dev.bikram.remember.data.NoteKind
import dev.bikram.remember.data.NoteOptions
import dev.bikram.remember.data.NoteReminder
import dev.bikram.remember.data.NoteRepository
import dev.bikram.remember.data.NoteWithItems
import dev.bikram.remember.data.PersistableChecklistItem
import dev.bikram.remember.data.RecurrenceRule
import dev.bikram.remember.data.RememberReservedTags
import dev.bikram.remember.data.SortDir
import dev.bikram.remember.data.SortKey
import dev.bikram.remember.data.TagPalette
import dev.bikram.remember.data.ViewOptions
import dev.bikram.remember.data.Visibility
import dev.bikram.remember.data.exceedsContentLimit
import dev.bikram.remember.data.getActiveReminders
import dev.bikram.remember.data.isValidEmailActionValue
import dev.bikram.remember.data.isValidPhoneActionValue
import dev.bikram.remember.data.normalizeHex
import dev.bikram.remember.data.normalizeTagName
import dev.bikram.remember.data.pinned
import dev.bikram.remember.data.requiresDetails
import dev.bikram.remember.domain.checklist.ChecklistEditor
import dev.bikram.remember.domain.checklist.EditableItem
import dev.bikram.remember.ui.common.HeroFraming
import dev.bikram.remember.ui.edit.DEFAULT_LIST_HEADER_SYMBOL
import dev.bikram.remember.ui.edit.DEFAULT_NOTE_HEADER_SYMBOL
import dev.bikram.remember.ui.edit.ICON_DRAWABLE_PREFIX
import dev.bikram.remember.ui.edit.NoteIcon
import dev.bikram.remember.ui.edit.canConvertMarkdownNoteToChecklist
import dev.bikram.remember.ui.edit.checklistToMarkdown
import dev.bikram.remember.ui.edit.htmlToMarkdown
import dev.bikram.remember.ui.edit.markdownToPersistableChecklistItems
import dev.bikram.remember.ui.edit.normalizeIconKey
import dev.bikram.remember.ui.edit.resolveNoteIcon
import dev.bikram.remember.ui.home.HomeListItem
import dev.bikram.remember.ui.home.arrangeItems
import dev.bikram.remember.ui.home.sortNotes
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.net.URLDecoder
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

@Serializable
data class WebAuthRequest(
    val pin: String = "",
)

@Serializable
data class WebAuthResponse(
    val token: String,
    val appName: String = "Remember",
)

/** A browser asking to be paired by QR code: [link] is what its QR code holds, [secret] collects the session later. */
@Serializable
data class WebPairRequestResponse(
    val id: String,
    val secret: String,
    val code: String,
    val link: String,
    val expiresIn: Int,
)

@Serializable
data class WebPairStatusRequest(
    val id: String = "",
    val secret: String = "",
)

/** [status] is `pending`, `approved` (with a [token]), `declined` or `expired`. */
@Serializable
data class WebPairStatusResponse(
    val status: String,
    val token: String? = null,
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
data class WebTicketResponse(
    val ticket: String,
)

@Serializable
data class WebAttachmentDto(
    val id: Long,
    val displayName: String,
    val mimeType: String? = null,
    /** Signed, expiring link to the file (see [MediaUrlSigner]); the page uses it as is. */
    val url: String = "",
)

@Serializable
data class WebReminderDto(
    val reminderAt: Long,
    val recurrence: RecurrenceRule? = null,
    val originalReminderAt: Long? = null,
)

/**
 * A note's notification action (the button its reminder notification carries). [type] is an
 * [ActionType] name. [extra] is the target's display name when the phone has one (a contact, an app,
 * a shortcut); the browser shows it but never sends one back - the phone keeps its own. The phone
 * does not look typed-in numbers up in the contacts (it has no permission to), so [details] is used
 * exactly as saved.
 */
@Serializable
data class WebActionDto(
    val type: String,
    val title: String,
    val details: String = "",
    val extra: String? = null,
    /** A signed link to the action's picture (a contact's avatar, an app's or a shortcut's icon), when it can have one. */
    val iconUrl: String? = null,
)

/**
 * The icon shown before a note's title: a Material Symbols ligature (from the filled or outlined
 * font file, like the phone), one emoji, or one of the phone's bundled brand images (`image`, whose
 * [value] is the name of the PNG the page asks for, see [WebBrandIcons]). [placeholder] marks the
 * dimmer default for notes with no icon of their own.
 */
@Serializable
data class WebIconDto(
    val type: String,
    val value: String,
    val filled: Boolean = true,
    val placeholder: Boolean = false,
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
    /** Signed, expiring link to the note's picture, when it has one. */
    val heroUrl: String? = null,
    /** Which part of the picture the phone shows as the cover; null is the plain centred crop. */
    val heroFraming: WebHeroFramingDto? = null,
    val locked: Boolean,
    val icon: WebIconDto? = null,
    val tags: List<String>,
    val reminders: List<WebReminderDto>,
    val actions: List<WebActionDto> = emptyList(),
    val items: List<WebChecklistItemDto>,
    val attachments: List<WebAttachmentDto>,
)

/**
 * The phone's cover framing, as it stores it ([HeroFraming]): the point of the picture (0..1 across and down) that sits at the
 * centre of the cover, and how far in it is zoomed (1 = the whole 16:9 window filled, up to 8).
 */
@Serializable
data class WebHeroFramingDto(
    val x: Float,
    val y: Float,
    val zoom: Float,
)

@Serializable
data class WebNoteSectionDto(
    val key: String,
    val label: String,
    val noteIds: List<Long>,
)

@Serializable
data class WebViewOptionsDto(
    val groupBy: String,
    val sortKey: String,
    val sortDir: String,
)

@Serializable
data class WebNotesResponse(
    val notes: List<WebNoteDto>,
    val sections: List<WebNoteSectionDto> = emptyList(),
    val viewOptions: WebViewOptionsDto? = null,
    val tags: List<String>,
    /** Tag name (as spelled on the notes) -> "#RRGGBB": the phone's stored colour, else its hash default. */
    val tagColors: Map<String, String> = emptyMap(),
    /** The phone's accent colour ("#RRGGBB"); the page derives its whole palette from it. */
    val accent: String? = null,
    /** The phone's "Use pure black dark theme" (see [webPureBlack]); the page applies it while it is in dark mode. */
    val pureBlack: Boolean = false,
    /** The phone's "Liquid glass" setting; the page enables refractive liquid glass chrome and glass cards when on. */
    val liquidGlass: Boolean = false,
    /** The largest picture or file the browser may upload (bytes); the page checks it before sending anything. */
    val maxUploadBytes: Long = WebCompanionApi.MAX_UPLOAD_BYTES,
    val serverTime: Long,
)

@Serializable
data class WebHtmlRequest(
    val html: String = "",
)

@Serializable
data class WebMarkdownResponse(
    val markdown: String,
)

/**
 * Create/replace body for a note.
 *
 * The browser only edits what it understands and round-trips the rest, so optional fields use
 * "absent = leave unchanged": [reminders] `null` keeps the note's current reminders (including
 * recurrence rules the browser cannot edit), while an empty list clears them. [actions] works the same
 * way; like the phone's picker it takes one action (the first), and "open app" / "open shortcut" are
 * only accepted as the note's existing one (the browser can relabel it, not point it elsewhere).
 */
@Serializable
data class WebSaveNoteRequest(
    val kind: String = NoteKind.NOTE.name,
    val title: String = "",
    val body: String = "",
    val colorIndex: Int = 0,
    val tags: List<String> = emptyList(),
    val importance: String = Importance.DEFAULT.name,
    /** DEFAULT / PRIVATE / SECRET; `null` (or anything unknown) keeps the note's current visibility. */
    val visibility: String? = null,
    val reminders: List<WebReminderDto>? = null,
    val actions: List<WebActionDto>? = null,
    /**
     * The note's icon as the phone stores it (`emoji:🙂`, `symbol_filled:note`, `drawable:ic_brand_netflix`): `null` keeps the
     * current one, an empty string goes back to the default, and anything the phone's picker couldn't have stored is refused.
     */
    val icon: String? = null,
    val items: List<WebChecklistItemDto> = emptyList(),
    /** The note's `updatedAt` as the browser last saw it; a mismatch means the phone changed it since. */
    val baseUpdatedAt: Long? = null,
)

/** Pre-completion reminder state, handed back to the browser so it can undo "done" exactly. */
@Serializable
data class WebCompletionSnapshotDto(
    val reminderAt: Long? = null,
    val recurrence: RecurrenceRule? = null,
    val reminders: List<WebReminderDto> = emptyList(),
)

/**
 * One mutation route for pin/star/done/archive/trash/delete over one or many notes. An undo is
 * just the inverse request, which [WebBatchResponse.undo] hands back so the phone stays stateless.
 */
@Serializable
data class WebBatchRequest(
    val ids: List<Long> = emptyList(),
    val action: String = "",
    val snapshots: Map<Long, WebCompletionSnapshotDto> = emptyMap(),
)

@Serializable
data class WebBatchResponse(
    val ok: Boolean = true,
    val ids: List<Long> = emptyList(),
    val undo: WebBatchRequest? = null,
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
    private val sessionStore: WebSessionStore,
    private val assetReader: (String) -> ByteArray?,
    private val mediaReader: (String) -> Pair<ByteArray, String>?,
    private val viewOptionsProvider: suspend () -> ViewOptions = { ViewOptions() },
    private val accentProvider: suspend () -> String? = { null },
    private val pureBlackProvider: suspend () -> Boolean = { false },
    private val liquidGlassProvider: suspend () -> Boolean = { false },
    private val headerLabelResolver: (HomeListItem.Header) -> String = { header -> header.label.ifBlank { header.stableKey } },
    private val clock: () -> Long = System::currentTimeMillis,
    private val mediaSigner: MediaUrlSigner = MediaUrlSigner(clock = clock),
    private val pairingRequests: PairingRequests = PairingRequests(clock),
    /** The phone's root certificate (PEM, certificate only), or null while Device pairing runs over plain HTTP. */
    private val rootCertificateProvider: suspend () -> String? = { null },
    /** The About window's version and links ([WebAboutDto]); null leaves the endpoint out. */
    private val aboutProvider: () -> WebAboutDto? = { null },
    /** Where uploaded pictures and files go; null leaves uploading out (the routes answer 404). */
    private val mediaStore: WebMediaStore? = null,
    /** The phone's quick times at the given moment, for its current Preset type ([WebPresetsDto]). */
    private val presetsProvider: suspend (nowMillis: Long) -> WebPresetsDto = { WebPresetsDto(WebPresetsDto.TYPE_TIMING, emptyList()) },
    /** The picture an action shows on the phone, as PNG bytes, or null when it has none (the page then keeps its symbol). */
    private val actionIconProvider: suspend (NoteAction) -> ByteArray? = { null },
    /** The phone's icon grid for the picker, or its matches for a search ([WebIconListingDto]). */
    private val iconListingProvider: suspend (query: String) -> WebIconListingDto = { WebIconListingDto(emptyList()) },
) {
    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            explicitNulls = false
        }

    private val noteMedia =
        WebNoteMedia(noteRepository, { credentialsProvider().includeSecretNotes }, mediaReader, actionIconProvider)

    private val pinAttemptLock = Any()
    private var consecutiveWrongPins = 0
    private var pinLockedUntilMs = 0L

    /** Held while a PIN is checked and spent, so two browsers can't both pair with the same single-use PIN. */
    private val pairingLock = Mutex()
    private val webSocketTickets = WebSocketTickets(clock)
    private val lastActivityWrite = ConcurrentHashMap<String, Long>()

    /** The paired browser a token belongs to, or null when it is unknown, signed out or unused for too long. */
    private fun sessionFor(token: String?): WebSession? = WebSessions.find(credentialsProvider().sessions, token, clock())

    /**
     * Opens the live-update socket. The page asks for a one-time ticket first ([WebSocketTickets]) so its token
     * never appears in a URL; a plain Authorization header is accepted too, for clients that can send one.
     */
    fun authorizeWebSocketRequest(request: HttpRequest): Boolean {
        if (request.path != "/ws") return false
        val now = clock()
        val sessions = credentialsProvider().sessions
        request.bearerToken()?.let { token -> return WebSessions.find(sessions, token, now) != null }
        val sessionId = webSocketTickets.redeem(request.queryParams["ticket"]) ?: return false
        return sessions.any { session -> session.id == sessionId && !WebSessions.isExpired(session, now) }
    }

    /**
     * What the server does with a request's body, decided from its headers alone. Ordinary requests are small JSON and
     * are read into memory. A picture or file upload may be far bigger, so it is the one kind written straight to a
     * temporary file ([BodyPolicy.Spool]); and since that costs the phone real work, it is only accepted from a paired
     * browser and only up to [MAX_UPLOAD_BYTES], before a byte of it is read.
     */
    fun bodyPolicy(request: HttpRequest): BodyPolicy {
        if (!isUploadRoute(request)) return BodyPolicy.InMemory
        if (sessionFor(request.bearerToken()) == null) return BodyPolicy.Refuse(HttpResponse.error(401, "Unauthorized"))
        val length = request.header("content-length")?.toLongOrNull() ?: 0L
        return when {
            length <= 0L -> BodyPolicy.Refuse(HttpResponse.error(400, "Nothing was uploaded"))
            length > MAX_UPLOAD_BYTES -> BodyPolicy.Refuse(HttpResponse.error(413, uploadTooLargeMessage()))
            else -> BodyPolicy.Spool(MAX_UPLOAD_BYTES)
        }
    }

    private fun uploadTooLargeMessage(): String = "That file is larger than ${MAX_UPLOAD_BYTES / (1024 * 1024)} MB"

    /** `PUT /api/notes/{id}/hero` and `POST /api/notes/{id}/attachments`: the two routes whose body is a file. */
    private fun isUploadRoute(request: HttpRequest): Boolean {
        val segments = request.path.removePrefix("/").split('/')
        if (segments.size != 4 || segments[0] != "api" || segments[1] != "notes" || segments[2].toLongOrNull() == null) return false
        return (request.method == "PUT" && segments[3] == "hero") || (request.method == "POST" && segments[3] == "attachments")
    }

    /** Remembers that this browser is in use, at most once a minute (it is what the paired-browsers list shows). */
    private suspend fun recordActivity(session: WebSession) {
        val now = clock()
        var due = false
        lastActivityWrite.compute(session.id) { _, previous ->
            val last = previous ?: session.lastSeenAt
            if (now - last >= WebSessions.TOUCH_INTERVAL_MS) {
                due = true
                now
            } else {
                last
            }
        }
        if (due) {
            val _ = runCatching { sessionStore.touch(session.id, now) }
        }
    }

    suspend fun handle(request: HttpRequest): HttpResponse {
        val path = request.path
        if (path == ROOT_CERTIFICATE_PATH) {
            return handleRootCertificate(request)
        }
        if (!path.startsWith("/api/")) {
            return serveStaticAsset(path)
        }
        if (path == "/api/health" && request.method == "GET") {
            return HttpResponse.json("""{"ok":true,"app":"Remember"}""")
        }
        if (path == "/api/auth" && request.method == "POST") {
            return handleAuth(request)
        }
        if (path == "/api/pair/request" && request.method == "POST") {
            return handlePairRequest(request)
        }
        if (path == "/api/pair/status" && request.method == "POST") {
            return handlePairStatus(request)
        }
        if (path == "/api/about" && request.method == "GET") {
            return handleAbout(request)
        }

        // Only an Authorization header counts. The one exception is a media file fetched with a signed link
        // (`exp` + `sig` for that exact path), which is how <img> and download links work without a header.
        val session = sessionFor(request.bearerToken())
        val signedMedia =
            request.method == "GET" &&
                path.startsWith("/api/media/") &&
                mediaSigner.isValid(path, request.queryParams["exp"], request.queryParams["sig"])
        if (session == null && !signedMedia) {
            return HttpResponse.error(401, "Unauthorized")
        }
        if (session != null) recordActivity(session)

        return when {
            path == "/api/logout" && request.method == "POST" -> {
                val signedOut = session ?: return HttpResponse.error(401, "Unauthorized")
                sessionStore.revoke(signedOut.id)
                HttpResponse.json(json.encodeToString(WebStatusResponse(ok = true)))
            }
            path == "/api/presets" && request.method == "GET" -> HttpResponse.json(json.encodeToString(presetsProvider(clock())))
            path == "/api/icons" && request.method == "GET" ->
                HttpResponse.json(json.encodeToString(iconListingProvider(request.queryParams["q"].orEmpty())))
            path == "/api/ws-ticket" && request.method == "POST" -> {
                val owner = session ?: return HttpResponse.error(401, "Unauthorized")
                HttpResponse.json(json.encodeToString(WebTicketResponse(ticket = webSocketTickets.issue(owner.id))))
            }
            path == "/api/notes" && request.method == "GET" -> handleListNotes(request)
            path == "/api/notes" && request.method == "POST" -> handleCreateNote(request)
            path == "/api/notes/batch" && request.method == "POST" -> handleBatch(request)
            path == "/api/trash/empty" && request.method == "POST" -> handleEmptyTrash()
            path == "/api/convert/html" && request.method == "POST" -> handleConvertHtml(request)
            path.startsWith("/api/media/hero/") && request.method == "GET" -> {
                val noteId =
                    path.removePrefix("/api/media/hero/").toLongOrNull()
                        ?: return HttpResponse.error(400, "Invalid note id")
                noteMedia.hero(noteId)
            }
            path.startsWith("/api/media/attachment/") && request.method == "GET" -> {
                val segments = path.removePrefix("/api/media/attachment/").split('/')
                val noteId = segments.getOrNull(0)?.toLongOrNull()
                val attachmentId = segments.getOrNull(1)?.toLongOrNull()
                if (noteId == null || attachmentId == null) {
                    return HttpResponse.error(400, "Invalid attachment path")
                }
                noteMedia.attachment(noteId, attachmentId)
            }
            path.startsWith("/api/media/action-icon/") && request.method == "GET" -> {
                val segments = path.removePrefix("/api/media/action-icon/").split('/')
                val noteId = segments.getOrNull(0)?.toLongOrNull()
                val index = segments.getOrNull(1)?.toIntOrNull()
                if (noteId == null || index == null) return HttpResponse.error(400, "Invalid action icon path")
                noteMedia.actionPicture(noteId, index)
            }
            path.startsWith("/api/notes/") -> handleNoteSubRoute(request, path.removePrefix("/api/notes/"))
            else -> HttpResponse.error(404, "Endpoint not found")
        }
    }

    /**
     * The About window's links, for the sign-in page as much as for a paired browser: they are only the app's own
     * store, website and policy pages. The version is left out unless the request comes from a paired browser.
     */
    private fun handleAbout(request: HttpRequest): HttpResponse {
        val about = aboutProvider() ?: return HttpResponse.error(404, "Endpoint not found")
        val paired = sessionFor(request.bearerToken()) != null
        return HttpResponse.json(json.encodeToString(if (paired) about else about.copy(version = null)))
    }

    /**
     * Pairs a browser: the right PIN gets a token of its own, and the PIN is replaced on the spot. The check and the
     * replacement happen under one lock, so two browsers racing with the same PIN can't both get in, and anyone who
     * overheard the PIN finds it already dead.
     */
    private suspend fun handleAuth(request: HttpRequest): HttpResponse {
        pinLockRemainingMs().takeIf { remaining -> remaining > 0 }?.let { remaining ->
            return tooManyPinAttempts(remaining)
        }
        val authRequest =
            runCatching { json.decodeFromString<WebAuthRequest>(request.bodyText()) }.getOrNull()
                ?: return HttpResponse.error(400, "Invalid JSON")
        val submittedPin = authRequest.pin.trim()
        return pairingLock.withLock {
            val currentPin = credentialsProvider().pin
            val matches =
                currentPin.isNotBlank() &&
                    MessageDigest.isEqual(
                        currentPin.toByteArray(Charsets.UTF_8),
                        submittedPin.toByteArray(Charsets.UTF_8),
                    )
            when {
                currentPin.isBlank() -> HttpResponse.error(500, "Server credentials not initialized")
                !matches -> {
                    registerWrongPin()
                    val remaining = pinLockRemainingMs()
                    if (remaining > 0) tooManyPinAttempts(remaining) else HttpResponse.error(401, "Invalid pairing PIN")
                }
                else -> {
                    synchronized(pinAttemptLock) {
                        consecutiveWrongPins = 0
                        pinLockedUntilMs = 0L
                    }
                    val token = sessionStore.pair(WebSessions.describeBrowser(request.header("user-agent")), clock())
                    HttpResponse.json(json.encodeToString(WebAuthResponse(token = token)))
                }
            }
        }
    }

    /**
     * A browser's login page asks to be paired by QR code: it gets a request to show as a QR code and a secret to
     * collect the session with. Nothing is granted here; the owner has to open the QR code's link on the phone and
     * tap Connect ([PairingRequests.approve]).
     */
    private fun handlePairRequest(request: HttpRequest): HttpResponse {
        val browser = WebSessions.describeBrowser(request.header("user-agent"))
        return when (val started = pairingRequests.start(browser, request.peerAddress)) {
            is PairingStart.TooSoon ->
                HttpResponse.error(
                    statusCode = 429,
                    message = "Try again in ${started.retryAfterSeconds}s.",
                    extraHeaders = mapOf("Retry-After" to started.retryAfterSeconds.toString()),
                )
            is PairingStart.Created ->
                HttpResponse.json(
                    json.encodeToString(
                        WebPairRequestResponse(
                            id = started.id,
                            secret = started.secret,
                            code = started.code,
                            link = PairingLink.build(started.id),
                            expiresIn = started.expiresInSeconds,
                        ),
                    ),
                )
        }
    }

    /**
     * The root certificate, as a download, so a browser can trust this phone without the file being carried over from
     * it. It needs no sign-in: the login page offers it before anyone is signed in, and the file is public by nature
     * (the certificate only, never the key that signs with it). It exists only while Device pairing runs over HTTPS.
     */
    private suspend fun handleRootCertificate(request: HttpRequest): HttpResponse {
        if (request.method != "GET") return HttpResponse.error(404, "Not found")
        val pem = rootCertificateProvider() ?: return HttpResponse.error(404, "Not found")
        return HttpResponse.bytes(
            bytes = pem.toByteArray(Charsets.US_ASCII),
            contentType = ROOT_CERTIFICATE_MIME_TYPE,
            extraHeaders = mapOf("Content-Disposition" to "attachment; filename=\"$ROOT_CERTIFICATE_FILE_NAME\""),
        )
    }

    /**
     * The page asks whether its request has been answered. When the owner approved it, this is where the session is
     * made, under the same lock as PIN pairing, so the one-time PIN is replaced by the same step and a PIN overheard
     * earlier is dead the moment any browser pairs.
     */
    private suspend fun handlePairStatus(request: HttpRequest): HttpResponse {
        val body =
            runCatching { json.decodeFromString<WebPairStatusRequest>(request.bodyText()) }.getOrNull()
                ?: return HttpResponse.error(400, "Invalid JSON")
        val answer =
            when (val polled = pairingRequests.poll(body.id, body.secret)) {
                PairingPoll.Pending -> WebPairStatusResponse(status = "pending")
                PairingPoll.Declined -> WebPairStatusResponse(status = "declined")
                PairingPoll.Expired -> WebPairStatusResponse(status = "expired")
                is PairingPoll.Approved -> {
                    val token = pairingLock.withLock { sessionStore.pair(polled.browser, clock()) }
                    WebPairStatusResponse(status = "approved", token = token)
                }
            }
        return HttpResponse.json(json.encodeToString(answer))
    }

    /**
     * A 6-digit PIN is only 1M guesses, so after [FREE_PIN_ATTEMPTS] wrong tries the endpoint locks
     * for 30 s, doubling per further miss up to 5 min. The lock is global (the tiny HTTP layer
     * does not surface the client address), which also means a stranger can briefly lock you out;
     * that is the safer failure.
     */
    private fun registerWrongPin() {
        synchronized(pinAttemptLock) {
            consecutiveWrongPins++
            if (consecutiveWrongPins >= FREE_PIN_ATTEMPTS) {
                val doublings = (consecutiveWrongPins - FREE_PIN_ATTEMPTS).coerceAtMost(MAX_PIN_LOCK_DOUBLINGS)
                val lockMs = (BASE_PIN_LOCK_MS shl doublings).coerceAtMost(MAX_PIN_LOCK_MS)
                pinLockedUntilMs = clock() + lockMs
            }
        }
    }

    private fun pinLockRemainingMs(): Long = synchronized(pinAttemptLock) { pinLockedUntilMs - clock() }

    private fun tooManyPinAttempts(remainingMs: Long): HttpResponse {
        val seconds = ((remainingMs + 999) / 1000).coerceAtLeast(1)
        return HttpResponse.error(
            statusCode = 429,
            message = "Too many wrong PINs. Try again in ${seconds}s.",
            extraHeaders = mapOf("Retry-After" to seconds.toString()),
        )
    }

    private suspend fun handleListNotes(request: HttpRequest): HttpResponse {
        val shelf = request.queryParams["shelf"]?.lowercase(Locale.ROOT) ?: "active"
        val query = request.queryParams["q"]?.trim().orEmpty()
        val includeSecret = credentialsProvider().includeSecretNotes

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
            rawNotes.filter { noteWithItems -> isNoteAccessible(noteWithItems.note, includeSecret) }
        val baseViewOptions = viewOptionsProvider()
        val effectiveViewOptions =
            baseViewOptions.copy(
                groupBy =
                    request.queryParams["groupBy"]
                        ?.let { raw -> runCatching { GroupBy.valueOf(raw.uppercase(Locale.ROOT)) }.getOrNull() }
                        ?: baseViewOptions.groupBy,
                sortKey =
                    request.queryParams["sortKey"]
                        ?.let { raw -> runCatching { SortKey.valueOf(raw.uppercase(Locale.ROOT)) }.getOrNull() }
                        ?: baseViewOptions.sortKey,
                sortDir =
                    request.queryParams["sortDir"]
                        ?.let { raw -> runCatching { SortDir.valueOf(raw.uppercase(Locale.ROOT)) }.getOrNull() }
                        ?: baseViewOptions.sortDir,
            )
        val sortedNotes = sortNotes(accessibleNotes, effectiveViewOptions)
        val sections =
            if (shelf == "active") {
                buildSectionsFromHomeArrangement(arrangeItems(accessibleNotes, effectiveViewOptions))
            } else {
                emptyList()
            }
        val visibleNotes = sortedNotes.map { noteWithItems -> noteWithItems.toDto(mediaSigner::sign) }

        val tags =
            visibleTagSuggestions(
                includeSecret = includeSecret,
                // The unfiltered active shelf is already in hand; otherwise it is fetched on demand.
                activeNotes = rawNotes.takeIf { shelf == "active" && query.isEmpty() },
            )
        val payload =
            WebNotesResponse(
                notes = visibleNotes,
                sections = sections,
                viewOptions =
                    WebViewOptionsDto(
                        groupBy = effectiveViewOptions.groupBy.name,
                        sortKey = effectiveViewOptions.sortKey.name,
                        sortDir = effectiveViewOptions.sortDir.name,
                    ),
                tags = tags,
                tagColors = resolveTagColors(visibleNotes.flatMap { note -> note.tags } + tags),
                accent = accentProvider(),
                pureBlack = pureBlackProvider(),
                liquidGlass = liquidGlassProvider(),
                serverTime = clock(),
            )
        return HttpResponse.json(json.encodeToString(payload))
    }

    /**
     * Pasting formatted text into a note: the browser hands over the clipboard's HTML and gets the
     * phone's own conversion back ([htmlToMarkdown], the same one the phone's editor uses), so a
     * paste turns out identical on both. Oversized clips are refused; the browser then pastes plain text.
     */
    private fun handleConvertHtml(request: HttpRequest): HttpResponse {
        val body =
            runCatching { json.decodeFromString<WebHtmlRequest>(request.bodyText()) }.getOrNull()
                ?: return HttpResponse.error(400, "Invalid JSON")
        if (body.html.length > MAX_PASTED_HTML_CHARS) return HttpResponse.error(413, "Clipboard too large to convert")
        val markdown = runCatching { htmlToMarkdown(body.html) }.getOrDefault("")
        return HttpResponse.json(json.encodeToString(WebMarkdownResponse(markdown = markdown)))
    }

    /**
     * Same lookup the phone's chips use (`tagColor` in TagChip.kt): the colour stored for the
     * normalised name, otherwise a stable default picked from the name's hash. Resolving it here
     * keeps the browser from re-implementing the palette and the hash.
     */
    private suspend fun resolveTagColors(names: Collection<String>): Map<String, String> {
        val stored =
            noteRepository.tagRepository
                ?.observeTagColorMap()
                ?.first()
                .orEmpty()
        return names.distinct().associateWith { name ->
            val key = normalizeTagName(name)
            stored[key]?.let(::normalizeHex) ?: "#%06X".format(TagPalette.defaultFor(key).toArgb() and 0xFFFFFF)
        }
    }

    /**
     * Phone-identical tag suggestions, minus any tag that only exists on notes this browser may not
     * see (locked/secret ones), so the sidebar cannot leak the names of hidden notes' tags.
     */
    private suspend fun visibleTagSuggestions(
        includeSecret: Boolean,
        activeNotes: List<NoteWithItems>?,
    ): List<String> {
        val suggestions = noteRepository.observeActiveTagSuggestions().first()
        if (includeSecret) return suggestions
        val tagsOnVisibleNotes =
            (activeNotes ?: noteRepository.observeActive().first())
                .filter { noteWithItems -> isNoteAccessible(noteWithItems.note, includeSecret = false) }
                .flatMap { noteWithItems -> noteWithItems.note.tags }
                .map(::normalizeTagName)
                .toSet()
        return suggestions.filter { tag -> normalizeTagName(tag) in tagsOnVisibleNotes }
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

    private suspend fun handleCreateNote(request: HttpRequest): HttpResponse {
        val body =
            runCatching { json.decodeFromString<WebSaveNoteRequest>(request.bodyText()) }.getOrNull()
                ?: return HttpResponse.error(400, "Invalid JSON")
        val kind = parseNoteKind(body.kind)
        validateSaveContentLimits(body, kind, existing = null)?.let { errorMessage ->
            return HttpResponse.error(400, errorMessage)
        }
        val actions = resolveActions(body.actions, existing = null) ?: return HttpResponse.error(400, "Invalid notification action")
        val icon = resolveWebIconKey(body.icon, existingKey = null) ?: return HttpResponse.error(400, "Invalid icon")
        val options = buildNoteOptions(body, existing = null, actions = actions, icon = icon)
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
            HttpResponse.json(json.encodeToString(created.toDto(mediaSigner::sign)), statusCode = 201)
        } else {
            HttpResponse.json(json.encodeToString(WebStatusResponse(ok = true, id = newId)), statusCode = 201)
        }
    }

    /**
     * pin / star / done / archive / trash / delete for one or many notes. Ids the browser may not
     * see are silently skipped. Only notes whose state actually changes are reported (and become
     * part of the returned `undo`), so undoing never reverts something that was already set.
     */
    private suspend fun handleBatch(request: HttpRequest): HttpResponse {
        val body =
            runCatching { json.decodeFromString<WebBatchRequest>(request.bodyText()) }.getOrNull()
                ?: return HttpResponse.error(400, "Invalid JSON")
        val includeSecret = credentialsProvider().includeSecretNotes
        val notes =
            body.ids
                .distinct()
                .mapNotNull { id -> noteRepository.get(id) }
                .filter { noteWithItems -> isNoteAccessible(noteWithItems.note, includeSecret) }
        val ids = notes.map { noteWithItems -> noteWithItems.note.id }

        fun idsWhere(predicate: (NoteEntity) -> Boolean): List<Long> = notes.filter { noteWithItems -> predicate(noteWithItems.note) }.map { noteWithItems -> noteWithItems.note.id }

        val changed: Collection<Long>
        val undo: WebBatchRequest?
        when (body.action) {
            "pin", "unpin" -> {
                val pin = body.action == "pin"
                changed = noteRepository.setPinned(ids, pin)
                undo = inverseOf(if (pin) "unpin" else "pin", changed)
            }
            "star", "unstar" -> {
                val star = body.action == "star"
                changed = noteRepository.setStarred(ids, star)
                undo = inverseOf(if (star) "unstar" else "star", changed)
            }
            "archive" -> {
                changed = idsWhere { note -> !note.archived }
                noteRepository.archiveNotes(changed)
                undo = inverseOf("unarchive", changed)
            }
            "unarchive" -> {
                changed = idsWhere { note -> note.archived }
                noteRepository.unarchiveNotes(changed)
                undo = inverseOf("archive", changed)
            }
            "trash" -> {
                changed = idsWhere { note -> !note.trashed }
                noteRepository.moveToTrash(changed)
                undo = inverseOf("restore", changed)
            }
            "restore" -> {
                changed = idsWhere { note -> note.trashed }
                noteRepository.restoreFromTrash(changed)
                undo = inverseOf("trash", changed)
            }
            "done" -> {
                val snapshots = noteRepository.markCompleted(ids)
                changed = snapshots.keys
                undo = inverseOf("undone", changed, snapshots.mapValues { (_, snapshot) -> snapshot.toDto() })
            }
            "undone" -> {
                noteRepository.markIncomplete(ids, body.snapshots.mapValues { (_, snapshot) -> snapshot.toSnapshot() })
                changed = ids
                undo = null
            }
            // Permanent deletion only ever applies to notes already in the trash, and is not undoable.
            "delete" -> {
                changed = idsWhere { note -> note.trashed }
                noteRepository.deleteForever(changed)
                undo = null
            }
            else -> return HttpResponse.error(400, "Unknown action")
        }
        return HttpResponse.json(json.encodeToString(WebBatchResponse(ids = changed.toList(), undo = undo)))
    }

    private fun inverseOf(
        action: String,
        ids: Collection<Long>,
        snapshots: Map<Long, WebCompletionSnapshotDto> = emptyMap(),
    ): WebBatchRequest? = if (ids.isEmpty()) null else WebBatchRequest(ids = ids.toList(), action = action, snapshots = snapshots)

    /** Empties the trash, but only the notes this browser is allowed to see, never hidden locked ones. */
    private suspend fun handleEmptyTrash(): HttpResponse {
        val includeSecret = credentialsProvider().includeSecretNotes
        val ids =
            noteRepository
                .observeTrashed()
                .first()
                .filter { noteWithItems -> isNoteAccessible(noteWithItems.note, includeSecret) }
                .map { noteWithItems -> noteWithItems.note.id }
        noteRepository.deleteForever(ids)
        return HttpResponse.json(json.encodeToString(WebStatusResponse(ok = true)))
    }

    private suspend fun handleNoteSubRoute(
        request: HttpRequest,
        subPath: String,
    ): HttpResponse {
        val segments = subPath.split('/').filter { it.isNotEmpty() }
        val noteId = segments.firstOrNull()?.toLongOrNull() ?: return HttpResponse.error(400, "Invalid note id")
        val existing = noteRepository.get(noteId)
        // A hidden (locked/secret) note answers exactly like a missing one, so ids can't be probed.
        if (existing == null || !isNoteAccessible(existing.note, credentialsProvider().includeSecretNotes)) {
            return HttpResponse.error(404, "Note not found")
        }

        if (segments.size == 1) {
            return when (request.method) {
                "GET" -> HttpResponse.json(json.encodeToString(existing.toDto(mediaSigner::sign)))
                "PUT" -> readOnlyRefusal(existing) ?: handleUpdateNote(request, existing)
                "DELETE" -> {
                    noteRepository.deleteForever(noteId)
                    HttpResponse.json(json.encodeToString(WebStatusResponse(ok = true, id = noteId)))
                }
                else -> HttpResponse.error(405, "Method not allowed")
            }
        }

        val action = segments[1]
        when (action) {
            "hero" -> return handleHero(request, existing)
            "attachments" -> return handleAttachments(request, existing, segments.getOrNull(2))
        }
        if (request.method != "POST") return HttpResponse.error(405, "Method not allowed")

        return when (action) {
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
                if (existing.items.none { candidate -> candidate.id == itemId }) {
                    return HttpResponse.error(404, "Checklist item not found")
                }
                readOnlyRefusal(existing)?.let { refusal -> return refusal }
                toggleChecklistItem(existing, itemId)
                HttpResponse.json(json.encodeToString(WebStatusResponse(ok = true, id = noteId)))
            }
            else -> HttpResponse.error(404, "Unknown action")
        }
    }

    /**
     * The phone opens archived and trashed notes read-only (its editor's `readOnly = shelfState != ACTIVE`) and tells
     * you to unarchive / restore first, so the web must not change their content either. Answered 403, never 409
     * (the browser reads a 409 as "changed on the phone, overwrite?"). Moving the note between shelves goes through
     * `batch`, which stays open, so unarchiving / restoring is how to make it editable again.
     */
    private fun readOnlyRefusal(note: NoteWithItems): HttpResponse? =
        when {
            note.note.trashed -> HttpResponse.error(403, "In trash. Restore to make changes.")
            note.note.archived -> HttpResponse.error(403, "Archived. Unarchive to make changes.")
            else -> null
        }

    /**
     * Same parent/child rules as the phone's list editor (checking a parent checks its children,
     * the last child checks the parent), by running the phone's own [ChecklistEditor] and then
     * flipping only the rows whose state it changed.
     */
    private suspend fun toggleChecklistItem(
        note: NoteWithItems,
        itemId: Long,
    ) {
        val before = note.items.map { item -> item.toEditable() }
        val after = ChecklistEditor.toggleChecked(before, itemId).items
        val changedIds =
            after
                .filterIndexed { index, item -> item.checked != before[index].checked }
                .map { item -> item.localId }
                .toSet()
        note.items
            .filter { item -> item.id in changedIds }
            .forEach { item -> noteRepository.toggleItemChecked(item) }
    }

    private suspend fun handleUpdateNote(
        request: HttpRequest,
        existing: NoteWithItems,
    ): HttpResponse {
        val body =
            runCatching { json.decodeFromString<WebSaveNoteRequest>(request.bodyText()) }.getOrNull()
                ?: return HttpResponse.error(400, "Invalid JSON")
        if (body.baseUpdatedAt != null && body.baseUpdatedAt != existing.note.updatedAt) {
            return HttpResponse.error(409, "This note was changed on the phone. Reload it before saving.")
        }
        val targetKind = parseNoteKind(body.kind)
        validateSaveContentLimits(body, targetKind, existing = existing)?.let { errorMessage ->
            return HttpResponse.error(400, errorMessage)
        }
        val actions = resolveActions(body.actions, existing = existing.note) ?: return HttpResponse.error(400, "Invalid notification action")
        val icon = resolveWebIconKey(body.icon, existing.note.iconKey) ?: return HttpResponse.error(400, "Invalid icon")
        val options = buildNoteOptions(body, existing = existing.note, actions = actions, icon = icon)
        val noteId = existing.note.id

        when {
            existing.note.kind == NoteKind.NOTE && targetKind == NoteKind.LIST -> {
                // Carry the body over as list items (the phone only offers this when it converts
                // cleanly) instead of silently discarding it.
                val items =
                    toPersistableItems(body.items).ifEmpty {
                        val source = body.body.ifBlank { existing.note.body }
                        if (source.isNotBlank() && !canConvertMarkdownNoteToChecklist(source)) {
                            return HttpResponse.error(400, "This note has formatting that can't become a checklist")
                        }
                        markdownToPersistableChecklistItems(source)
                    }
                noteRepository.convertNoteToList(
                    id = noteId,
                    title = body.title,
                    items = items,
                    options = options,
                )
            }
            existing.note.kind == NoteKind.LIST && targetKind == NoteKind.NOTE -> {
                // Same as the phone: a checklist becomes `- [ ]` Markdown rather than losing its items.
                val editable =
                    if (body.items.isNotEmpty()) {
                        body.items.map { item -> item.toEditable() }
                    } else {
                        existing.items.map { item -> item.toEditable() }
                    }
                noteRepository.convertListToNote(
                    id = noteId,
                    title = body.title,
                    body = body.body.ifBlank { checklistToMarkdown(editable.sortedBy { item -> item.sortOrder }) },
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
        return HttpResponse.json(json.encodeToString(updated.toDto(mediaSigner::sign)))
    }

    /** `PUT` sets (or replaces) the note's cover picture from the request body; `DELETE` takes it off. The answer is the note. */
    private suspend fun handleHero(
        request: HttpRequest,
        existing: NoteWithItems,
    ): HttpResponse {
        val noteId = existing.note.id
        return when (request.method) {
            "PUT" -> {
                readOnlyRefusal(existing)?.let { refusal -> return refusal }
                val store = mediaStore ?: return HttpResponse.error(404, "Endpoint not found")
                val upload = request.bodyFile ?: return HttpResponse.error(400, "Nothing was uploaded")
                if (!store.isPicture(upload)) return HttpResponse.error(415, "That isn't a picture the phone can read")
                val stored =
                    store.saveHero(upload, uploadMimeType(request))
                        ?: return HttpResponse.error(500, "The phone couldn't save the picture")
                // A different picture needs its own crop, so the old one's framing is dropped (the browser has no framing yet).
                noteRepository.updatePictureUri(noteId, stored, keepFraming = false)
                noteResponse(noteId)
            }
            "DELETE" -> {
                readOnlyRefusal(existing)?.let { refusal -> return refusal }
                if (!existing.note.pictureUri.isNullOrBlank()) noteRepository.updatePictureUri(noteId, null)
                noteResponse(noteId)
            }
            else -> HttpResponse.error(405, "Method not allowed")
        }
    }

    /** `POST .../attachments` adds the request body as a file (named by `X-File-Name`); `DELETE .../attachments/{id}` removes one. */
    private suspend fun handleAttachments(
        request: HttpRequest,
        existing: NoteWithItems,
        attachmentSegment: String?,
    ): HttpResponse {
        val noteId = existing.note.id
        return when {
            request.method == "POST" && attachmentSegment == null -> {
                readOnlyRefusal(existing)?.let { refusal -> return refusal }
                val store = mediaStore ?: return HttpResponse.error(404, "Endpoint not found")
                val upload = request.bodyFile ?: return HttpResponse.error(400, "Nothing was uploaded")
                val saved =
                    store.saveAttachment(noteId, upload, uploadFileName(request), uploadMimeType(request))
                        ?: return HttpResponse.error(500, "The phone couldn't save the file")
                noteRepository.addAttachment(noteId, saved.uriString, saved.displayName, saved.mimeType)
                noteResponse(noteId, statusCode = 201)
            }
            request.method == "DELETE" && attachmentSegment != null -> {
                val attachmentId = attachmentSegment.toLongOrNull() ?: return HttpResponse.error(400, "Invalid attachment id")
                // Only this note's own attachments: an id from another note must not be removable through this one.
                if (existing.attachments.none { attachment -> attachment.id == attachmentId }) {
                    return HttpResponse.error(404, "Attachment not found")
                }
                readOnlyRefusal(existing)?.let { refusal -> return refusal }
                noteRepository.removeAttachment(attachmentId)
                noteResponse(noteId)
            }
            else -> HttpResponse.error(405, "Method not allowed")
        }
    }

    private suspend fun noteResponse(
        noteId: Long,
        statusCode: Int = 200,
    ): HttpResponse {
        val note = noteRepository.get(noteId) ?: return HttpResponse.error(404, "Note not found")
        return HttpResponse.json(json.encodeToString(note.toDto(mediaSigner::sign)), statusCode = statusCode)
    }

    /** The upload's declared type, if it is a plain `type/subtype` (it is only used to label the file when it is served back). */
    private fun uploadMimeType(request: HttpRequest): String? =
        request
            .header("content-type")
            ?.substringBefore(';')
            ?.trim()
            ?.lowercase(Locale.ROOT)
            ?.takeIf { type -> type.length <= 100 && UPLOAD_MIME_PATTERN.matches(type) && type != "application/octet-stream" }

    /** The file's name from `X-File-Name` (percent-encoded by the page), with anything path-like or unprintable removed. */
    private fun uploadFileName(request: HttpRequest): String {
        val decoded =
            runCatching { URLDecoder.decode(request.header("x-file-name").orEmpty().replace("+", "%2B"), "UTF-8") }.getOrDefault("")
        return decoded
            .filter { char -> !char.isISOControl() && char != '/' && char != '\\' }
            .trim()
            .trimStart('.')
            .take(MAX_UPLOAD_NAME_CHARS)
            .ifBlank { "attachment" }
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
        // The icon fonts and brand images never change within an app version; everything else is revalidated on load.
        val cacheControl =
            if (normalized.endsWith(".ttf") || normalized.startsWith(WebBrandIcons.PATH_PREFIX)) "public, max-age=86400" else "no-cache"
        return HttpResponse.bytes(bytes, mimeTypeForPath(normalized), cacheControl = cacheControl)
    }

    private fun parseNoteKind(raw: String): NoteKind = runCatching { NoteKind.valueOf(raw.uppercase(Locale.ROOT)) }.getOrDefault(NoteKind.NOTE)

    private fun parseImportance(raw: String): Importance = runCatching { Importance.valueOf(raw.uppercase(Locale.ROOT)) }.getOrDefault(Importance.DEFAULT)

    private fun parseVisibility(raw: String?): Visibility? = raw?.let { runCatching { Visibility.valueOf(it.uppercase(Locale.ROOT)) }.getOrNull() }

    /**
     * The notification action a save leaves the note with, or `null` when the browser sent one the phone
     * would not accept (answered with a 400). Absent keeps what the note has; an empty list removes it.
     */
    private fun resolveActions(
        requested: List<WebActionDto>?,
        existing: NoteEntity?,
    ): List<NoteAction>? {
        if (requested == null) return existing?.actions.orEmpty()
        val sent = requested.firstOrNull() ?: return emptyList()
        val current = existing?.actions?.firstOrNull()
        val type = runCatching { ActionType.valueOf(sent.type.uppercase(Locale.ROOT)) }.getOrNull() ?: return null
        val title = sent.title.trim()
        if (title.isEmpty() || title.length > MAX_ACTION_TITLE_CHARS) return null

        // These two point at an app or shortcut only the phone's own pickers can choose, so the browser can
        // keep the one the note has (and rename its button), never create or retarget one.
        if (type == ActionType.OPEN_APP || type == ActionType.OPEN_SHORTCUT) {
            return if (current != null && current.type == type) listOf(current.copy(title = title)) else null
        }

        val details = if (type.requiresDetails()) sent.details.trim() else ""
        if (type.requiresDetails() && (details.isEmpty() || details.length > MAX_ACTION_DETAILS_CHARS)) return null
        val validTarget =
            when (type) {
                ActionType.CALL_NUMBER, ActionType.SEND_MESSAGE -> details.isValidPhoneActionValue()
                ActionType.SEND_EMAIL -> details.isValidEmailActionValue()
                else -> true
            }
        if (!validTarget) return null

        // Same target as before: keep the contact name and avatar the phone stored with it. A newly typed
        // target has neither (the phone does not look it up in the contacts), exactly as when it is typed there.
        val sameTarget = current != null && current.type == type && current.details == details
        return listOf(
            NoteAction(
                type = type,
                title = title,
                details = details,
                extra = current?.extra?.takeIf { sameTarget },
                iconData = current?.iconData?.takeIf { sameTarget },
            ),
        )
    }

    private fun buildNoteOptions(
        request: WebSaveNoteRequest,
        existing: NoteEntity?,
        actions: List<NoteAction>,
        icon: WebIconKey,
    ): NoteOptions {
        // null = the browser didn't touch reminders: keep whatever the phone has (recurrence,
        // 2nd/3rd reminders, snooze origin) exactly as is.
        val reminderList =
            request.reminders?.map { reminder -> reminder.toReminder() }
                ?: existing?.getActiveReminders().orEmpty()
        val primaryReminder = reminderList.minByOrNull { reminder -> reminder.reminderAt }
        val cleanedTags =
            request.tags
                .map { tag -> tag.trim() }
                .filter { tag -> tag.isNotEmpty() && tag != RememberReservedTags.STARRED }
                .distinct()
        val finalTags =
            if (existing?.starred == true) {
                (cleanedTags + RememberReservedTags.STARRED).distinct()
            } else {
                cleanedTags
            }
        return NoteOptions(
            reminderAt = primaryReminder?.reminderAt,
            importance = parseImportance(request.importance),
            visibility = parseVisibility(request.visibility) ?: existing?.visibility ?: Visibility.DEFAULT,
            pictureUri = existing?.pictureUri,
            pictureHeroFraming = existing?.pictureHeroFraming,
            locked = existing?.locked ?: false,
            iconKey = icon.key,
            actions = actions,
            tags = finalTags,
            recurrence = primaryReminder?.recurrence,
            reminders = reminderList,
            uncheckAllOnDone = existing?.uncheckAllOnDone ?: false,
        )
    }

    private fun validateSaveContentLimits(
        body: WebSaveNoteRequest,
        targetKind: NoteKind,
        existing: NoteWithItems?,
    ): String? {
        if (exceedsContentLimit(body.title.length, ContentLimits.MAX_TITLE_CHARS, existing?.note?.title?.length)) {
            return "Title is too long (max ${ContentLimits.MAX_TITLE_CHARS} characters)"
        }
        if (targetKind == NoteKind.NOTE) {
            if (exceedsContentLimit(body.body.length, ContentLimits.MAX_NOTE_BODY_CHARS, existing?.note?.body?.length)) {
                return "Note is too long (max ${ContentLimits.MAX_NOTE_BODY_CHARS} characters)"
            }
        } else {
            if (exceedsContentLimit(body.items.size, ContentLimits.MAX_CHECKLIST_ITEMS, existing?.items?.size)) {
                return "Checklist has too many items (max ${ContentLimits.MAX_CHECKLIST_ITEMS} items)"
            }
            val existingItemsById = existing?.items?.associateBy { item -> item.id }.orEmpty()
            for (item in body.items) {
                val previousItem = existingItemsById[item.id]
                if (exceedsContentLimit(item.text.length, ContentLimits.MAX_CHECKLIST_ITEM_TEXT_CHARS, previousItem?.text?.length)) {
                    return "Checklist item is too long (max ${ContentLimits.MAX_CHECKLIST_ITEM_TEXT_CHARS} characters)"
                }
                if (exceedsContentLimit(item.details.length, ContentLimits.MAX_CHECKLIST_ITEM_DETAILS_CHARS, previousItem?.details?.length)) {
                    return "Checklist item details are too long (max ${ContentLimits.MAX_CHECKLIST_ITEM_DETAILS_CHARS} characters)"
                }
            }
        }
        return null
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
        /** Where the login page's "Download root certificate" button points. */
        internal const val ROOT_CERTIFICATE_PATH = "/ca.crt"
        internal const val ROOT_CERTIFICATE_MIME_TYPE = "application/x-x509-ca-cert"
        internal const val ROOT_CERTIFICATE_FILE_NAME = "remember-root-ca.crt"

        private const val FREE_PIN_ATTEMPTS = 5
        private const val BASE_PIN_LOCK_MS = 30_000L
        private const val MAX_PIN_LOCK_MS = 5 * 60_000L
        private const val MAX_PIN_LOCK_DOUBLINGS = 4

        /** Same ceiling the phone's own rich-text paste uses (MarkdownPasteClipboard). */
        private const val MAX_PASTED_HTML_CHARS = 2_000_000

        /** The largest picture or attached file taken from the browser. The phone has no limit of its own; this keeps one upload from filling it. */
        const val MAX_UPLOAD_BYTES = 25L * 1024 * 1024

        private const val MAX_UPLOAD_NAME_CHARS = 120

        /** The phone puts no limit on an action's button label or target; these keep one request from storing an essay. */
        private const val MAX_ACTION_TITLE_CHARS = 200
        private const val MAX_ACTION_DETAILS_CHARS = 2_000
        private val UPLOAD_MIME_PATTERN = Regex("[a-z0-9][a-z0-9._+-]*/[a-z0-9][a-z0-9._+-]*")

        /**
         * Secret notes (visibility = SECRET) show in the browser only when the user turned that on. The old
         * per-note `locked` flag - no screen can set it any more, but older data and backups still carry it -
         * is kept hidden the same way, so nothing that was once locked ever leaks through the browser.
         */
        internal fun isNoteAccessible(
            note: NoteEntity,
            includeSecret: Boolean,
        ): Boolean {
            if (includeSecret) return true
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
                path.endsWith(".ttf") -> "font/ttf"
                else -> "application/octet-stream"
            }
    }
}

private fun NoteReminder.toDto(): WebReminderDto = WebReminderDto(reminderAt = reminderAt, recurrence = recurrence, originalReminderAt = originalReminderAt)

/** A shortcut's target is an intent URI nobody needs to read; the browser only needs its name ([NoteAction.extra]). */
private fun NoteAction.toDto(
    noteId: Long,
    index: Int,
    signUrl: (String) -> String,
): WebActionDto =
    WebActionDto(
        type = type.name,
        title = title,
        details = if (type == ActionType.OPEN_SHORTCUT) "" else details,
        extra = extra,
        // `v` changes with the picture, so a different contact's avatar is not served from the browser's cache.
        iconUrl = if (mayHaveIcon()) signUrl("/api/media/action-icon/$noteId/$index") + "&v=" + Integer.toHexString("$type|$details|${iconData?.hashCode()}".hashCode()) else null,
    )

/** Whether the phone shows a picture for this action. Whether it can find it is up to the route (it answers 404 if not). */
private fun NoteAction.mayHaveIcon(): Boolean =
    when (type) {
        ActionType.CALL_NUMBER, ActionType.SEND_MESSAGE -> !iconData.isNullOrBlank()
        ActionType.OPEN_SHORTCUT -> !iconData.isNullOrBlank() || details.isNotBlank()
        ActionType.OPEN_APP -> details.isNotBlank()
        else -> false
    }

private fun WebReminderDto.toReminder(): NoteReminder = NoteReminder(reminderAt = reminderAt, recurrence = recurrence, originalReminderAt = originalReminderAt)

private fun NoteCompletionSnapshot.toDto(): WebCompletionSnapshotDto = WebCompletionSnapshotDto(reminderAt = reminderAt, recurrence = recurrence, reminders = reminders.map { reminder -> reminder.toDto() })

private fun WebCompletionSnapshotDto.toSnapshot(): NoteCompletionSnapshot = NoteCompletionSnapshot(reminderAt = reminderAt, recurrence = recurrence, reminders = reminders.map { reminder -> reminder.toReminder() })

private fun ChecklistItemEntity.toEditable(): EditableItem =
    EditableItem(
        localId = id,
        text = text,
        checked = checked,
        sortOrder = sortOrder,
        parentLocalId = parentId,
        depth = depth,
        details = details,
    )

private fun WebChecklistItemDto.toEditable(): EditableItem =
    EditableItem(
        localId = id,
        text = text,
        checked = checked,
        sortOrder = sortOrder,
        parentLocalId = parentId,
        depth = depth,
        details = details,
    )

/** [signUrl] turns a media path into a signed, expiring link, so the page never has to put its token in a URL. */
private fun NoteWithItems.toDto(signUrl: (String) -> String): WebNoteDto {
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
        // `v` only changes when the picture does (a replaced hero keeps its path, and the browser caches that for a while).
        heroUrl =
            if (note.pictureUri.isNullOrBlank()) {
                null
            } else {
                signUrl("/api/media/hero/${note.id}") + "&v=" + Integer.toHexString(note.pictureUri.hashCode())
            },
        heroFraming =
            if (note.pictureUri.isNullOrBlank()) {
                null
            } else {
                HeroFraming.fromJsonString(note.pictureHeroFraming)?.let { WebHeroFramingDto(it.focalX, it.focalY, it.zoom) }
            },
        locked = note.locked,
        icon = note.toIconDto(),
        tags = RememberReservedTags.userVisibleTags(note.tags),
        reminders = activeReminders.map { reminder -> reminder.toDto() },
        actions = note.actions.mapIndexed { index, action -> action.toDto(note.id, index, signUrl) },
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
                    url = signUrl("/api/media/attachment/${note.id}/${attachment.id}"),
                )
            },
    )
}

/** Same resolution as the phone's note card header. */
private fun NoteEntity.toIconDto(): WebIconDto =
    when (val icon = resolveNoteIcon(iconKey, kind)) {
        is NoteIcon.Symbol -> WebIconDto(type = "symbol", value = icon.name, filled = icon.filled)
        is NoteIcon.Emoji -> WebIconDto(type = "emoji", value = icon.text)
        is NoteIcon.Drawable -> WebIconDto(type = "image", value = normalizeIconKey(iconKey).orEmpty().removePrefix(ICON_DRAWABLE_PREFIX))
        NoteIcon.ListPlaceholder -> WebIconDto(type = "symbol", value = DEFAULT_LIST_HEADER_SYMBOL, placeholder = true)
        NoteIcon.NotePlaceholder -> WebIconDto(type = "symbol", value = DEFAULT_NOTE_HEADER_SYMBOL, placeholder = true)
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
