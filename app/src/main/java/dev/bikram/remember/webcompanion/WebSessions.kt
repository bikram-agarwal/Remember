package dev.bikram.remember.webcompanion

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * One paired browser. Each browser gets a token of its own, so one can be signed out without touching the others,
 * and only a hash of the token is kept: the stored list is useless to anyone who copies it.
 */
@Serializable
data class WebSession(
    val id: String,
    val tokenHash: String,
    /** What the browser called itself when pairing, e.g. "Edge on Windows". */
    val label: String,
    val createdAt: Long,
    val lastSeenAt: Long,
)

/** Where paired browsers are kept. The phone implements this on top of its preferences; tests use memory. */
interface WebSessionStore {
    /** Records a newly paired browser, replaces the one-time PIN, and returns the browser's token (the only copy). */
    suspend fun pair(
        label: String,
        now: Long,
    ): String

    suspend fun touch(
        sessionId: String,
        now: Long,
    )

    suspend fun revoke(sessionId: String)
}

/** The rules for paired browsers, as pure functions. */
object WebSessions {
    /** A browser nobody has used for this long has to pair again. */
    const val IDLE_EXPIRY_MS = 30L * 24 * 60 * 60 * 1000

    /** More browsers than this and the least recently used one is dropped. */
    const val MAX_SESSIONS = 20

    /** "Last used" is only written this often, so browsing doesn't hammer storage. */
    const val TOUCH_INTERVAL_MS = 60_000L

    private const val TOKEN_BYTES = 24
    private const val ID_BYTES = 4
    private val secureRandom = SecureRandom()
    private val json = Json { ignoreUnknownKeys = true }

    fun newToken(): String = randomHex(TOKEN_BYTES)

    private fun randomHex(byteCount: Int): String {
        val bytes = ByteArray(byteCount)
        secureRandom.nextBytes(bytes)
        return bytes.joinToString(separator = "") { value -> "%02x".format(value.toInt() and 0xFF) }
    }

    fun hashToken(token: String): String =
        MessageDigest
            .getInstance("SHA-256")
            .digest(token.toByteArray(Charsets.UTF_8))
            .joinToString(separator = "") { value -> "%02x".format(value.toInt() and 0xFF) }

    fun isExpired(
        session: WebSession,
        now: Long,
    ): Boolean = now - session.lastSeenAt > IDLE_EXPIRY_MS

    /**
     * The live session a token belongs to, or null. Every stored hash is compared (no early exit) so the time
     * taken doesn't depend on how close a guess was.
     */
    fun find(
        sessions: List<WebSession>,
        token: String?,
        now: Long,
    ): WebSession? {
        if (token.isNullOrBlank()) return null
        val presented = hashToken(token).toByteArray(Charsets.UTF_8)
        var match: WebSession? = null
        for (session in sessions) {
            if (MessageDigest.isEqual(presented, session.tokenHash.toByteArray(Charsets.UTF_8))) match = session
        }
        return match?.takeUnless { found -> isExpired(found, now) }
    }

    fun create(
        token: String,
        label: String,
        now: Long,
    ): WebSession =
        WebSession(
            id = randomHex(ID_BYTES),
            tokenHash = hashToken(token),
            label = label.take(MAX_LABEL_CHARS),
            createdAt = now,
            lastSeenAt = now,
        )

    /** [sessions] plus [added], most recently used first; expired ones are dropped and the list is capped. */
    fun paired(
        sessions: List<WebSession>,
        added: WebSession,
        now: Long,
    ): List<WebSession> =
        (sessions.filterNot { existing -> isExpired(existing, now) } + added)
            .sortedByDescending { session -> session.lastSeenAt }
            .take(MAX_SESSIONS)

    fun touched(
        sessions: List<WebSession>,
        id: String,
        now: Long,
    ): List<WebSession> =
        sessions
            .map { session -> if (session.id == id) session.copy(lastSeenAt = now) else session }
            .sortedByDescending { session -> session.lastSeenAt }

    fun revoked(
        sessions: List<WebSession>,
        id: String,
    ): List<WebSession> = sessions.filterNot { session -> session.id == id }

    fun encode(sessions: List<WebSession>): String = json.encodeToString(sessions)

    /** A damaged or missing value means "nobody is paired", never a crash. */
    fun decode(raw: String?): List<WebSession> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<WebSession>>(raw) }.getOrDefault(emptyList())
    }

    private const val MAX_LABEL_CHARS = 60

    /** A short, human name for a browser from its User-Agent, for the paired-browsers list. */
    fun describeBrowser(userAgent: String?): String {
        val ua = userAgent.orEmpty()
        val browser =
            when {
                "Edg/" in ua || "EdgA/" in ua || "EdgiOS/" in ua -> "Edge"
                "OPR/" in ua || "Opera" in ua -> "Opera"
                "Firefox/" in ua || "FxiOS/" in ua -> "Firefox"
                "SamsungBrowser/" in ua -> "Samsung Internet"
                "Chrome/" in ua || "CriOS/" in ua -> "Chrome"
                "Safari/" in ua -> "Safari"
                else -> null
            }
        val system =
            when {
                "Windows" in ua -> "Windows"
                "Android" in ua -> "Android"
                "iPhone" in ua -> "iOS"
                "iPad" in ua -> "iPadOS"
                "Mac OS X" in ua || "Macintosh" in ua -> "macOS"
                "CrOS" in ua -> "ChromeOS"
                "Linux" in ua || "X11" in ua -> "Linux"
                else -> null
            }
        return when {
            browser != null && system != null -> "$browser on $system"
            browser != null -> browser
            system != null -> "Browser on $system"
            else -> "Unknown browser"
        }
    }
}

/**
 * One-time tickets for opening the live-update WebSocket. A browser can't put an Authorization header on a
 * WebSocket, and the token must not travel in the URL, so the page first asks (with its token, in a header)
 * for a ticket that is good for one connection within [TTL_MS]; that ticket is what goes in the URL.
 */
class WebSocketTickets(
    private val clock: () -> Long,
) {
    private val tickets = ConcurrentHashMap<String, Pair<String, Long>>()

    fun issue(sessionId: String): String {
        val now = clock()
        tickets.entries.removeIf { entry -> entry.value.second <= now }
        val ticket = WebSessions.newToken()
        tickets[ticket] = sessionId to now + TTL_MS
        return ticket
    }

    /** The session a ticket was issued to, or null. A ticket works once. */
    fun redeem(ticket: String?): String? {
        if (ticket.isNullOrBlank()) return null
        val (sessionId, expiresAt) = tickets.remove(ticket) ?: return null
        return sessionId.takeIf { expiresAt > clock() }
    }

    companion object {
        const val TTL_MS = 30_000L
    }
}

/**
 * Signs media paths so the browser can load an image or attachment without the session token ever appearing in
 * a URL. A signature covers one path and expires, so a copied link opens that one file for a while and nothing
 * else. The expiry is rounded to the hour so the same link comes back for every refresh within it, which lets
 * the browser keep the picture in its cache.
 */
class MediaUrlSigner(
    private val key: ByteArray = ByteArray(KEY_BYTES).also { bytes -> SecureRandom().nextBytes(bytes) },
    private val clock: () -> Long = System::currentTimeMillis,
) {
    /** [path] with `exp` and `sig` parameters; valid for between one and two hours. */
    fun sign(path: String): String {
        val expires = (clock() / WINDOW_MS + 2) * WINDOW_MS
        return "$path?exp=$expires&sig=${signature(path, expires)}"
    }

    fun isValid(
        path: String,
        exp: String?,
        sig: String?,
    ): Boolean {
        val expires = exp?.toLongOrNull() ?: return false
        if (sig.isNullOrBlank() || expires <= clock()) return false
        return MessageDigest.isEqual(signature(path, expires).toByteArray(Charsets.UTF_8), sig.toByteArray(Charsets.UTF_8))
    }

    private fun signature(
        path: String,
        expires: Long,
    ): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        val digest = mac.doFinal("$path\n$expires".toByteArray(Charsets.UTF_8))
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
    }

    private companion object {
        const val KEY_BYTES = 32
        const val WINDOW_MS = 60 * 60 * 1000L
    }
}
