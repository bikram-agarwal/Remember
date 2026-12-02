package dev.bikram.remember.webcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PairingRequestsTest {
    private var now = 1_000_000L
    private val requests = PairingRequests { now }

    private fun ask(address: String = "192.168.1.20"): PairingStart.Created {
        val started = requests.start("Edge on Windows", address)
        return started as PairingStart.Created
    }

    @Test
    fun `a request waits, then is handed out exactly once after approval`() {
        val asked = ask()
        assertEquals(PairingPoll.Pending, requests.poll(asked.id, asked.secret))

        assertTrue(requests.approve(asked.id))
        assertEquals(PairingPoll.Approved("Edge on Windows"), requests.poll(asked.id, asked.secret))
        assertEquals(PairingPoll.Expired, requests.poll(asked.id, asked.secret))
    }

    @Test
    fun `a declined request is reported once`() {
        val asked = ask()
        requests.decline(asked.id)

        assertEquals(PairingPoll.Declined, requests.poll(asked.id, asked.secret))
        assertEquals(PairingPoll.Expired, requests.poll(asked.id, asked.secret))
    }

    @Test
    fun `only the browser that holds the secret can poll`() {
        val asked = ask()
        requests.approve(asked.id)

        assertEquals(PairingPoll.Expired, requests.poll(asked.id, "nope"))
        assertEquals(PairingPoll.Expired, requests.poll("0".repeat(32), asked.secret))
        // The wrong guesses didn't use the approval up.
        assertEquals(PairingPoll.Approved("Edge on Windows"), requests.poll(asked.id, asked.secret))
    }

    @Test
    fun `a request times out for the browser and for the owner`() {
        val asked = ask()
        now += PairingRequests.TTL_MS + 1

        assertEquals(PairingPoll.Expired, requests.poll(asked.id, asked.secret))
        assertFalse(requests.approve(asked.id))
        assertEquals(PairingPrompt.Expired, requests.prompt.value)
    }

    @Test
    fun `opening a link shows who is asking, and a stale link says so`() {
        val asked = ask(address = "10.0.0.7")

        requests.open(asked.id)
        assertEquals(
            PairingPrompt.Ask(requestId = asked.id, browser = "Edge on Windows", address = "10.0.0.7", code = asked.code),
            requests.prompt.value,
        )
        requests.dismissPrompt()
        assertNull(requests.prompt.value)

        requests.open("f".repeat(32))
        assertEquals(PairingPrompt.Expired, requests.prompt.value)
    }

    @Test
    fun `an answered request can't be answered again`() {
        val asked = ask()
        assertTrue(requests.approve(asked.id))

        assertFalse(requests.approve(asked.id))
        requests.open(asked.id)
        assertEquals(PairingPrompt.Expired, requests.prompt.value)
    }

    @Test
    fun `a host has one request at a time and can't ask in quick succession`() {
        val first = ask()
        assertEquals(PairingStart.TooSoon(2), requests.start("Edge on Windows", "192.168.1.20"))

        now += PairingRequests.MIN_INTERVAL_MS
        val second = ask()
        assertEquals(PairingPoll.Expired, requests.poll(first.id, first.secret))
        assertEquals(PairingPoll.Pending, requests.poll(second.id, second.secret))
    }

    @Test
    fun `the store never holds more than its limit, dropping the oldest`() {
        val all =
            (1..PairingRequests.MAX_PENDING + 2).map { number ->
                now += 1
                ask(address = "192.168.1.$number")
            }

        assertEquals(PairingPoll.Expired, requests.poll(all[0].id, all[0].secret))
        assertEquals(PairingPoll.Expired, requests.poll(all[1].id, all[1].secret))
        assertEquals(PairingPoll.Pending, requests.poll(all[2].id, all[2].secret))
        assertEquals(PairingPoll.Pending, requests.poll(all.last().id, all.last().secret))
    }

    @Test
    fun `switching device pairing off clears everything waiting`() {
        val asked = ask()
        requests.open(asked.id)

        requests.clear()

        assertNull(requests.prompt.value)
        assertEquals(PairingPoll.Expired, requests.poll(asked.id, asked.secret))
        // And a host that asked just before can ask again straight away.
        assertTrue(requests.start("Edge on Windows", "192.168.1.20") is PairingStart.Created)
    }

    @Test
    fun `ids and secrets are long, random and different every time`() {
        val a = ask(address = "192.168.1.1")
        now += 1
        val b = ask(address = "192.168.1.2")

        assertTrue(a.id.matches(Regex("[0-9a-f]{32}")))
        assertTrue(a.secret.matches(Regex("[0-9a-f]{32}")))
        assertTrue(a.id != b.id && a.secret != b.secret)
        assertTrue(a.id != a.secret)
    }

    @Test
    fun `the link round-trips and nothing else is accepted`() {
        val id = "0123456789abcdef0123456789abcdef"

        assertEquals("remember://pair?id=$id", PairingLink.build(id))
        assertEquals(id, PairingLink.parse(PairingLink.build(id)))
        assertEquals(id, PairingLink.parse("  REMEMBER://PAIR?id=$id  "))
        assertEquals(id, PairingLink.parse("remember://pair?x=1&id=$id"))

        assertNull(PairingLink.parse(null))
        assertNull(PairingLink.parse(""))
        assertNull(PairingLink.parse("remember://pair"))
        assertNull(PairingLink.parse("remember://pair?id="))
        assertNull(PairingLink.parse("remember://pair?id=short"))
        assertNull(PairingLink.parse("remember://pair?id=${id.uppercase()}"))
        assertNull(PairingLink.parse("remember://pair?id=${id}00"))
        assertNull(PairingLink.parse("remember://note?id=$id"))
        assertNull(PairingLink.parse("https://pair?id=$id"))
        assertNull(PairingLink.parse("remember://pair?id=$id%00"))
    }
}
