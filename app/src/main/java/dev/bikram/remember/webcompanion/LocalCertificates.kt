package dev.bikram.remember.webcompanion

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.net.InetAddress
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PublicKey
import java.security.SecureRandom
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Makes the certificates behind "Encrypt with HTTPS": a small certificate authority that belongs to this phone, and
 * the server certificates it signs. Built here from DER (ECDSA P-256, SHA-256) so the app needs no crypto library.
 *
 * The authority is what a person trusts, once, on their computer. It is deliberately boxed in:
 *  - it may only sign certificates for the private network ranges and `localhost` (a critical name constraint), so
 *    even a stolen copy can't vouch for any website on the internet;
 *  - it may sign nothing but end certificates (path length 0), and its key is only for signing certificates.
 *
 * The server certificate, which the phone replaces whenever its address changes, is signed by the authority and names
 * those addresses, so the one thing a person trusted keeps working through every address change.
 */
internal object LocalCertificates {
    const val SERVER_COMMON_NAME = "Remember Device Pairing"
    private const val AUTHORITY_COMMON_NAME = "Remember Device Pairing CA"

    /** Long: the authority is trusted once and only replaced if it is lost or runs out. */
    const val AUTHORITY_VALID_DAYS = 7300L

    /** Short: the phone reissues it silently, so nothing depends on it lasting. */
    const val SERVER_VALID_DAYS = 365L

    private const val DAY_MS = 24 * 60 * 60 * 1000L
    private val secureRandom = SecureRandom()

    /** The address ranges the authority may name: private networks, carrier-grade NAT (Tailscale) and loopback. */
    private val PERMITTED_RANGES =
        listOf(
            "10.0.0.0" to 8,
            "172.16.0.0" to 12,
            "192.168.0.0" to 16,
            "100.64.0.0" to 10,
            "127.0.0.0" to 8,
            "fc00::" to 7,
            "::1" to 128,
        )
    private const val PERMITTED_DNS_NAME = "localhost"

    fun generateKeyPair(): KeyPair =
        KeyPairGenerator
            .getInstance("EC")
            .apply { initialize(ECGenParameterSpec("secp256r1")) }
            .generateKeyPair()

    /** The authority's own certificate: self-signed with [key], boxed in as described above. */
    fun createAuthority(
        key: CaKey,
        now: Long,
        commonName: String = AUTHORITY_COMMON_NAME,
    ): X509Certificate {
        val keyId = keyIdentifier(key.publicKey)
        // The key's own short id in the name tells two phones' authorities apart in a computer's list.
        val name = nameOf("$commonName ${keyId.take(3).joinToString("") { value -> "%02X".format(value.toInt() and 0xFF) }}")
        return build(
            issuer = name,
            subject = name,
            subjectPublicKey = key.publicKey,
            notBefore = now - DAY_MS, // a day of slack for a PC whose clock runs slow
            notAfter = now + AUTHORITY_VALID_DAYS * DAY_MS,
            extensions =
                arrayOf(
                    // cA = TRUE, pathLenConstraint = 0: it signs end certificates only, never another authority.
                    extension(BASIC_CONSTRAINTS_OID, critical = true, value = sequence(der(TAG_BOOLEAN, byteArrayOf(0xFF.toByte())), integer(BigInteger.ZERO))),
                    extension(KEY_USAGE_OID, critical = true, value = bitString(byteArrayOf(KEY_USAGE_KEY_CERT_SIGN), unusedBits = 2)),
                    extension(SUBJECT_KEY_ID_OID, critical = false, value = octetString(keyId)),
                    extension(NAME_CONSTRAINTS_OID, critical = true, value = nameConstraints()),
                ),
            signer = key,
        )
    }

    /**
     * A server certificate for [publicKey], signed by the authority, that browsers will accept for these [addresses]
     * and [dnsNames]. It never outlives the authority.
     *
     * [dnsNames] should always hold `localhost`: Windows (and OpenSSL-based verifiers) check a certificate's subject
     * name against the authority's DNS constraint when it has no DNS name of its own, and "Remember device pairing" is not
     * `localhost`. Measured against Windows' real verifier: without a DNS name the certificate is refused.
     */
    fun createServerCertificate(
        authorityKey: CaKey,
        authority: X509Certificate,
        publicKey: PublicKey,
        addresses: List<InetAddress>,
        dnsNames: List<String>,
        now: Long,
    ): X509Certificate {
        val altNames =
            dnsNames.map { dns -> tagged(TAG_DNS_NAME, dns.toByteArray(Charsets.US_ASCII)) } +
                addresses.map { address -> tagged(TAG_IP_ADDRESS, address.address) }
        return build(
            issuer = authority.subjectX500Principal.encoded,
            subject = nameOf(SERVER_COMMON_NAME),
            subjectPublicKey = publicKey,
            notBefore = now - DAY_MS,
            notAfter = minOf(now + SERVER_VALID_DAYS * DAY_MS, authority.notAfter.time),
            extensions =
                arrayOf(
                    // cA = false (the default, so the SEQUENCE is empty): this certificate can only identify a server.
                    extension(BASIC_CONSTRAINTS_OID, critical = true, value = sequence()),
                    extension(KEY_USAGE_OID, critical = true, value = bitString(byteArrayOf(KEY_USAGE_DIGITAL_SIGNATURE), unusedBits = 7)),
                    extension(EXT_KEY_USAGE_OID, critical = false, value = sequence(oid(SERVER_AUTH_OID))),
                    extension(SUBJECT_ALT_NAME_OID, critical = false, value = sequence(*altNames.toTypedArray())),
                    extension(SUBJECT_KEY_ID_OID, critical = false, value = octetString(keyIdentifier(publicKey))),
                    extension(AUTHORITY_KEY_ID_OID, critical = false, value = sequence(tagged(0, keyIdentifier(authority.publicKey)))),
                ),
            signer = authorityKey,
        )
    }

    /**
     * Whether [certificate] carries the authority name this app uses now. An authority is kept for years, so one made
     * under an earlier name would otherwise show that name for good; it is replaced instead (and has to be trusted again).
     */
    fun isCurrentAuthority(certificate: X509Certificate): Boolean = certificate.subjectX500Principal.name.startsWith("CN=$AUTHORITY_COMMON_NAME ")

    fun parse(der: ByteArray): X509Certificate = CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(der)) as X509Certificate

    /** The SHA-256 fingerprint browsers show, e.g. `1A:2B:...` (32 bytes). */
    fun fingerprint(certificate: X509Certificate): String =
        MessageDigest
            .getInstance("SHA-256")
            .digest(certificate.encoded)
            .joinToString(separator = ":") { value -> "%02X".format(value.toInt() and 0xFF) }

    /** The certificate as a `.crt` file's text (PEM), which every OS and browser can import. */
    fun toPem(certificate: X509Certificate): String =
        buildString {
            append("-----BEGIN CERTIFICATE-----\n")
            append(Base64.getMimeEncoder(PEM_LINE_LENGTH, "\n".toByteArray()).encodeToString(certificate.encoded))
            append("\n-----END CERTIFICATE-----\n")
        }

    /** The IP addresses the certificate names, as the browser will compare them. */
    fun addressesOf(certificate: X509Certificate): List<InetAddress> =
        certificate.subjectAlternativeNames
            .orEmpty()
            .filter { entry -> entry[0] == SAN_IP }
            .mapNotNull { entry -> runCatching { InetAddress.getByName(entry[1] as String) }.getOrNull() }

    /**
     * Whether [authority]'s own name constraint lets it vouch for [address], read back out of the certificate itself (so
     * it stays right for an authority made by an older version of the app). A server certificate must never name
     * anything this says no to: verifiers treat one name outside the constraint as making the whole certificate invalid,
     * and browsers offer no way past that.
     */
    fun permits(
        authority: X509Certificate,
        address: InetAddress,
    ): Boolean {
        val wrapped = authority.getExtensionValue(NAME_CONSTRAINTS_OID) ?: return true // no constraint at all
        val value = readElements(wrapped, 0, wrapped.size).single().let { octets -> wrapped.copyOfRange(octets.contentStart, octets.contentEnd) }
        val constraints = readElements(value, 0, value.size).single()
        val permitted = readElements(value, constraints.contentStart, constraints.contentEnd).firstOrNull { field -> field.tag == 0xA0 } ?: return true
        val ranges =
            readElements(value, permitted.contentStart, permitted.contentEnd)
                .map { subtree -> readElements(value, subtree.contentStart, subtree.contentEnd).first() }
                .filter { base -> base.tag == (0x80 or TAG_IP_ADDRESS) }
                .map { base -> value.copyOfRange(base.contentStart, base.contentEnd) }
        if (ranges.none { range -> range.size == address.address.size * 2 }) return ranges.isEmpty() // constrains only other kinds of name
        return ranges.any { range ->
            range.size == address.address.size * 2 &&
                address.address.indices.all { index ->
                    val mask = range[address.address.size + index].toInt() and 0xFF
                    (address.address[index].toInt() and mask) == (range[index].toInt() and mask)
                }
        }
    }

    private class Element(
        val tag: Int,
        val contentStart: Int,
        val contentEnd: Int,
    )

    private fun readElements(
        bytes: ByteArray,
        start: Int,
        end: Int,
    ): List<Element> {
        val found = mutableListOf<Element>()
        var position = start
        while (position < end) {
            val tag = bytes[position].toInt() and 0xFF
            var length = bytes[position + 1].toInt() and 0xFF
            var contentStart = position + 2
            if (length >= 0x80) {
                val lengthBytes = length and 0x7F
                length = 0
                repeat(lengthBytes) {
                    length = (length shl 8) or (bytes[contentStart].toInt() and 0xFF)
                    contentStart++
                }
            }
            found += Element(tag, contentStart, contentStart + length)
            position = contentStart + length
        }
        return found
    }

    // -- the certificate itself -----------------------------------------------------------------

    private fun build(
        issuer: ByteArray,
        subject: ByteArray,
        subjectPublicKey: PublicKey,
        notBefore: Long,
        notAfter: Long,
        extensions: Array<ByteArray>,
        signer: CaKey,
    ): X509Certificate {
        val signatureAlgorithm = sequence(oid(ECDSA_WITH_SHA256))
        val serial = ByteArray(SERIAL_BYTES).also { bytes -> secureRandom.nextBytes(bytes) }
        // A positive, minimal INTEGER: top bit clear so it is not read as negative, first byte non-zero.
        serial[0] = ((serial[0].toInt() and 0x7F) or 0x40).toByte()
        val tbs =
            sequence(
                explicit(0, integer(BigInteger.valueOf(2))), // version: v3
                integer(BigInteger(serial)),
                signatureAlgorithm,
                issuer,
                sequence(time(notBefore), time(notAfter)),
                subject,
                subjectPublicKey.encoded, // SubjectPublicKeyInfo, already DER
                explicit(3, sequence(*extensions)),
            )
        return parse(sequence(tbs, signatureAlgorithm, bitString(signer.sign(tbs))))
    }

    /** RFC 5280's "a unique value for the key": the first 160 bits of the SHA-256 of its encoding. */
    private fun keyIdentifier(publicKey: PublicKey): ByteArray = MessageDigest.getInstance("SHA-256").digest(publicKey.encoded).copyOf(KEY_ID_BYTES)

    private fun nameOf(commonName: String) = sequence(set(sequence(oid(COMMON_NAME_OID), utf8String(commonName))))

    /**
     * The only names the authority may sign: private ranges and `localhost`. A certificate it signs for anything else
     * (a public address, a website's name) is rejected by every verifier that reads name constraints, which is all the
     * ones that matter.
     */
    private fun nameConstraints(): ByteArray {
        val permitted =
            PERMITTED_RANGES.map { (address, prefixBits) -> ipSubtree(address, prefixBits) } +
                sequence(tagged(TAG_DNS_NAME, PERMITTED_DNS_NAME.toByteArray(Charsets.US_ASCII)))
        return sequence(explicit(0, concat(permitted.toTypedArray()))) // permittedSubtrees [0]
    }

    /** A GeneralSubtree for an address range: the address followed by its netmask, as one octet string. */
    private fun ipSubtree(
        address: String,
        prefixBits: Int,
    ): ByteArray {
        val bytes = InetAddress.getByName(address).address
        val mask =
            ByteArray(bytes.size) { index ->
                val bitsInThisByte = (prefixBits - index * 8).coerceIn(0, 8)
                ((0xFF00 shr bitsInThisByte) and 0xFF).toByte()
            }
        return sequence(tagged(TAG_IP_ADDRESS, bytes + mask))
    }

    private fun extension(
        id: String,
        critical: Boolean,
        value: ByteArray,
    ): ByteArray =
        if (critical) {
            sequence(oid(id), der(TAG_BOOLEAN, byteArrayOf(0xFF.toByte())), octetString(value))
        } else {
            sequence(oid(id), octetString(value))
        }

    // -- DER ----------------------------------------------------------------------------------

    private fun der(
        tag: Int,
        content: ByteArray,
    ): ByteArray {
        val length = content.size
        val header =
            when {
                length < 0x80 -> byteArrayOf(tag.toByte(), length.toByte())
                length < 0x100 -> byteArrayOf(tag.toByte(), 0x81.toByte(), length.toByte())
                length < 0x10000 -> byteArrayOf(tag.toByte(), 0x82.toByte(), (length shr 8).toByte(), length.toByte())
                else -> error("certificate field too large")
            }
        return header + content
    }

    private fun concat(parts: Array<out ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        parts.forEach { part -> out.write(part) }
        return out.toByteArray()
    }

    private fun sequence(vararg parts: ByteArray) = der(TAG_SEQUENCE, concat(parts))

    private fun set(vararg parts: ByteArray) = der(TAG_SET, concat(parts))

    private fun explicit(
        number: Int,
        content: ByteArray,
    ) = der(0xA0 or number, content)

    private fun tagged(
        number: Int,
        content: ByteArray,
    ) = der(0x80 or number, content)

    private fun integer(value: BigInteger) = der(TAG_INTEGER, value.toByteArray())

    private fun utf8String(value: String) = der(TAG_UTF8_STRING, value.toByteArray(Charsets.UTF_8))

    private fun octetString(content: ByteArray) = der(TAG_OCTET_STRING, content)

    private fun bitString(
        content: ByteArray,
        unusedBits: Int = 0,
    ) = der(TAG_BIT_STRING, byteArrayOf(unusedBits.toByte()) + content)

    /** UTCTime up to 2049 (what every verifier expects), GeneralizedTime after. */
    private fun time(millis: Long): ByteArray {
        val year = SimpleDateFormat("yyyy", Locale.US).apply { timeZone = UTC }.format(Date(millis)).toInt()
        return if (year < 2050) {
            der(TAG_UTC_TIME, formatTime("yyMMddHHmmss'Z'", millis))
        } else {
            der(TAG_GENERALIZED_TIME, formatTime("yyyyMMddHHmmss'Z'", millis))
        }
    }

    private fun formatTime(
        pattern: String,
        millis: Long,
    ) = SimpleDateFormat(pattern, Locale.US).apply { timeZone = UTC }.format(Date(millis)).toByteArray(Charsets.US_ASCII)

    private fun oid(dotted: String): ByteArray {
        val arcs = dotted.split('.').map { arc -> arc.toLong() }
        val out = ByteArrayOutputStream()
        out.write((arcs[0] * 40 + arcs[1]).toInt())
        for (arc in arcs.drop(2)) {
            // Base 128, most significant group first, every group but the last flagged with the high bit.
            val groups = mutableListOf<Int>()
            var rest = arc
            groups.add((rest and 0x7F).toInt())
            rest = rest shr 7
            while (rest > 0) {
                groups.add(((rest and 0x7F) or 0x80).toInt())
                rest = rest shr 7
            }
            groups.reversed().forEach { group -> out.write(group) }
        }
        return der(TAG_OBJECT_IDENTIFIER, out.toByteArray())
    }

    private val UTC: TimeZone = TimeZone.getTimeZone("UTC")

    private const val SERIAL_BYTES = 16
    private const val KEY_ID_BYTES = 20
    private const val PEM_LINE_LENGTH = 64
    private const val SAN_IP = 7
    private const val TAG_BOOLEAN = 0x01
    private const val TAG_INTEGER = 0x02
    private const val TAG_BIT_STRING = 0x03
    private const val TAG_OCTET_STRING = 0x04
    private const val TAG_OBJECT_IDENTIFIER = 0x06
    private const val TAG_UTF8_STRING = 0x0C
    private const val TAG_UTC_TIME = 0x17
    private const val TAG_GENERALIZED_TIME = 0x18
    private const val TAG_SEQUENCE = 0x30
    private const val TAG_SET = 0x31
    private const val TAG_DNS_NAME = 2
    private const val TAG_IP_ADDRESS = 7
    private const val KEY_USAGE_DIGITAL_SIGNATURE: Byte = 0x80.toByte()
    private const val KEY_USAGE_KEY_CERT_SIGN: Byte = 0x04

    private const val ECDSA_WITH_SHA256 = "1.2.840.10045.4.3.2"
    private const val COMMON_NAME_OID = "2.5.4.3"
    private const val SUBJECT_KEY_ID_OID = "2.5.29.14"
    private const val KEY_USAGE_OID = "2.5.29.15"
    private const val SUBJECT_ALT_NAME_OID = "2.5.29.17"
    private const val BASIC_CONSTRAINTS_OID = "2.5.29.19"
    private const val NAME_CONSTRAINTS_OID = "2.5.29.30"
    private const val AUTHORITY_KEY_ID_OID = "2.5.29.35"
    private const val EXT_KEY_USAGE_OID = "2.5.29.37"
    private const val SERVER_AUTH_OID = "1.3.6.1.5.5.7.3.1"
}
