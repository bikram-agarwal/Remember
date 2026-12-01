package dev.bikram.remember.webcompanion

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

class LocalNetworkAddressTest {
    private fun allowed(literal: String) = isLocalNetworkAddress(InetAddress.getByName(literal))

    @Test
    fun `home and office networks are allowed`() {
        listOf("192.168.1.20", "192.168.0.1", "10.0.0.5", "10.255.255.254", "172.16.0.9", "172.31.255.1", "169.254.10.10").forEach { literal ->
            assertTrue(literal, allowed(literal))
        }
    }

    @Test
    fun `loopback and Tailscale ranges are allowed`() {
        // Loopback is what a USB `adb reverse` tunnel looks like; 100.64/10 and fd7a:... are Tailscale's.
        listOf("127.0.0.1", "::1", "100.64.0.1", "100.101.102.103", "100.127.255.254", "fd7a:115c:a1e0::1", "fe80::1", "fc00::1").forEach { literal ->
            assertTrue(literal, allowed(literal))
        }
    }

    @Test
    fun `public addresses are refused`() {
        listOf("8.8.8.8", "1.1.1.1", "203.0.113.7", "172.15.0.1", "172.32.0.1", "100.63.255.255", "100.128.0.1", "192.169.1.1", "11.0.0.1", "2001:4860:4860::8888", "2606:4700::1111").forEach { literal ->
            assertFalse(literal, allowed(literal))
        }
        assertFalse(isLocalNetworkAddress(null))
    }
}
