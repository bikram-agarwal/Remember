package dev.bikram.remember.webcompanion

import java.net.InetAddress
import java.security.cert.CertPathValidator
import java.security.cert.CertPathValidatorException
import java.security.cert.CertificateFactory
import java.security.cert.PKIXParameters
import java.security.cert.TrustAnchor
import java.security.cert.X509Certificate
import java.util.Date

/**
 * What a computer that trusts only [authority] would say about [server] at time [at]: builds the path and checks the
 * signature, dates and certificate purposes. (The JDK can't apply a root's own name constraints, so those are checked
 * separately, by [permitsAddress] and [permitsDnsName], and against real verifiers outside the unit tests.)
 */
internal fun acceptedBy(
    authority: X509Certificate,
    server: X509Certificate,
    at: Long,
): Boolean {
    val path = CertificateFactory.getInstance("X.509").generateCertPath(listOf(server))
    val parameters = PKIXParameters(setOf(TrustAnchor(authority, null)))
    parameters.isRevocationEnabled = false
    parameters.date = Date(at)
    return try {
        CertPathValidator.getInstance("PKIX").validate(path, parameters)
        true
    } catch (_: CertPathValidatorException) {
        false
    }
}

/** True if the authority's name constraint allows a certificate for [address]: it falls inside a permitted range. */
internal fun permitsAddress(
    authority: X509Certificate,
    address: InetAddress,
): Boolean =
    permittedSubtrees(authority).any { (tag, content) ->
        tag == TAG_IP && content.size == address.address.size * 2 &&
            address.address.indices.all { index ->
                val mask = content[address.address.size + index].toInt() and 0xFF
                (address.address[index].toInt() and mask) == (content[index].toInt() and mask)
            }
    }

/** True if the constraint allows [name]: `localhost` itself or anything under it, as RFC 5280 defines a DNS constraint. */
internal fun permitsDnsName(
    authority: X509Certificate,
    name: String,
): Boolean =
    permittedSubtrees(authority).any { (tag, content) ->
        val permitted = String(content, Charsets.US_ASCII)
        tag == TAG_DNS && (name == permitted || name.endsWith(".$permitted"))
    }

/** The ranges and names the authority's name constraint allows, as (GeneralName tag, content) pairs. */
internal fun permittedSubtrees(authority: X509Certificate): List<Pair<Int, ByteArray>> {
    val wrapped = checkNotNull(authority.getExtensionValue("2.5.29.30")) { "no name constraint" }
    val value = unwrapOctetString(wrapped)
    val constraints = elements(value, 0, value.size).single() // NameConstraints ::= SEQUENCE
    val permittedSubtreesField = elements(value, constraints.contentStart, constraints.contentEnd).single() // [0]
    check(permittedSubtreesField.tag == 0xA0) { "permittedSubtrees must be the only field" }
    return elements(value, permittedSubtreesField.contentStart, permittedSubtreesField.contentEnd).map { subtree ->
        val base = elements(value, subtree.contentStart, subtree.contentEnd).single() // GeneralSubtree ::= SEQUENCE { base, ... }
        (base.tag and 0x1F) to value.copyOfRange(base.contentStart, base.contentEnd)
    }
}

private const val TAG_DNS = 2
private const val TAG_IP = 7

private class Element(
    val tag: Int,
    val contentStart: Int,
    val contentEnd: Int,
)

private fun unwrapOctetString(wrapped: ByteArray): ByteArray {
    val element = elements(wrapped, 0, wrapped.size).single()
    check(element.tag == 0x04) { "an extension value is an OCTET STRING" }
    return wrapped.copyOfRange(element.contentStart, element.contentEnd)
}

private fun elements(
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
    check(position == end) { "elements overrun their parent" }
    return found
}
