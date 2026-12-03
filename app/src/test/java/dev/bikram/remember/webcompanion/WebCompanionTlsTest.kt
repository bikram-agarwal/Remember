package dev.bikram.remember.webcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.InetAddress
import java.security.cert.X509Certificate
import java.util.Base64

class WebCompanionTlsTest {
    @get:Rule val temp = TemporaryFolder()

    private val day = 24 * 60 * 60 * 1000L
    private var now = 1_800_000_000_000L
    private var phone = listOf(ip("192.168.1.20"))
    private val keys = FakeCaKeyStore()

    private fun ip(literal: String) = InetAddress.getByName(literal)

    private fun store(
        directory: File = File(temp.root, "tls"),
        keyStore: FakeCaKeyStore = keys,
    ) = WebCompanionTls(directory, { now }, { phone }, keyStore)

    private fun savedText() = File(File(temp.root, "tls"), "identity.json").readText()

    /** Whether a computer that trusts only [authority] would accept [identity]'s server certificate today. */
    private fun accepted(
        identity: TlsIdentity,
        authority: X509Certificate,
    ) = acceptedBy(authority, identity.certificate, now)

    @Test
    fun `nothing is created until it is needed`() {
        val store = store()

        assertNull(store.load())
        assertNull(store.certificatePem())
        assertFalse(File(temp.root, "tls").exists())
        assertEquals(0, keys.created)
    }

    @Test
    fun `the first certificate names the phone's address, loopback and localhost`() {
        val identity = store().prepare()

        assertTrue(identity.covers(ip("192.168.1.20")))
        assertTrue(identity.covers(ip("127.0.0.1")))
        assertTrue(identity.covers(ip("::1")))
        assertNotNull(identity.certificate.subjectAlternativeNames.firstOrNull { it[0] == 2 && it[1] == "localhost" })
        identity.authority.verify(identity.authorityKey.publicKey)
        identity.certificate.verify(identity.authority.publicKey)
        assertTrue(accepted(identity, identity.authority))
    }

    @Test
    fun `the same certificate is kept while its addresses still cover the connection`() {
        val store = store()
        val first = store.prepare()

        // Another network name or a later start: nothing changed, so neither does either fingerprint.
        now += 100 * day
        assertEquals(first.certificateFingerprint, store.ensure(listOf(ip("192.168.1.20"))).certificateFingerprint)
        assertEquals(first.certificateFingerprint, store.ensure(listOf(ip("127.0.0.1"))).certificateFingerprint)
        assertEquals(first.certificateFingerprint, store.prepare().certificateFingerprint)
        assertEquals(1, keys.created)
    }

    @Test
    fun `it survives the app restarting with the same fingerprints`() {
        val first = store().prepare()

        val second = store() // a fresh object reading the same folder and key store, as after the process dies
        assertEquals(first.authorityFingerprint, second.load()?.fingerprint)
        val reloaded = second.prepare()
        assertEquals(first.authorityFingerprint, reloaded.authorityFingerprint)
        assertEquals(first.certificateFingerprint, reloaded.certificateFingerprint)
        assertEquals(1, keys.created)
    }

    @Test
    fun `a new address gets a new server certificate under the same authority`() {
        val store = store()
        val first = store.prepare()

        phone = listOf(ip("10.4.5.6"))
        val second = store.ensure(listOf(ip("10.4.5.6")))

        assertNotEquals(first.certificateFingerprint, second.certificateFingerprint)
        assertTrue(second.covers(ip("10.4.5.6")))
        assertEquals(first.keyPair.public, second.keyPair.public) // the server key is kept; only the certificate is reissued
        assertEquals(first.authorityFingerprint, second.authorityFingerprint) // and so is the authority
        assertEquals(second.authorityFingerprint, store.info.value?.fingerprint)
        assertEquals(1, keys.created)
    }

    @Test
    fun `a computer that trusted the exported file keeps accepting the phone after its address changes`() {
        val store = store()
        val first = store.prepare()
        val exported = LocalCertificates.parse(Base64.getDecoder().decode(pemBody(store.certificatePem()!!)))
        assertTrue(accepted(first, exported))

        // The router hands out a new address, twice, with a restart in between.
        phone = listOf(ip("10.4.5.6"))
        val second = store.ensure(listOf(ip("10.4.5.6")))
        phone = listOf(ip("172.20.1.9"))
        val third = store().ensure(listOf(ip("172.20.1.9")))

        assertTrue(second.covers(ip("10.4.5.6")))
        assertTrue(third.covers(ip("172.20.1.9")))
        assertTrue("the file exported at the start still vouches for the new address", accepted(second, exported))
        assertTrue("and for the one after that", accepted(third, exported))
    }

    @Test
    fun `an address the phone no longer has is dropped from the next certificate`() {
        val store = store()
        store.prepare()

        phone = listOf(ip("172.16.9.9"))
        val reissued = store.ensure(listOf(ip("172.16.9.9")))

        assertFalse(reissued.covers(ip("192.168.1.20")))
        assertTrue(reissued.covers(ip("172.16.9.9")))
    }

    // A name outside the authority's constraint makes a browser refuse the whole certificate with no way past it
    // (Edge: ERR_CERT_INVALID), so the certificate must only ever name addresses the authority may vouch for.

    @Test
    fun `addresses the authority can't vouch for are left out of the certificate`() {
        // What an Android emulator really has: an old site-local IPv6 address next to the ordinary ones.
        phone = listOf(ip("10.0.2.15"), ip("fec0::5054:ff:fe12:3456"), ip("fec0::1"), ip("2001:db8::1"), ip("8.8.8.8"), ip("fd7a:115c:a1e0::1"))
        val identity = store().prepare()

        assertTrue(identity.covers(ip("10.0.2.15")))
        assertTrue(identity.covers(ip("fd7a:115c:a1e0::1")))
        assertFalse(identity.covers(ip("fec0::1")))
        assertFalse(identity.covers(ip("fec0::5054:ff:fe12:3456")))
        assertFalse(identity.covers(ip("2001:db8::1")))
        assertFalse(identity.covers(ip("8.8.8.8")))
        assertTrue(identity.addresses.all { address -> permitsAddress(identity.authority, address) })
    }

    @Test
    fun `asking for an address nobody can vouch for doesn't make a new certificate every time`() {
        val store = store()
        val first = store.prepare()

        val again = store.ensure(listOf(ip("fec0::1")))
        val andAgain = store.ensure(listOf(ip("fec0::1"), ip("8.8.8.8")))

        assertEquals(first.certificateFingerprint, again.certificateFingerprint)
        assertEquals(first.certificateFingerprint, andAgain.certificateFingerprint)
    }

    @Test
    fun `a saved certificate that names something its authority can't vouch for is replaced under the same authority`() {
        val directory = File(temp.root, "tls")
        val first = store(directory).prepare()
        // The state a phone was left in by the version that listed site-local addresses.
        val flawed = LocalCertificates.createServerCertificate(first.authorityKey, first.authority, first.keyPair.public, listOf(ip("127.0.0.1"), ip("192.168.1.20"), ip("fec0::1")), listOf("localhost"), now)
        val file = File(directory, "identity.json")
        val certificateField = Regex("\"certificate\":\"[^\"]+\"")
        file.writeText(file.readText().replace(certificateField, "\"certificate\":\"${Base64.getEncoder().encodeToString(flawed.encoded)}\""))

        val repaired = store(directory).prepare()

        assertNotEquals(LocalCertificates.fingerprint(flawed), repaired.certificateFingerprint)
        assertEquals(first.authorityFingerprint, repaired.authorityFingerprint) // what was imported on a computer still works
        assertTrue(repaired.addresses.all { address -> permitsAddress(repaired.authority, address) })
        assertFalse(repaired.covers(ip("fec0::1")))
        assertTrue(repaired.covers(ip("192.168.1.20")))
        assertEquals(1, keys.created)
    }

    @Test
    fun `a server certificate close to expiry is replaced under the same authority`() {
        val store = store()
        val first = store.prepare()

        now += 365 * day - 10 * day
        val renewed = store.prepare()

        assertNotEquals(first.certificateFingerprint, renewed.certificateFingerprint)
        assertTrue(renewed.certificate.notAfter.time > first.certificate.notAfter.time)
        assertEquals(first.authorityFingerprint, renewed.authorityFingerprint)
        assertEquals(1, keys.created)
    }

    @Test
    fun `an authority close to expiry is replaced, and only then`() {
        val store = store()
        val first = store.prepare()

        now += 7300 * day - 100 * day
        val stillThere = store.prepare() // the server certificate renews, the authority has 100 days left
        assertEquals(first.authorityFingerprint, stillThere.authorityFingerprint)
        assertTrue(stillThere.certificate.notAfter.time <= stillThere.authority.notAfter.time)

        now += 80 * day // 20 days left
        val replaced = store.prepare()
        assertNotEquals(first.authorityFingerprint, replaced.authorityFingerprint)
        assertEquals(2, keys.created)
        assertTrue(accepted(replaced, replaced.authority))
    }

    @Test
    fun `a damaged or mismatched saved file is replaced instead of crashing`() {
        val directory = File(temp.root, "tls")
        val first = store(directory).prepare()
        val file = File(directory, "identity.json")

        file.writeText("{ not json")
        val afterDamage = store(directory).prepare()
        assertNotEquals(first.authorityFingerprint, afterDamage.authorityFingerprint)

        // A certificate with somebody else's key in the file must not be trusted either.
        val otherKeys = FakeCaKeyStore()
        val other = store(File(temp.root, "other"), otherKeys).prepare()
        val otherFile = File(File(temp.root, "other"), "identity.json").readText()
        val keyField = Regex("\"key\":\"[^\"]+\"")
        file.writeText(otherFile.replace(keyField, keyField.find(file.readText())!!.value))
        val afterMismatch = store(directory).prepare()
        assertNotEquals(other.authorityFingerprint, afterMismatch.authorityFingerprint)
        afterMismatch.certificate.verify(afterMismatch.authority.publicKey)
    }

    @Test
    fun `a file from before the authority existed is replaced`() {
        val directory = File(temp.root, "tls")
        directory.mkdirs()
        File(directory, "identity.json").writeText("""{"key":"AAAA","certificate":"AAAA"}""")

        val identity = store(directory).prepare()

        assertTrue(accepted(identity, identity.authority))
    }

    @Test
    fun `an authority made under an older name is replaced so the new name shows`() {
        val directory = File(temp.root, "tls")
        val first = store(directory).prepare()
        val older = LocalCertificates.createAuthority(first.authorityKey, now, commonName = "Remember web app CA")
        val file = File(directory, "identity.json")
        val field = Regex("\"authority\":\"[^\"]+\"")
        file.writeText(file.readText().replace(field, "\"authority\":\"${Base64.getEncoder().encodeToString(older.encoded)}\""))
        assertFalse(LocalCertificates.isCurrentAuthority(older))

        val replaced = store(directory).prepare()

        assertTrue(replaced.authority.subjectX500Principal.name, LocalCertificates.isCurrentAuthority(replaced.authority))
        assertNotEquals(first.authorityFingerprint, replaced.authorityFingerprint)
        assertEquals(2, keys.created)
        assertTrue(accepted(replaced, replaced.authority))
    }

    @Test
    fun `no more than a dozen addresses go into one certificate`() {
        phone = (1..30).map { index -> ip("10.0.0.$index") }
        val identity = store().prepare()

        assertTrue(identity.addresses.size <= 12)
    }

    @Test
    fun `the exported file is the authority, not the server certificate`() {
        val store = store()
        val identity = store.prepare()

        val pem = store.certificatePem()
        assertNotNull(pem)
        assertTrue(pem!!.startsWith("-----BEGIN CERTIFICATE-----"))
        val exported = LocalCertificates.parse(Base64.getDecoder().decode(pemBody(pem)))
        assertEquals(identity.authorityFingerprint, LocalCertificates.fingerprint(exported))
        assertEquals(0, exported.basicConstraints) // a CA, as an import into a trust store needs
    }

    // -- where the authority's key lives ------------------------------------------------------

    @Test
    fun `the authority's key stays in the key store and is never written to the file`() {
        val identity = store().prepare()

        assertTrue(identity.authorityKey.inSecureStorage)
        assertTrue(store().load()!!.authorityKeyInSecureStorage)
        assertFalse(savedText(), savedText().contains("\"authorityKey\":\""))
    }

    @Test
    fun `a key store that lost the authority's key means a new authority`() {
        val first = store().prepare()

        keys.lose() // the file is still there, the key it belongs to is not
        val second = store().prepare()

        assertNotEquals(first.authorityFingerprint, second.authorityFingerprint)
        assertEquals(2, keys.created)
        assertTrue(accepted(second, second.authority))
        // The new one is what is saved, so the next start keeps it.
        assertEquals(second.authorityFingerprint, store().prepare().authorityFingerprint)
        assertEquals(2, keys.created)
    }

    @Test
    fun `a phone whose key store can't make a key keeps the authority's key in the app instead, and says so`() {
        keys.failToCreate = true
        val store = store()
        val first = store.prepare()

        assertFalse(first.authorityKey.inSecureStorage)
        assertEquals(false, store.info.value?.authorityKeyInSecureStorage)
        assertEquals(0, keys.created)
        assertTrue(savedText(), savedText().contains("\"authorityKey\":\""))

        // It still works as an authority: it survives a restart, and keeps vouching for the phone's new addresses.
        val restarted = store()
        assertEquals(first.authorityFingerprint, restarted.load()?.fingerprint)
        phone = listOf(ip("10.4.5.6"))
        val second = restarted.ensure(listOf(ip("10.4.5.6")))
        assertEquals(first.authorityFingerprint, second.authorityFingerprint)
        assertTrue(accepted(second, first.authority))
    }

    private fun pemBody(pem: String) =
        pem
            .lines()
            .filter { !it.startsWith("-----") && it.isNotBlank() }
            .joinToString("")
}
