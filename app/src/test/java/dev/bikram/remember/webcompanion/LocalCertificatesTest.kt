package dev.bikram.remember.webcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.security.cert.X509Certificate
import java.util.Base64
import java.util.Calendar
import java.util.TimeZone

class LocalCertificatesTest {
    private val authorityKey = SoftwareCaKey.generate()
    private val serverKeys = LocalCertificates.generateKeyPair()
    private val now = 1_800_000_000_000L
    private val day = 24 * 60 * 60 * 1000L

    private fun ip(literal: String) = InetAddress.getByName(literal)

    private fun authority(at: Long = now) = LocalCertificates.createAuthority(authorityKey, at)

    private fun server(
        authority: X509Certificate = authority(),
        addresses: List<InetAddress> = listOf(ip("192.168.1.20"), ip("127.0.0.1")),
        dnsNames: List<String> = listOf("localhost"),
        signedBy: CaKey = authorityKey,
        at: Long = now,
    ) = LocalCertificates.createServerCertificate(signedBy, authority, serverKeys.public, addresses, dnsNames, at)

    private fun validates(
        server: X509Certificate,
        authority: X509Certificate,
        at: Long = now,
    ) = acceptedBy(authority, server, at)

    // -- the authority ----------------------------------------------------------------------

    @Test
    fun `the authority is a self-signed X509 certificate for its key`() {
        val cert = authority()

        cert.verify(authorityKey.publicKey) // signed by its own key: throws if the signature or encoding is wrong
        assertEquals(3, cert.version)
        assertEquals(cert.subjectX500Principal, cert.issuerX500Principal)
        assertTrue(cert.subjectX500Principal.name, cert.subjectX500Principal.name.matches(Regex("CN=Remember Device Pairing CA [0-9A-F]{6}")))
        assertEquals("1.2.840.10045.4.3.2", cert.sigAlgOID) // ecdsa-with-SHA256
        assertEquals(authorityKey.publicKey, cert.publicKey)
        assertEquals(1, cert.serialNumber.signum())
    }

    @Test
    fun `the authority may sign end certificates and nothing else`() {
        val cert = authority()

        assertEquals(0, cert.basicConstraints) // a CA, with room for no other CA below it
        assertTrue(cert.criticalExtensionOIDs.contains("2.5.29.19"))
        val usage = cert.keyUsage
        assertNotNull(usage)
        assertTrue("keyCertSign", usage[5])
        assertEquals(1, usage.count { it })
    }

    @Test
    fun `the authority is boxed in by a critical name constraint`() {
        val cert = authority()

        assertTrue(cert.criticalExtensionOIDs.contains("2.5.29.30"))
    }

    @Test
    fun `authorities of two phones have different names in a computer's list`() {
        val other = LocalCertificates.createAuthority(SoftwareCaKey.generate(), now)

        assertTrue(authority().subjectX500Principal != other.subjectX500Principal)
    }

    @Test
    fun `the authority is valid from a day ago for twenty years`() {
        val cert = authority()

        assertEquals(now - day, cert.notBefore.time / 1000 * 1000)
        assertEquals(now + 7300 * day, cert.notAfter.time / 1000 * 1000)
    }

    // -- the server certificate -------------------------------------------------------------

    @Test
    fun `the server certificate is signed by the authority, not by itself`() {
        val authority = authority()
        val cert = server(authority)

        cert.verify(authority.publicKey)
        assertEquals(authority.subjectX500Principal, cert.issuerX500Principal)
        assertEquals("CN=Remember Device Pairing", cert.subjectX500Principal.name)
        assertTrue(cert.subjectX500Principal != cert.issuerX500Principal)
        assertEquals(serverKeys.public, cert.publicKey)
        // Its own key is not the one that signed it.
        assertTrue(runCatching { cert.verify(cert.publicKey) }.isFailure)
    }

    @Test
    fun `the server certificate can only identify a server`() {
        val cert = server()

        assertEquals(-1, cert.basicConstraints) // not a CA
        assertTrue(cert.criticalExtensionOIDs.contains("2.5.29.19"))
        val usage = cert.keyUsage
        assertNotNull(usage)
        assertTrue("digitalSignature", usage[0])
        assertEquals(1, usage.count { it })
        assertEquals(listOf("1.3.6.1.5.5.7.3.1"), cert.extendedKeyUsage)
    }

    @Test
    fun `it names the phone's addresses and localhost, and nothing else`() {
        val cert = server(addresses = listOf(ip("192.168.1.20"), ip("10.0.0.7"), ip("fd7a:115c:a1e0::1"), ip("::1")))

        val names = cert.subjectAlternativeNames.map { entry -> entry[0] as Int to entry[1] as String }
        assertEquals(setOf(2 to "localhost"), names.filter { it.first == 2 }.toSet())
        assertEquals(setOf(ip("192.168.1.20"), ip("10.0.0.7"), ip("fd7a:115c:a1e0::1"), ip("::1")), LocalCertificates.addressesOf(cert).toSet())
        assertEquals(5, names.size)
    }

    @Test
    fun `the server certificate points back at the authority's key`() {
        val authority = authority()
        val cert = server(authority)

        // SKI is OCTET STRING(OCTET STRING(id)), AKI is OCTET STRING(SEQUENCE([0] id)); either way the id is the last 20 bytes.
        val authorityId = authority.getExtensionValue("2.5.29.14").takeLast(20)
        val pointedAt = cert.getExtensionValue("2.5.29.35").takeLast(20)
        assertEquals(authorityId, pointedAt)
        assertTrue(cert.getExtensionValue("2.5.29.14") != null)
    }

    @Test
    fun `it is valid from a day ago for a year, and never past its authority`() {
        val authority = authority()
        val cert = server(authority)

        assertEquals(now - day, cert.notBefore.time / 1000 * 1000)
        assertEquals(now + 365 * day, cert.notAfter.time / 1000 * 1000)

        val late = server(authority, at = now + 7200 * day) // a year would run past the authority's twenty
        assertEquals(authority.notAfter.time, late.notAfter.time)
    }

    // -- what the authority can and can't vouch for -----------------------------------------

    // The JDK can't enforce a root's own name constraint, so these read the constraint back out of the certificate and
    // check what it says; real verifiers are exercised against the running server (see the notes on the HTTPS work).

    @Test
    fun `the name constraint allows the private ranges and localhost`() {
        val authority = authority()
        val inside =
            (
                "10.0.0.1 10.255.255.254 172.16.0.1 172.31.255.254 192.168.0.1 192.168.255.254 100.64.0.1 100.127.255.254 " +
                    "127.0.0.1 127.255.255.254 fc00::1 fd7a:115c:a1e0::1 fdff::1 ::1"
            ).split(" ")
        inside.forEach { address -> assertTrue("$address should be allowed", permitsAddress(authority, ip(address))) }
        assertTrue(permitsDnsName(authority, "localhost"))
        assertTrue("a subdomain of localhost is still localhost", permitsDnsName(authority, "remember.localhost"))
    }

    @Test
    fun `the name constraint allows nothing outside the private ranges`() {
        val authority = authority()
        val outside =
            (
                "8.8.8.8 1.1.1.1 11.0.0.1 9.255.255.255 172.15.255.255 172.32.0.1 192.167.255.255 192.169.0.1 " +
                    "100.63.255.255 100.128.0.1 126.255.255.255 128.0.0.1 169.254.1.1 2001:db8::1 2606:4700::1111 fe80::1 fbff::1 fe00::1 ::2"
            ).split(" ")
        outside.forEach { address -> assertFalse("$address should be refused", permitsAddress(authority, ip(address))) }
        listOf("example.com", "google.com", "notlocalhost", "localhost.example.com", "evil.example", "").forEach { name ->
            assertFalse("$name should be refused", permitsDnsName(authority, name))
        }
    }

    @Test
    fun `the app reads the constraint the same way the test does`() {
        val authority = authority()
        val everything =
            (
                "10.0.0.1 10.255.255.254 172.16.0.1 172.31.255.254 172.15.255.255 172.32.0.1 192.168.0.1 192.169.0.1 100.64.0.1 100.128.0.1 " +
                    "127.0.0.1 126.255.255.255 8.8.8.8 169.254.1.1 fc00::1 fdff::1 fe00::1 fec0::1 fe80::1 ::1 ::2 2001:db8::1"
            ).split(" ")
        everything.forEach { address ->
            assertEquals(address, permitsAddress(authority, ip(address)), LocalCertificates.permits(authority, ip(address)))
        }
        assertFalse("site-local IPv6 is not in the allowed ranges", LocalCertificates.permits(authority, ip("fec0::5054:ff:fe12:3456")))
    }

    @Test
    fun `the name constraint lists exactly the intended subtrees`() {
        val subtrees = permittedSubtrees(authority())

        // Seven address ranges (an address and its mask each) and the one name.
        assertEquals(8, subtrees.size)
        assertEquals(listOf(8, 8, 8, 8, 8, 32, 32), subtrees.filter { it.first == 7 }.map { it.second.size })
        assertEquals(listOf("localhost"), subtrees.filter { it.first == 2 }.map { String(it.second, Charsets.US_ASCII) })
    }

    @Test
    fun `a certificate signed by some other authority is not accepted`() {
        val authority = authority()
        val other = SoftwareCaKey.generate()
        val forged = LocalCertificates.createServerCertificate(other, authority, serverKeys.public, listOf(ip("192.168.1.20")), listOf("localhost"), now)

        assertFalse(validates(forged, authority))
    }

    @Test
    fun `it is no longer accepted once it has expired`() {
        val authority = authority()
        val cert = server(authority)

        assertTrue(validates(cert, authority, at = now + 300 * day))
        assertFalse(validates(cert, authority, at = now + 400 * day))
    }

    // -- encoding ---------------------------------------------------------------------------

    @Test
    fun `dates after 2049 are encoded so every parser still reads them`() {
        val calendar = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        calendar.clear()
        calendar.set(2060, Calendar.MARCH, 1)
        val cert = authority(at = calendar.timeInMillis)

        cert.verify(authorityKey.publicKey)
        assertTrue(cert.notAfter.time > calendar.timeInMillis)
        assertEquals(2080, Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { time = cert.notAfter }.get(Calendar.YEAR))
    }

    @Test
    fun `long address lists survive the multi-byte DER lengths`() {
        // 12 IPv6 entries make the SAN extension longer than 255 bytes, which needs the two-byte length form.
        val many = (1..12).map { index -> ip("fd00::$index") }
        val authority = authority()
        val cert = server(authority, addresses = many)

        cert.verify(authority.publicKey)
        assertEquals(many.toSet(), LocalCertificates.addressesOf(cert).toSet())
        assertTrue(validates(cert, authority))
    }

    @Test
    fun `fingerprint and PEM are in the forms people paste and import`() {
        val cert = authority()

        val fingerprint = LocalCertificates.fingerprint(cert)
        assertTrue(fingerprint, fingerprint.matches(Regex("([0-9A-F]{2}:){31}[0-9A-F]{2}")))

        val pem = LocalCertificates.toPem(cert)
        assertTrue(pem.startsWith("-----BEGIN CERTIFICATE-----\n"))
        assertTrue(pem.endsWith("-----END CERTIFICATE-----\n"))
        assertTrue(pem.lines().all { it.length <= 64 || it.startsWith("-----") })
        val body =
            pem
                .lines()
                .filter { !it.startsWith("-----") && it.isNotBlank() }
                .joinToString("")
        val parsed = LocalCertificates.parse(Base64.getDecoder().decode(body))
        assertEquals(fingerprint, LocalCertificates.fingerprint(parsed))
    }
}
