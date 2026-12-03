package dev.bikram.remember.webcompanion

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.net.InetAddress
import java.net.Socket
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.KeyFactory
import java.security.KeyPair
import java.security.Principal
import java.security.PrivateKey
import java.security.PublicKey
import java.security.Signature
import java.security.cert.X509Certificate
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.ssl.KeyManager
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.X509ExtendedKeyManager

/** What the server needs from "HTTPS on": a context to listen with, and a chance to react to each new connection. */
interface TlsServer {
    val sslContext: SSLContext

    /** Called for every new connection before its TLS handshake, with the address it came to. */
    fun beforeHandshake(localAddress: InetAddress?)
}

/**
 * The phone's certificate authority, and the server certificate it signed for the addresses the phone has right now.
 * The authority is what a computer is asked to trust; the server certificate is what the browser is shown.
 */
internal class TlsIdentity(
    /** The server certificate's key pair. */
    val keyPair: KeyPair,
    /** The certificate the server presents. */
    val certificate: X509Certificate,
    /** The authority's certificate: the one to trust, and the one that never changes. */
    val authority: X509Certificate,
    val authorityKey: CaKey,
) {
    /** The fingerprint to compare with the browser's, and to trust. Stays the same while the authority does. */
    val authorityFingerprint: String = LocalCertificates.fingerprint(authority)

    /** The server certificate's own fingerprint, which changes whenever the phone's addresses do. */
    val certificateFingerprint: String = LocalCertificates.fingerprint(certificate)
    val addresses: List<InetAddress> = LocalCertificates.addressesOf(certificate)

    fun covers(address: InetAddress): Boolean = address in addresses
}

/** What Settings shows about the certificate. */
data class TlsInfo(
    /** SHA-256 of the certificate authority, upper-case hex pairs separated by colons: what a browser shows under "Details". */
    val fingerprint: String,
    /** SHA-256 of the server certificate in use now: what a browser's warning page shows. It changes with the phone's addresses. */
    val certificateFingerprint: String,
    /** The addresses the server certificate is valid for right now. */
    val addresses: List<String>,
    /** When the authority runs out. */
    val validUntil: Long,
    /** False when this phone's key store couldn't hold the authority's key, so it is in the app's private storage. */
    val authorityKeyInSecureStorage: Boolean,
)

/**
 * The web app's HTTPS certificates: a certificate authority made once, with its key in Android's key store, and a
 * server certificate it signs. Kept on the phone outside every backup.
 *
 * A browser accepts a certificate for an IP address only if that exact address is in it. So the server certificate
 * lists every address the phone has on a local network, and is reissued, silently and under the same authority, only
 * when a connection arrives on one it doesn't list (the router handed out a new address, a hotspot was switched on...)
 * or it is about to expire. The authority, and so the one thing a person trusted, never changes with the address: the
 * exported file keeps working through every one of those.
 */
@Singleton
class WebCompanionTls internal constructor(
    private val directory: File,
    private val clock: () -> Long,
    private val localAddresses: () -> List<InetAddress>,
    private val authorityKeys: CaKeyStore,
) : TlsServer {
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) : this(File(context.noBackupFilesDir, DIRECTORY_NAME), System::currentTimeMillis, ::currentLocalNetworkAddresses, AndroidKeystoreCaKeyStore())

    private val lock = Any()

    @Volatile private var current: TlsIdentity? = null
    private var loaded = false
    private val mutableInfo = MutableStateFlow<TlsInfo?>(null)

    /** The certificate in use, or null before one has been made. Settings shows its fingerprint from this. */
    val info: StateFlow<TlsInfo?> = mutableInfo.asStateFlow()

    override val sslContext: SSLContext by lazy {
        SSLContext.getInstance("TLS").apply { init(arrayOf<KeyManager>(CurrentIdentityKeyManager()), null, null) }
    }

    /** Reads a saved certificate (so Settings can show it) without creating one. */
    fun load(): TlsInfo? =
        synchronized(lock) {
            identity()
            mutableInfo.value
        }

    /** Makes sure a certificate exists that covers every address the phone has now; call before serving. */
    internal fun prepare(): TlsIdentity = ensure(localAddresses())

    override fun beforeHandshake(localAddress: InetAddress?) {
        if (localAddress != null) ensure(listOf(localAddress))
    }

    /**
     * The server certificate for connections to [required]: the saved one if it names all of them and isn't about to
     * expire, otherwise a new one, signed by the same authority, naming those, every address the phone has now, and
     * `localhost`. A new authority is made only if there is none, it can't be used, it carries an older name, or it is
     * about to run out.
     */
    internal fun ensure(required: Collection<InetAddress>): TlsIdentity =
        synchronized(lock) {
            val now = clock()
            val saved = identity()
            if (saved != null && isCurrent(saved, required, now)) return@synchronized saved
            val named = (required + localAddresses() + LOOPBACK).distinct()
            val authority =
                saved?.takeIf { identity ->
                    identity.authority.notAfter.time - now > RENEW_BEFORE_MS && LocalCertificates.isCurrentAuthority(identity.authority)
                }
            val fresh =
                if (authority != null) {
                    issue(authority.authorityKey, authority.authority, authority.keyPair, named, now)
                } else {
                    val authorityKey = newAuthorityKey()
                    issue(authorityKey, LocalCertificates.createAuthority(authorityKey, now), LocalCertificates.generateKeyPair(), named, now)
                }
            save(fresh)
            adopt(fresh)
            fresh
        }

    /** The certificate authority as a `.crt` file's contents, for "Export certificate". Null before one exists. */
    fun certificatePem(): String? = synchronized(lock) { identity()?.let { saved -> LocalCertificates.toPem(saved.authority) } }

    /**
     * Whether [saved] can keep serving: it names every address in [required] that its authority can vouch for, names
     * nothing the authority can't (a certificate that does is refused outright, so it is replaced, not kept), and isn't
     * about to expire. An address the authority can't vouch for, such as an old site-local IPv6 one, can never be put in
     * a certificate, so asking for it must not make a new one every time.
     */
    private fun isCurrent(
        saved: TlsIdentity,
        required: Collection<InetAddress>,
        now: Long,
    ): Boolean =
        LocalCertificates.isCurrentAuthority(saved.authority) &&
            required.filter { address -> LocalCertificates.permits(saved.authority, address) }.all(saved::covers) &&
            saved.addresses.all { address -> LocalCertificates.permits(saved.authority, address) } &&
            saved.certificate.notAfter.time - now > RENEW_BEFORE_MS

    /** Signs a server certificate for those of [named] that [authority] may vouch for, at most [MAX_ADDRESSES] of them. */
    private fun issue(
        authorityKey: CaKey,
        authority: X509Certificate,
        keyPair: KeyPair,
        named: List<InetAddress>,
        now: Long,
    ): TlsIdentity {
        val vouchable = named.filter { address -> LocalCertificates.permits(authority, address) }.take(MAX_ADDRESSES)
        return TlsIdentity(
            keyPair = keyPair,
            certificate = LocalCertificates.createServerCertificate(authorityKey, authority, keyPair.public, vouchable, listOf("localhost"), now),
            authority = authority,
            authorityKey = authorityKey,
        )
    }

    /** In the key store if this phone's can make one; otherwise a key in the app's private storage, and Settings says so. */
    private fun newAuthorityKey(): CaKey = runCatching { authorityKeys.create() }.getOrElse { SoftwareCaKey.generate() }

    // -- storage ------------------------------------------------------------------------------

    private fun identity(): TlsIdentity? {
        if (!loaded) {
            loaded = true
            readSaved()?.let(::adopt)
        }
        return current
    }

    private fun adopt(identity: TlsIdentity) {
        current = identity
        mutableInfo.value =
            TlsInfo(
                fingerprint = identity.authorityFingerprint,
                certificateFingerprint = identity.certificateFingerprint,
                addresses = identity.addresses.mapNotNull { address -> address.hostAddress },
                validUntil = identity.authority.notAfter.time,
                authorityKeyInSecureStorage = identity.authorityKey.inSecureStorage,
            )
    }

    @Serializable
    private class Saved(
        /** The server certificate's private key (PKCS #8). */
        val key: String,
        val certificate: String,
        val authority: String,
        /** The authority's private key, only when it could not be kept in the key store. */
        val authorityKey: String? = null,
    )

    private fun readSaved(): TlsIdentity? =
        runCatching {
            val saved = JSON.decodeFromString<Saved>(File(directory, FILE_NAME).readText())
            val certificate = LocalCertificates.parse(Base64.getDecoder().decode(saved.certificate))
            val authority = LocalCertificates.parse(Base64.getDecoder().decode(saved.authority))
            val privateKey = privateKeyOf(saved.key)
            val authorityKey =
                if (saved.authorityKey != null) {
                    SoftwareCaKey(KeyPair(authority.publicKey, privateKeyOf(saved.authorityKey)))
                } else {
                    checkNotNull(authorityKeys.load()) { "the authority's key is no longer in the key store" }
                }
            check(keyMatches(certificate.publicKey) { data -> signWith(privateKey, data) }) { "saved key does not belong to saved certificate" }
            check(keyMatches(authority.publicKey, authorityKey::sign)) { "authority key does not belong to the authority certificate" }
            certificate.verify(authority.publicKey) // the server certificate really was signed by this authority
            TlsIdentity(KeyPair(certificate.publicKey, privateKey), certificate, authority, authorityKey)
        }.getOrNull() // missing, damaged, mismatched or its key gone: simply make a new one

    private fun privateKeyOf(encoded: String): PrivateKey = KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(Base64.getDecoder().decode(encoded)))

    /** True if [sign] produces signatures that [publicKey] verifies: the private half really goes with it. */
    private fun keyMatches(
        publicKey: PublicKey,
        sign: (ByteArray) -> ByteArray,
    ): Boolean {
        val probe = "remember".toByteArray()
        val verifier = Signature.getInstance("SHA256withECDSA")
        verifier.initVerify(publicKey)
        verifier.update(probe)
        return verifier.verify(sign(probe))
    }

    private fun save(identity: TlsIdentity) {
        directory.mkdirs()
        val authorityKey = identity.authorityKey
        val saved =
            Saved(
                key = Base64.getEncoder().encodeToString(identity.keyPair.private.encoded),
                certificate = Base64.getEncoder().encodeToString(identity.certificate.encoded),
                authority = Base64.getEncoder().encodeToString(identity.authority.encoded),
                authorityKey = (authorityKey as? SoftwareCaKey)?.let { key -> Base64.getEncoder().encodeToString(key.encodedPrivateKey()) },
            )
        val target = File(directory, FILE_NAME)
        val temporary = File(directory, "$FILE_NAME.tmp")
        temporary.writeText(JSON.encodeToString(saved))
        Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    /**
     * Always presents whichever certificate is current when a handshake asks, so a reissue takes effect for the next
     * connection without rebuilding the listener. The server certificate is sent with the authority's, so a browser's
     * certificate viewer shows who signed it. The key never changes across reissues, so a certificate and key read a
     * moment apart can't disagree.
     */
    private inner class CurrentIdentityKeyManager : X509ExtendedKeyManager() {
        override fun getServerAliases(
            keyType: String?,
            issuers: Array<Principal>?,
        ): Array<String>? = if (keyType == KEY_TYPE) arrayOf(ALIAS) else null

        override fun chooseServerAlias(
            keyType: String?,
            issuers: Array<Principal>?,
            socket: Socket?,
        ): String? = if (keyType == KEY_TYPE) ALIAS else null

        override fun chooseEngineServerAlias(
            keyType: String?,
            issuers: Array<Principal>?,
            engine: SSLEngine?,
        ): String? = if (keyType == KEY_TYPE) ALIAS else null

        override fun getCertificateChain(alias: String?): Array<X509Certificate>? = if (alias == ALIAS) current?.let { identity -> arrayOf(identity.certificate, identity.authority) } else null

        override fun getPrivateKey(alias: String?): PrivateKey? = if (alias == ALIAS) current?.keyPair?.private else null

        override fun getClientAliases(
            keyType: String?,
            issuers: Array<Principal>?,
        ): Array<String>? = null

        override fun chooseClientAlias(
            keyType: Array<String>?,
            issuers: Array<Principal>?,
            socket: Socket?,
        ): String? = null
    }

    companion object {
        private const val DIRECTORY_NAME = "web_companion_tls"
        private const val FILE_NAME = "identity.json"
        private const val ALIAS = "remember-web-app"
        private const val KEY_TYPE = "EC"
        private const val MAX_ADDRESSES = 12

        /** A certificate with less than this left is replaced at the next start. */
        private const val RENEW_BEFORE_MS = 30L * 24 * 60 * 60 * 1000
        private val JSON = Json { ignoreUnknownKeys = true }
        private val LOOPBACK: List<InetAddress> = listOf(InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)), InetAddress.getByName("::1"))
    }
}
