package com.zaneschepke.wireguardautotunnel.core.tunnel

import com.wgtunnel.parser.ActivePeer
import com.wgtunnel.parser.Config
import com.wgtunnel.parser.PeerSection
import com.wgtunnel.parser.crypto.Key

/**
 * Blocks all IPv6 traffic of a tunnel on the device.
 *
 * Android only routes IPv6 into the tunnel when an AllowedIPs entry covers it, and WireGuard sends
 * whatever it is given to the peer that owns that range. So the real peers lose their IPv6 ranges
 * and a placeholder peer without an endpoint takes `::/0`. IPv6 is then routed into the tunnel and
 * dropped there, and it never leaks over the underlying network. The tunnel's own IPv6 addresses
 * and DNS servers are removed too, so apps see no IPv6 and fall back to IPv4 at once.
 */
object Ipv6Blocker {

    private const val BLOCK_ALL_V6 = "::/0"

    fun apply(config: Config): Config {
        val peers = config.peers.map { it.withoutIpv6() }
        val iface = config.`interface`
        return config.copy(
            `interface` =
                iface.copy(
                    address = iface.address.dropIpv6(),
                    dns = iface.dns.dropIpv6(),
                ),
            peers = peers + blockerPeer(),
        )
    }

    /** True for the placeholder peer added by [apply]. */
    fun isBlocker(peer: ActivePeer): Boolean =
        peer.allowedIPs?.trim() == BLOCK_ALL_V6 && peer.endpoint.isNullOrBlank()

    private fun blockerPeer() =
        PeerSection(
            // Nobody holds the matching private key, so this peer can never complete a handshake
            publicKey = Key.generatePrivateKey().toBase64(),
            allowedIPs = BLOCK_ALL_V6,
        )

    private fun PeerSection.withoutIpv6(): PeerSection =
        copy(allowedIPs = allowedIPs.dropIpv6(), disallowedIPs = disallowedIPs.dropIpv6())

    /** Drops IPv6 entries from a comma separated list. Keeps the list as is if nothing is left. */
    internal fun String?.dropIpv6(): String? {
        if (isNullOrBlank()) return this
        val kept = split(',').map { it.trim() }.filter { it.isNotEmpty() && !it.contains(':') }
        return if (kept.isEmpty()) null else kept.joinToString(", ")
    }
}
