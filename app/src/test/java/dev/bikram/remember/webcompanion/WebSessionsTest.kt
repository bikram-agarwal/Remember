package dev.bikram.remember.webcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebSessionsTest {
    private val day = 24 * 60 * 60 * 1000L

    @Test
    fun `a token finds its own session by hash and nothing else`() {
        val a = WebSessions.create("token-a", "A", now = 1_000L)
        val b = WebSessions.create("token-b", "B", now = 1_000L)

        assertEquals(a, WebSessions.find(listOf(a, b), "token-a", now = 2_000L))
        assertEquals(b, WebSessions.find(listOf(a, b), "token-b", now = 2_000L))
        assertNull(WebSessions.find(listOf(a, b), "token-c", now = 2_000L))
        assertNull(WebSessions.find(listOf(a, b), "", now = 2_000L))
        assertNull(WebSessions.find(listOf(a, b), null, now = 2_000L))
        // Only a hash is stored, never the token itself.
        assertNotEquals("token-a", a.tokenHash)
        assertEquals(64, a.tokenHash.length)
    }

    @Test
    fun `a session expires after a month without use`() {
        val session = WebSessions.create("t", "A", now = 0L)

        assertEquals(session, WebSessions.find(listOf(session), "t", now = 30 * day))
        assertNull(WebSessions.find(listOf(session), "t", now = 30 * day + 1))
    }

    @Test
    fun `pairing drops expired browsers and keeps the most recently used when over the limit`() {
        val old = WebSessions.create("old", "Old", now = 0L)
        val now = 40 * day
        val crowd = (1..WebSessions.MAX_SESSIONS).map { index -> WebSessions.create("t$index", "B$index", now = now - index) }

        val result = WebSessions.paired(listOf(old) + crowd, WebSessions.create("new", "New", now), now)

        assertEquals(WebSessions.MAX_SESSIONS, result.size)
        assertEquals("New", result.first().label)
        assertTrue(result.none { it.label == "Old" })
        // The least recently used of the crowd is the one that made room.
        assertTrue(result.none { it.label == "B${WebSessions.MAX_SESSIONS}" })
    }

    @Test
    fun `touching moves a browser to the front and revoking removes only it`() {
        val a = WebSessions.create("a", "A", now = 1_000L)
        val b = WebSessions.create("b", "B", now = 2_000L)

        val touched = WebSessions.touched(listOf(b, a), a.id, now = 9_000L)
        assertEquals(listOf("A", "B"), touched.map { it.label })
        assertEquals(9_000L, touched.first().lastSeenAt)

        assertEquals(listOf("B"), WebSessions.revoked(touched, a.id).map { it.label })
    }

    @Test
    fun `stored sessions survive a round trip and a damaged value means nobody is paired`() {
        val sessions = listOf(WebSessions.create("a", "Edge on Windows", now = 5L))

        assertEquals(sessions, WebSessions.decode(WebSessions.encode(sessions)))
        assertTrue(WebSessions.decode(null).isEmpty())
        assertTrue(WebSessions.decode("").isEmpty())
        assertTrue(WebSessions.decode("{not json").isEmpty())
    }

    @Test
    fun `browsers are named from their user agent`() {
        val edge = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36 Edg/120.0.0.0"
        val chromeMac = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
        val safariPhone = "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Mobile/15E148 Safari/604.1"
        val firefoxLinux = "Mozilla/5.0 (X11; Linux x86_64; rv:128.0) Gecko/20100101 Firefox/128.0"
        val chromeAndroid = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"

        assertEquals("Edge on Windows", WebSessions.describeBrowser(edge))
        assertEquals("Chrome on macOS", WebSessions.describeBrowser(chromeMac))
        assertEquals("Safari on iOS", WebSessions.describeBrowser(safariPhone))
        assertEquals("Firefox on Linux", WebSessions.describeBrowser(firefoxLinux))
        assertEquals("Chrome on Android", WebSessions.describeBrowser(chromeAndroid))
        assertEquals("Unknown browser", WebSessions.describeBrowser(null))
        assertEquals("Unknown browser", WebSessions.describeBrowser("curl/8.0"))
    }

    @Test
    fun `signed media links cover one path, expire, and are stable within the hour`() {
        var now = 1_000_000L
        val signer = MediaUrlSigner(key = ByteArray(32) { it.toByte() }, clock = { now })

        val link = signer.sign("/api/media/hero/1")
        val (path, query) = link.split('?')
        val params = query.split('&').associate { it.substringBefore('=') to it.substringAfter('=') }

        assertTrue(signer.isValid(path, params["exp"], params["sig"]))
        assertFalse(signer.isValid("/api/media/hero/2", params["exp"], params["sig"]))
        assertFalse(signer.isValid(path, params["exp"], "tampered"))
        assertFalse(signer.isValid(path, "1", params["sig"]))
        assertFalse(signer.isValid(path, null, null))
        // A different key (another server run) can't have signed it.
        assertFalse(MediaUrlSigner(key = ByteArray(32) { 7 }, clock = { now }).isValid(path, params["exp"], params["sig"]))

        now += 30 * 60 * 1000L
        assertEquals(link, signer.sign("/api/media/hero/1"))
        now += 3 * 60 * 60 * 1000L
        assertFalse(signer.isValid(path, params["exp"], params["sig"]))
    }

    @Test
    fun `a ticket works once, for the session it was issued to`() {
        var now = 0L
        val tickets = WebSocketTickets { now }

        val ticket = tickets.issue("session-1")
        assertEquals("session-1", tickets.redeem(ticket))
        assertNull(tickets.redeem(ticket))
        assertNull(tickets.redeem("never-issued"))
        assertNull(tickets.redeem(null))

        val late = tickets.issue("session-2")
        now += WebSocketTickets.TTL_MS + 1
        assertNull(tickets.redeem(late))
    }
}
