package com.zaneschepke.wireguardautotunnel.core.tunnel

import com.wgtunnel.parser.Config
import com.wgtunnel.parser.PeerSection

/**
 * Blocks all IPv6 traffic of a tunnel.
 *
 * The tunnel's IPv6 addresses, DNS servers and AllowedIPs ranges are removed. With no IPv6 address
 * or route on the VPN, Android gives apps no IPv6 route at all instead of sending it over the
 * underlying network, so they fall back to IPv4 at once.
 */
object Ipv6Blocker {

    fun apply(config: Config): Config {
        val iface = config.`interface`
        return config.copy(
            `interface` =
                iface.copy(address = iface.address.dropIpv6(), dns = iface.dns.dropIpv6()),
            peers = config.peers.map { it.withoutIpv6() },
        )
    }

    private fun PeerSection.withoutIpv6(): PeerSection =
        copy(allowedIPs = allowedIPs.dropIpv6(), disallowedIPs = disallowedIPs.dropIpv6())

    /** Drops IPv6 entries from a comma separated list, or returns null if none is left. */
    internal fun String?.dropIpv6(): String? {
        if (isNullOrBlank()) return this
        val kept = split(',').map { it.trim() }.filter { it.isNotEmpty() && !it.contains(':') }
        return if (kept.isEmpty()) null else kept.joinToString(", ")
    }
}
