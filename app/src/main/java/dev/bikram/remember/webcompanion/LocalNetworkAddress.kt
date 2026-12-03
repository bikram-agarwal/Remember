package dev.bikram.remember.webcompanion

import java.net.Inet6Address
import java.net.InetAddress
import java.net.NetworkInterface

/**
 * The addresses this phone currently has on local networks (Wi-Fi, hotspot, Ethernet, Tailscale...), IPv4 first.
 * Link-local ones are left out: they are never what you type in a browser and IPv6 ones carry a scope id.
 */
internal fun currentLocalNetworkAddresses(): List<InetAddress> =
    runCatching {
        NetworkInterface
            .getNetworkInterfaces()
            ?.toList()
            .orEmpty()
            .filter { networkInterface -> networkInterface.isUp && !networkInterface.isLoopback && !networkInterface.isVirtual }
            .flatMap { networkInterface -> networkInterface.inetAddresses.toList() }
            .filter { address -> isLocalNetworkAddress(address) && !address.isLoopbackAddress && !address.isLinkLocalAddress }
            .sortedBy { address -> address is Inet6Address }
            .distinct()
    }.getOrDefault(emptyList())

/**
 * Whether a connection comes from a network the phone's owner is on, as opposed to the open internet.
 *
 * The web server listens on every interface (it can't know which one is the Wi-Fi), so on its own it would also
 * answer a request that reached the phone over mobile data or a public IPv6 address. Everything this server
 * does is meant for the owner's own devices, so anything else is dropped before a single byte is read.
 *
 * Allowed: the private IPv4 ranges (10/8, 172.16/12, 192.168/16), link-local (169.254/16, fe80::/10),
 * IPv6 unique-local (fc00::/7, which also covers Tailscale's fd7a:115c:a1e0::/48), loopback (a USB
 * `adb forward` tunnel arrives from 127.0.0.1) and 100.64/10 (Tailscale's IPv4 range).
 */
internal fun isLocalNetworkAddress(address: InetAddress?): Boolean {
    if (address == null) return false
    if (address.isLoopbackAddress || address.isLinkLocalAddress || address.isSiteLocalAddress) return true
    val bytes = address.address
    return when {
        address is Inet6Address -> (bytes[0].toInt() and 0xFE) == 0xFC
        // 100.64.0.0/10 (carrier-grade NAT space, used by Tailscale).
        bytes.size == 4 -> (bytes[0].toInt() and 0xFF) == 100 && (bytes[1].toInt() and 0xC0) == 0x40
        else -> false
    }
}
