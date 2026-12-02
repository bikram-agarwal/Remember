package dev.bikram.remember.webcompanion

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.URI
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * The link a browser's QR code holds: `remember://pair?id=<request id>`. A phone camera reads it, the system hands it
 * to Remember, and Remember looks the request up in its own memory (it is the server, so it already knows the request).
 * The link carries nothing secret: the secret that collects the session stays in the browser that asked.
 */
object PairingLink {
    private const val SCHEME = "remember"
    private const val HOST = "pair"
    private val ID_PATTERN = Regex("^[0-9a-f]{${PairingRequests.ID_BYTES * 2}}$")

    fun build(requestId: String): String = "$SCHEME://$HOST?id=$requestId"

    /** The request id inside [link], or null when it isn't a well-formed pairing link. */
    fun parse(link: String?): String? {
        val uri = runCatching { URI(link?.trim().orEmpty()) }.getOrNull() ?: return null
        if (!uri.scheme.equals(SCHEME, ignoreCase = true) || !uri.host.equals(HOST, ignoreCase = true)) return null
        val id =
            uri.rawQuery
                ?.split('&')
                ?.firstOrNull { pair -> pair.startsWith("id=") }
                ?.removePrefix("id=")
                ?: return null
        return id.takeIf { candidate -> ID_PATTERN.matches(candidate) }
    }
}

/** What the phone asks when a pairing link is opened. */
sealed interface PairingPrompt {
    /** A browser is waiting for the owner's say-so: its name, where it is connecting from, and the code on its screen. */
    data class Ask(
        val requestId: String,
        val browser: String,
        val address: String,
        val code: String,
    ) : PairingPrompt

    /** The link is stale: it timed out, was already used or declined, or Device pairing has been switched off. */
    data object Expired : PairingPrompt
}

sealed interface PairingStart {
    data class Created(
        val id: String,
        /** Kept by the browser to collect the session; never in the QR code. */
        val secret: String,
        /** Shown on the browser's screen and on the phone's prompt so the owner can tell they belong together. */
        val code: String,
        val expiresInSeconds: Int,
    ) : PairingStart

    data class TooSoon(
        val retryAfterSeconds: Int,
    ) : PairingStart
}

sealed interface PairingPoll {
    data object Pending : PairingPoll

    data object Declined : PairingPoll

    /** Unknown, timed out, already collected, or the wrong secret: the browser can't tell which, and starts over. */
    data object Expired : PairingPoll

    /** The owner said yes. Handed out once; the caller makes the session. */
    data class Approved(
        val browser: String,
    ) : PairingPoll
}

/**
 * Browsers waiting to be paired by QR code. Everything lives in memory and dies after [TTL_MS]: a pairing request is a
 * two-minute conversation between a browser and its owner, not stored state.
 *
 * Anyone on the local network can ask for a request, so the store limits itself: a host has at most one request at a
 * time (asking again replaces its old one), can't ask more often than every [MIN_INTERVAL_MS], and the whole store
 * holds at most [MAX_PENDING] (the oldest goes first). A request only becomes a session when the owner taps Connect on
 * the phone, so the worst a stranger can do here is put a name and an address in front of the owner, who declines.
 */
class PairingRequests(
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private enum class Decision { PENDING, APPROVED, DECLINED }

    private class Entry(
        val id: String,
        val secretHash: ByteArray,
        val browser: String,
        val address: String,
        val code: String,
        val createdAt: Long,
        var decision: Decision = Decision.PENDING,
    )

    private val lock = Any()
    private val entries = LinkedHashMap<String, Entry>()
    private val lastAskedByAddress = HashMap<String, Long>()
    private val mutablePrompt = MutableStateFlow<PairingPrompt?>(null)

    /** What to show the owner right now (a pairing link was opened), or null. */
    val prompt: StateFlow<PairingPrompt?> = mutablePrompt.asStateFlow()

    /** A browser asks to be paired. [address] is the peer the connection really came from. */
    fun start(
        browser: String,
        address: String,
    ): PairingStart {
        val now = clock()
        synchronized(lock) {
            dropExpired(now)
            lastAskedByAddress[address]?.let { last ->
                val waitMs = MIN_INTERVAL_MS - (now - last)
                if (waitMs > 0) return PairingStart.TooSoon(((waitMs + 999) / 1000).toInt().coerceAtLeast(1))
            }
            lastAskedByAddress[address] = now
            entries.values.firstOrNull { entry -> entry.address == address }?.let { previous -> entries.remove(previous.id) }
            while (entries.size >= MAX_PENDING) entries.remove(entries.keys.first())
            val id = randomHex(ID_BYTES)
            val secret = randomHex(SECRET_BYTES)
            val code = "%04d".format(secureRandom.nextInt(CODE_SPACE))
            entries[id] = Entry(id, hash(secret), browser, address, code, now)
            return PairingStart.Created(id = id, secret = secret, code = code, expiresInSeconds = (TTL_MS / 1000).toInt())
        }
    }

    /** The browser checks whether its request has been answered. An approval can only be collected once. */
    fun poll(
        id: String,
        secret: String,
    ): PairingPoll {
        synchronized(lock) {
            dropExpired(clock())
            val entry = entries[id] ?: return PairingPoll.Expired
            if (!MessageDigest.isEqual(entry.secretHash, hash(secret))) return PairingPoll.Expired
            return when (entry.decision) {
                Decision.PENDING -> PairingPoll.Pending
                Decision.DECLINED -> PairingPoll.Declined.also { entries.remove(id) }
                Decision.APPROVED -> PairingPoll.Approved(entry.browser).also { entries.remove(id) }
            }
        }
    }

    /** The owner opened a pairing link: shows the question, or says the link is stale. */
    fun open(id: String) {
        synchronized(lock) {
            dropExpired(clock())
            val entry = entries[id]?.takeIf { found -> found.decision == Decision.PENDING }
            mutablePrompt.value =
                if (entry == null) {
                    PairingPrompt.Expired
                } else {
                    PairingPrompt.Ask(requestId = entry.id, browser = entry.browser, address = entry.address, code = entry.code)
                }
        }
    }

    /** The owner tapped Connect. False when the request is gone (timed out, replaced, or Device pairing was turned off). */
    fun approve(id: String): Boolean = decide(id, Decision.APPROVED)

    fun decline(id: String) {
        decide(id, Decision.DECLINED)
    }

    fun dismissPrompt() {
        mutablePrompt.value = null
    }

    /** Device pairing was switched off (or the server stopped): nothing waiting can be answered any more. */
    fun clear() {
        synchronized(lock) {
            entries.clear()
            lastAskedByAddress.clear()
            mutablePrompt.value = null
        }
    }

    private fun decide(
        id: String,
        decision: Decision,
    ): Boolean {
        synchronized(lock) {
            dropExpired(clock())
            val entry = entries[id]?.takeIf { found -> found.decision == Decision.PENDING }
            if (entry == null) {
                mutablePrompt.value = PairingPrompt.Expired
                return false
            }
            entry.decision = decision
            mutablePrompt.value = null
            return true
        }
    }

    private fun dropExpired(now: Long) {
        entries.values.removeAll { entry -> now - entry.createdAt > TTL_MS }
        lastAskedByAddress.values.removeAll { last -> now - last > MIN_INTERVAL_MS }
    }

    private fun hash(secret: String): ByteArray = MessageDigest.getInstance("SHA-256").digest(secret.toByteArray(Charsets.UTF_8))

    private fun randomHex(byteCount: Int): String {
        val bytes = ByteArray(byteCount)
        secureRandom.nextBytes(bytes)
        return bytes.joinToString(separator = "") { value -> "%02x".format(value.toInt() and 0xFF) }
    }

    companion object {
        /** A request is good for this long; the browser's page then asks for a fresh QR code. */
        const val TTL_MS = 120_000L

        /** One host can ask for a request at most this often. */
        const val MIN_INTERVAL_MS = 2_000L
        const val MAX_PENDING = 8
        const val ID_BYTES = 16
        private const val SECRET_BYTES = 16
        private const val CODE_SPACE = 10_000
        private val secureRandom = SecureRandom()
    }
}
