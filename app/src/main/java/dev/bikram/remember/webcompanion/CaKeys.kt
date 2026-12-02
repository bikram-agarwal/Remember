package dev.bikram.remember.webcompanion

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.PublicKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec

/**
 * The private key of the web app's certificate authority, which can sign but, when it lives in Android's key store, can
 * never be read back out. Everything that trusts the authority is exposed to this key, so it is the one secret that is
 * kept apart from the rest.
 */
internal interface CaKey {
    val publicKey: PublicKey

    /** True when the key is held by Android's key store and the app can only ask it to sign, never copy it. */
    val inSecureStorage: Boolean

    /** An ECDSA signature over [data] with SHA-256, in the DER form X.509 uses. */
    fun sign(data: ByteArray): ByteArray
}

/** Where the authority key lives. Android's key store in the app; a stand-in in the unit tests. */
internal interface CaKeyStore {
    /** The key kept from before, or null if there is none or it can't be used any more. */
    fun load(): CaKey?

    /** Makes a new key, replacing any old one. Throws when this phone's key store can't do it. */
    fun create(): CaKey
}

/** A key held in the app's own storage: the fallback when a phone's key store can't make or use one. */
internal class SoftwareCaKey(
    private val keyPair: KeyPair,
) : CaKey {
    override val publicKey: PublicKey get() = keyPair.public
    override val inSecureStorage: Boolean = false

    /** PKCS #8, to be saved with the certificate (a key store key has nothing to save). */
    fun encodedPrivateKey(): ByteArray = keyPair.private.encoded

    override fun sign(data: ByteArray): ByteArray = signWith(keyPair.private, data)

    companion object {
        fun generate(): SoftwareCaKey = SoftwareCaKey(LocalCertificates.generateKeyPair())
    }
}

internal fun signWith(
    key: PrivateKey,
    data: ByteArray,
): ByteArray {
    val signature = Signature.getInstance("SHA256withECDSA")
    signature.initSign(key)
    signature.update(data)
    return signature.sign()
}

/**
 * The authority key in the Android Keystore: generated inside it (secure hardware where the phone has it), usable only
 * by this app, for signing only, and never extractable. It is not part of any backup, like the certificate file that
 * goes with it.
 */
internal class AndroidKeystoreCaKeyStore : CaKeyStore {
    override fun load(): CaKey? =
        runCatching {
            val store = openStore()
            val privateKey = store.getKey(ALIAS, null) as? PrivateKey
            val publicKey = store.getCertificate(ALIAS)?.publicKey
            if (privateKey != null && publicKey != null) KeystoreCaKey(privateKey, publicKey) else null
        }.getOrNull()

    override fun create(): CaKey {
        val store = openStore()
        if (store.containsAlias(ALIAS)) store.deleteEntry(ALIAS)
        val generator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, PROVIDER)
        generator.initialize(
            KeyGenParameterSpec
                .Builder(ALIAS, KeyProperties.PURPOSE_SIGN)
                .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_SHA256)
                .build(),
        )
        val pair = generator.generateKeyPair()
        return KeystoreCaKey(pair.private, pair.public)
    }

    private fun openStore(): KeyStore = KeyStore.getInstance(PROVIDER).apply { load(null) }

    private class KeystoreCaKey(
        private val privateKey: PrivateKey,
        override val publicKey: PublicKey,
    ) : CaKey {
        override val inSecureStorage: Boolean = true

        override fun sign(data: ByteArray): ByteArray = signWith(privateKey, data)
    }

    private companion object {
        const val PROVIDER = "AndroidKeyStore"
        const val ALIAS = "remember_web_app_authority"
    }
}
