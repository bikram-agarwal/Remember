package dev.bikram.remember.webcompanion

import java.security.KeyPair
import java.security.PublicKey

/**
 * Stands in for the Android Keystore in JVM tests (which have none): holds the key in memory, can lose it, and can
 * refuse to make one, the two ways a phone's key store lets the app down.
 */
internal class FakeCaKeyStore : CaKeyStore {
    private var key: FakeKey? = null

    /** While true, [create] fails as it does on a phone whose key store is broken. */
    var failToCreate = false

    /** How many keys have been made. */
    var created = 0
        private set

    /** The key store forgetting the key (data cleared, a vendor bug), while the saved certificate file is still there. */
    fun lose() {
        key = null
    }

    override fun load(): CaKey? = key

    override fun create(): CaKey {
        check(!failToCreate) { "this phone's key store can't make a key" }
        created++
        return FakeKey(LocalCertificates.generateKeyPair()).also { made -> key = made }
    }

    private class FakeKey(
        private val pair: KeyPair,
    ) : CaKey {
        override val publicKey: PublicKey get() = pair.public
        override val inSecureStorage: Boolean = true

        override fun sign(data: ByteArray): ByteArray = signWith(pair.private, data)
    }
}
